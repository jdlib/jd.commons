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
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;
import jd.commons.function.XFunction;
import jd.commons.function.XPredicate;


/**
 * Walks a {@link FileTree} with {@link Files#walkFileTree(Path, Set, int, FileVisitor)} and reports its members
 * to a {@link FileTree.Visitor}. It is the one place which knows the JDK walker. It decides for each entry once,
 * in this order: classify it, prune or ignore it, decide if it is a member, descend into it.
 * <p>
 * What the JDK walker does, and what the visitor sees instead:
 * <ul>
 * <li>Without FOLLOW_LINKS it reports a symbolic link to visitFile, but opens a Windows junction like a directory and
 * 		calls preVisitDirectory, or visitFileFailed if the junction's target is missing. Unless the tree follows links,
 * 		a junction is a leaf like a symbolic link: visit, and nothing below it.
 * <li>On Windows it takes the attributes of an entry from the directory listing where it can, also with FOLLOW_LINKS,
 * 		unless they describe a symbolic link. So a followed junction below the root arrives with the junction's own
 * 		attributes. Its entry gets the attributes of its target, which costs a file access per followed junction.
 * <li>It reports a directory at the depth limit to visitFile. The visitor sees visit and exit for it, without content.
 * <li>It reports an error which ends reading a directory to postVisitDirectory. The visitor gets failed,
 * 		then exit if the directory is a member.
 * <li>A directory which is no member is still entered: the visitor sees no visit and no exit for it, but its errors.
 * <li>Every error goes to failed, also an error of the excluded root.
 * </ul>
 * Package-private: tests replace the JDK walker and the attribute access by a fake file tree.
 */
final class FileTreeWalk implements FileVisitor<Path>
{
	/**
	 * Starts the JDK walk. Tests replace it by a fake walker.
	 */
	interface Walker
	{
		void walk(Path start, Set<FileVisitOption> options, int maxDepth, FileVisitor<? super Path> visitor) throws IOException;
	}


	/**
	 * An entered directory: its entry, and if it is a member.
	 */
	private static final class Dir
	{
		final FileTree.Entry entry;
		final boolean member;

		Dir(FileTree.Entry entry, boolean member)
		{
			this.entry	= entry;
			this.member	= member;
		}
	}


	private final FileTree tree_;
	private final FilePath root_;
	private final FileTree.Visitor visitor_;
	private XPredicate<FilePath,IOException> ignore_;
	private Walker walker_ = Files::walkFileTree;
	private XFunction<Path,BasicFileAttributes,IOException> readAttrsNoFollowLinks_ =
		p -> Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
	private XFunction<Path,BasicFileAttributes,IOException> readAttrs_ = p -> Files.readAttributes(p, BasicFileAttributes.class);
	private final Deque<Dir> dirs_ = new ArrayDeque<>(); // the entered directories
	private Path start_; // where the walk starts, if not at the root
	private boolean stopped_;


	FileTreeWalk(FileTree tree, FileTree.Visitor visitor)
	{
		tree_	 = tree;
		root_	 = tree.getRoot();
		visitor_ = visitor;
	}


	/**
	 * Ignores the directories the predicate accepts: they are not reported and not walked. Copy uses it to keep out of its own output.
	 * @return this
	 */
	FileTreeWalk ignore(XPredicate<FilePath,IOException> ignore)
	{
		ignore_ = ignore;
		return this;
	}


	/**
	 * Replaces the JDK walker and the attribute access, for tests.
	 * @return this
	 */
	FileTreeWalk fake(Walker walker, XFunction<Path,BasicFileAttributes,IOException> readAttrsNoFollowLinks,
		XFunction<Path,BasicFileAttributes,IOException> readAttrs)
	{
		walker_ = walker;
		readAttrsNoFollowLinks_ = readAttrsNoFollowLinks;
		readAttrs_ = readAttrs;
		return this;
	}


	/**
	 * Ends the walk after the current visitor call.
	 */
	void stop()
	{
		stopped_ = true;
	}


	void run() throws IOException
	{
		Path root = root_.toNioPath();
		Path start = start(root);
		start_ = start.equals(root) ? null : start;
		Set<FileVisitOption> options = tree_.getFollowLinks() ? EnumSet.of(FileVisitOption.FOLLOW_LINKS) : EnumSet.noneOf(FileVisitOption.class);
		walker_.walk(start, options, tree_.getMaxDepth(), this);
	}


	/**
	 * Returns where the walk starts. That is the root, unless the root is excluded and is a link
	 * or junction: then the tree consists of the content of the directory it leads to, and the walk starts
	 * there. Only the root link is followed this way, links below it are handled as the tree says.
	 * An included root link is the tree member itself, and is not followed.
	 */
	private Path start(Path root) throws IOException
	{
		if (tree_.getIncludeRoot() || !root_.getEntryType().isLink())
			return root;
		try
		{
			return root.toRealPath();
		}
		catch (NoSuchFileException e)
		{
			return root; // a broken link: there is no content
		}
	}


	/**
	 * Maps a path of the walk to the path below the root.
	 */
	private FilePath map(Path p)
	{
		if (start_ == null)
			return FilePath.of(p);
		return p.equals(start_) ? root_ : FilePath.of(root_.toNioPath().resolve(start_.relativize(p)));
	}


	private FileTree.Entry entry(Path p, BasicFileAttributes attrs)
	{
		return new FileTree.Entry(map(p), root_, dirs_.size(), attrs);
	}


	/**
	 * Returns the attributes of the entry: for a junction which the walk follows, those of its target,
	 * or the junction's own if its target is missing.
	 */
	private BasicFileAttributes attrs(Path p, BasicFileAttributes attrs)
	{
		if (!tree_.getFollowLinks() || (FilePath.EntryType.of(attrs) != FilePath.EntryType.JUNCTION))
			return attrs;
		try
		{
			return readAttrs_.apply(p);
		}
		catch (IOException e)
		{
			return attrs;
		}
	}


	private boolean isMember(FileTree.Entry entry)
	{
		if (entry.isRoot() && !tree_.getIncludeRoot())
			return false;
		if (entry.isDirectory())
			return !tree_.getExcludeDirs() && test(tree_.getDirFilter(), entry);
		return test(tree_.getFileFilter(), entry);
	}


	private static boolean test(Predicate<FileTree.Entry> predicate, FileTree.Entry entry)
	{
		return predicate == null || predicate.test(entry);
	}


	/**
	 * The root is never pruned.
	 */
	private boolean isPruned(FileTree.Entry entry)
	{
		return !entry.isRoot() && tree_.getPruneDirs() != null && tree_.getPruneDirs().test(entry);
	}


	private FileVisitResult result(FileVisitResult result)
	{
		return stopped_ ? FileVisitResult.TERMINATE : result;
	}


	@Override
	public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException
	{
		FileTree.Entry entry = entry(dir, attrs(dir, attrs));
		if (!entry.isDirectory()) // a junction which the walk opened, but does not follow
		{
			leaf(entry);
			return result(FileVisitResult.SKIP_SUBTREE);
		}
		if (isPruned(entry))
		{
			visitor_.pruned(entry);
			return result(FileVisitResult.SKIP_SUBTREE);
		}
		if ((ignore_ != null) && ignore_.test(entry.getPath()))
			return FileVisitResult.SKIP_SUBTREE;

		boolean member = isMember(entry);
		dirs_.push(new Dir(entry, member));
		if (member)
			visitor_.visit(entry);
		return result(FileVisitResult.CONTINUE);
	}


	@Override
	public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException
	{
		leaf(entry(file, attrs(file, attrs)));
		return result(FileVisitResult.CONTINUE);
	}


	/**
	 * Handles an entry the walk does not enter: a file, a link, an other entry, a directory at the depth limit,
	 * or a junction. pruneDirs also tests directories and junctions here, so that a pruned one is no member either.
	 * A member directory gets its exit at once.
	 */
	private void leaf(FileTree.Entry entry) throws IOException
	{
		if ((entry.isDirectory() || entry.getType() == FilePath.EntryType.JUNCTION) && isPruned(entry))
			visitor_.pruned(entry);
		else if (isMember(entry))
		{
			visitor_.visit(entry);
			if (entry.isDirectory())
				visitor_.exit(entry);
		}
	}


	@Override
	public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException
	{
		BasicFileAttributes linkAttrs = readLinkAttributes(file);
		FileTree.Entry link = linkAttrs != null ? entry(file, linkAttrs) : null;
		if ((link != null) && !tree_.getFollowLinks())
			leaf(link); // the walk fails to open a junction whose target is missing: unless links are followed, it is a leaf
		else if ((link != null) && isPruned(link))
			visitor_.pruned(link); // a followed link which loops or whose target is missing: pruneDirs tests the link itself
		else
			visitor_.failed(map(file), e);
		return result(FileVisitResult.CONTINUE);
	}


	/**
	 * Returns the attributes if file is a link, else null.
	 */
	private BasicFileAttributes readLinkAttributes(Path file)
	{
		try
		{
			BasicFileAttributes attrs = readAttrsNoFollowLinks_.apply(file);
			return FilePath.EntryType.of(attrs).isLink() ? attrs : null;
		}
		catch (IOException e)
		{
			return null;
		}
	}


	@Override
	public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException
	{
		Dir d = dirs_.pop();
		if (e != null)
			visitor_.failed(d.entry.getPath(), e); // reading the directory failed
		if (d.member)
			visitor_.exit(d.entry);
		return result(FileVisitResult.CONTINUE);
	}
}
