/*
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with
 * the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on
 * an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations under the License.
 *
 * Copyright the original author or authors.
 */
package jd.commons.io;


import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;


/**
 * An in-memory file tree which plays the callbacks of {@link java.nio.file.Files#walkFileTree(Path, Set, int, FileVisitor)}
 * as the JDK's FileTreeWalker produces them, so that FileTreeWalk can be tested on every OS, including junctions,
 * directories which can't be opened, and errors while reading a directory. FileTreeWalkTest compares its callbacks
 * with those of the real JDK walk on Jimfs and on Windows, so that it can't drift from the JDK unnoticed.
 * <p>
 * The notation is that of {@link TestTree}, plus:
 * <pre>
 * "d/ !open"      a directory which can't be opened (AccessDeniedException)
 * "d/ !list"      a directory whose reading fails after its entries (IOException to postVisitDirectory)
 * "p |"           an other entry, like a named pipe
 * </pre>
 * Link targets are relative to the link's directory. A directory lists its entries sorted by name.
 */
final class FakeTree implements FileTreeWalk.Walker
{
	private enum Kind { DIR, FILE, SYMLINK, JUNCTION, OTHER }


	private static final class Node
	{
		final Kind kind;
		final TreeMap<String,Node> children = new TreeMap<>();
		String target; // of a link
		boolean openFails;
		boolean listFails;

		Node(Kind kind)
		{
			this.kind = kind;
		}
	}


	private final Path rootPath_;
	private final Node root_ = new Node(Kind.DIR);


	/**
	 * @param rootName the name of the root, a relative path which should not exist in the working directory
	 * @param entries the entries below the root
	 */
	static FakeTree of(String rootName, String... entries)
	{
		FakeTree tree = new FakeTree(Path.of(rootName));
		for (String entry : entries)
			tree.add(entry);
		return tree;
	}


	private FakeTree(Path rootPath)
	{
		rootPath_ = rootPath;
	}


	FilePath root()
	{
		return FilePath.of(rootPath_);
	}


	/**
	 * Lets reading the root fail after its entries.
	 * @return this
	 */
	FakeTree rootListFails()
	{
		root_.listFails = true;
		return this;
	}


	/**
	 * Lets opening the root fail.
	 * @return this
	 */
	FakeTree rootOpenFails()
	{
		root_.openFails = true;
		return this;
	}


	private void add(String entry)
	{
		int j = entry.indexOf(" => ");
		int s = entry.indexOf(" -> ");
		if (j >= 0)
			put(entry.substring(0, j), new Node(Kind.JUNCTION)).target = entry.substring(j + 4);
		else if (s >= 0)
			put(entry.substring(0, s), new Node(Kind.SYMLINK)).target = entry.substring(s + 4);
		else if (entry.endsWith(" |"))
			put(entry.substring(0, entry.length() - 2), new Node(Kind.OTHER));
		else if (entry.endsWith("/ !open"))
			dir(entry.substring(0, entry.length() - 7)).openFails = true;
		else if (entry.endsWith("/ !list"))
			dir(entry.substring(0, entry.length() - 7)).listFails = true;
		else if (entry.endsWith("/"))
			dir(entry.substring(0, entry.length() - 1));
		else
		{
			int eq = entry.indexOf('=');
			put(eq >= 0 ? entry.substring(0, eq) : entry, new Node(Kind.FILE));
		}
	}


	private Node dir(String path)
	{
		Node node = root_;
		for (String name : path.split("/"))
			node = node.children.computeIfAbsent(name, n -> new Node(Kind.DIR));
		return node;
	}


	private Node put(String path, Node node)
	{
		int slash = path.lastIndexOf('/');
		Node parent = slash >= 0 ? dir(path.substring(0, slash)) : root_;
		parent.children.put(path.substring(slash + 1), node);
		return node;
	}


	//------------------------
	// lookup
	//------------------------


	/**
	 * Finds the node of a path below the root. Links on the way are followed, the last one only if followLast.
	 * @return the node, or null if it does not exist
	 */
	private Node find(Path path, boolean followLast)
	{
		Path rel = rootPath_.relativize(path).normalize();
		List<String> names = new ArrayList<>();
		for (Path name : rel)
			if (!name.toString().isEmpty())
				names.add(name.toString());
		return find(names, followLast, 0);
	}


	private Node find(List<String> names, boolean followLast, int hops)
	{
		if (hops > 40)
			return null;
		Node node = root_;
		List<String> at = new ArrayList<>(); // the real names of node
		for (int i = 0; i < names.size(); i++)
		{
			String name = names.get(i);
			if (name.equals(".."))
			{
				if (at.isEmpty())
					return null;
				at.remove(at.size() - 1);
				node = find(at, true, hops + 1);
				continue;
			}
			Node child = node.children.get(name);
			if (child == null)
				return null;
			boolean last = i == names.size() - 1;
			if (isLink(child) && (!last || followLast))
			{
				List<String> target = new ArrayList<>(at);
				for (String t : child.target.split("/"))
					target.add(t);
				target.addAll(names.subList(i + 1, names.size()));
				return find(normalize(target), followLast, hops + 1);
			}
			node = child;
			at.add(name);
		}
		return node;
	}


	private static List<String> normalize(List<String> names)
	{
		Deque<String> out = new ArrayDeque<>();
		for (String n : names)
		{
			if (n.equals(".") || n.isEmpty())
				continue;
			if (n.equals("..") && !out.isEmpty() && !out.peekLast().equals(".."))
				out.removeLast();
			else
				out.addLast(n);
		}
		return new ArrayList<>(out);
	}


	private static boolean isLink(Node node)
	{
		return node.kind == Kind.SYMLINK || node.kind == Kind.JUNCTION;
	}


	private static BasicFileAttributes attrs(Node node)
	{
		switch (node.kind)
		{
			case DIR:		return TestAttrs.dir();
			case FILE:		return TestAttrs.file();
			case SYMLINK:	return TestAttrs.symlink();
			case JUNCTION:	return TestAttrs.junction();
			default:		return TestAttrs.other();
		}
	}


	/**
	 * Reads the attributes of the target, like Files.readAttributes.
	 */
	BasicFileAttributes readAttrs(Path path) throws IOException
	{
		Node node = find(path, true);
		if (node == null)
			throw new NoSuchFileException(path.toString());
		return attrs(node);
	}


	/**
	 * Reads the attributes without following the last link, like Files.readAttributes with NOFOLLOW_LINKS.
	 */
	BasicFileAttributes readAttrsNoFollowLinks(Path path) throws IOException
	{
		Node node = find(path, false);
		if (node == null)
			throw new NoSuchFileException(path.toString());
		return attrs(node);
	}


	//------------------------
	// the walk, after java.nio.file.FileTreeWalker
	//------------------------


	private static final class Dir
	{
		final Path path;
		final Node node; // the node whose entries are listed: the target of a junction
		final List<String> names;
		int next;
		boolean skipped;

		Dir(Path path, Node node)
		{
			this.path  = path;
			this.node  = node;
			this.names = new ArrayList<>(node.children.keySet());
		}
	}


	@Override
	public void walk(Path start, Set<FileVisitOption> options, int maxDepth, FileVisitor<? super Path> visitor) throws IOException
	{
		boolean followLinks = options.contains(FileVisitOption.FOLLOW_LINKS);
		Deque<Dir> stack = new ArrayDeque<>();
		FileVisitResult result = visit(start, stack, followLinks, maxDepth, visitor);
		while (result != FileVisitResult.TERMINATE && !stack.isEmpty())
		{
			Dir top = stack.peek();
			if (result == FileVisitResult.SKIP_SIBLINGS)
				top.skipped = true;
			if (top.skipped || top.next >= top.names.size())
			{
				stack.pop();
				IOException e = top.node.listFails && !top.skipped ? new IOException("reading " + top.path + " failed") : null;
				result = visitor.postVisitDirectory(top.path, e);
				if (result == FileVisitResult.SKIP_SIBLINGS)
					result = FileVisitResult.CONTINUE;
			}
			else
				result = visit(top.path.resolve(top.names.get(top.next++)), stack, followLinks, maxDepth, visitor);
		}
	}


	private FileVisitResult visit(Path path, Deque<Dir> stack, boolean followLinks, int maxDepth, FileVisitor<? super Path> visitor) throws IOException
	{
		// the attributes: with FOLLOW_LINKS those of the target, or of the link itself if the target is missing.
		// Below the start the JDK takes them from the directory listing where it can, on Windows also with FOLLOW_LINKS,
		// unless they describe a symbolic link: a junction then has its own attributes
		Node node = find(path, followLinks);
		Node own = find(path, false);
		if ((node == null && followLinks) || (!stack.isEmpty() && own != null && own.kind == Kind.JUNCTION))
			node = own;
		if (node == null)
			return visitor.visitFileFailed(path, new NoSuchFileException(path.toString()));
		BasicFileAttributes attrs = attrs(node);

		if (stack.size() >= maxDepth || !attrs.isDirectory())
			return visitor.visitFile(path, attrs);

		// a directory or a junction, which the JDK opens like a directory: its entries are those of its target
		Node listed = node.kind == Kind.JUNCTION ? find(path, true) : node;
		if (followLinks)
		{
			for (Dir d : stack)
			{
				if (d.node == listed)
					return visitor.visitFileFailed(path, new FileSystemLoopException(path.toString()));
			}
		}
		if (listed == null)
			return visitor.visitFileFailed(path, new NoSuchFileException(path.toString()));
		if (listed.openFails)
			return visitor.visitFileFailed(path, new AccessDeniedException(path.toString()));

		Dir dir = new Dir(path, listed);
		stack.push(dir);
		FileVisitResult result = visitor.preVisitDirectory(path, attrs);
		if (result == FileVisitResult.SKIP_SUBTREE || result == FileVisitResult.SKIP_SIBLINGS)
		{
			stack.pop();
			if (result == FileVisitResult.SKIP_SIBLINGS && !stack.isEmpty())
				stack.peek().skipped = true;
			return FileVisitResult.CONTINUE;
		}
		return result;
	}
}
