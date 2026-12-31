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


import static deepdive.ExpectThat.*;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Tests the promise of FileTree that every operation sees the same members, so that toList() previews
 * what copy and delete act on: for a matrix of tree settings, copy creates exactly the listed members plus
 * the parents they need, and delete removes exactly the listed members, except directories which still contain
 * an entry that is no member.
 */
public class FileTreeConsistencyTest
{
	private static final String[] FIXTURE = {
		"a/x.txt=x", "a/y.dat=y", "a/b/z.txt=z", "a/b/c/w.dat=w", "e/", "f.txt=f",
		"l -> a/x.txt", "dl -> a", "broken -> missing" };


	private static Map<String,UnaryOperator<FileTree>> settings()
	{
		Map<String,UnaryOperator<FileTree>> s = new LinkedHashMap<>();
		s.put("all",							t -> t);
		s.put("excludeRoot",					FileTree::excludeRoot);
		s.put("excludeDirs",					FileTree::excludeDirs);
		s.put("excludeRoot excludeDirs",		t -> t.excludeRoot().excludeDirs());
		s.put("filterFiles txt",				t -> t.filterFiles(e -> e.getName().endsWith(".txt")));
		s.put("excludeDirs filterFiles txt",	t -> t.excludeDirs().filterFiles(e -> e.getName().endsWith(".txt")));
		s.put("filterDirs not b",				t -> t.filterDirs(e -> !e.getName().equals("b")));
		s.put("excludeDirs filterDirs not b",	t -> t.excludeDirs().filterDirs(e -> !e.getName().equals("b")));
		s.put("pruneDirs b",					t -> t.pruneDirs(e -> e.getName().equals("b")));
		s.put("excludeRoot pruneDirs b",		t -> t.excludeRoot().pruneDirs(e -> e.getName().equals("b")));
		s.put("excludeDirs pruneDirs b",		t -> t.excludeDirs().pruneDirs(e -> e.getName().equals("b")));
		s.put("maxDepth 0",						t -> t.maxDepth(0));
		s.put("maxDepth 2",						t -> t.maxDepth(2));
		s.put("excludeDirs maxDepth 2",			t -> t.excludeDirs().maxDepth(2));
		s.put("followLinks",					FileTree::followLinks);
		s.put("excludeRoot followLinks maxDepth 2", t -> t.excludeRoot().followLinks().maxDepth(2));
		return s;
	}


	@Test
	public void testCopyAndDeleteActOnListedMembersWithSymbolicLinks() throws IOException
	{
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			expectThat(check(FilePath.of(fs.getPath("/test")).createDirectories(), FIXTURE, settings())).empty();
		}
	}


	@Test
	public void testCopyAndDeleteActOnListedMembersWithJunctions(@FilePathTempDir FilePath temp) throws IOException
	{
		// copy can't recreate a junction: the copy part excludes it unless links are followed.
		// A followed broken junction is an error, which pruneDirs avoids
		String[] fixture = { "a/x.txt=x", "a/b/z.txt=z", "e/", "f.txt=f", "j => a", "gone/", "bj => gone" };
		Map<String,UnaryOperator<FileTree>> settings = new LinkedHashMap<>();
		settings().forEach((name, s) -> settings.put(name, t -> {
			FileTree tree = s.apply(t);
			return tree.getFollowLinks()
				? tree.pruneDirs(e -> e.getName().equals("bj"))
				: tree.filterFiles(e -> e.getType() != FilePath.EntryType.JUNCTION);
		}));
		// TestTree skips the test where junctions can't be created
		List<String> failures = check(temp.resolve("w").createDirectories(), fixture, settings);
		expectThat(failures).empty();
		// delete may act on junctions: it removes them, not their targets
		Map<String,UnaryOperator<FileTree>> deletes = new LinkedHashMap<>();
		settings().forEach((name, s) -> deletes.put("delete only, " + name, s));
		expectThat(checkDelete(temp.resolve("d").createDirectories(), fixture, deletes)).empty();
	}


	/**
	 * @return the failures, one per setting, empty if copy and delete act on the listed members
	 */
	private static List<String> check(FilePath base, String[] fixture, Map<String,UnaryOperator<FileTree>> settings) throws IOException
	{
		List<String> failures = new ArrayList<>();
		for (Map.Entry<String,UnaryOperator<FileTree>> s : settings.entrySet())
		{
			FilePath dir = fresh(base, fixture);
			FileTree tree = s.getValue().apply(FileTree.of(dir.resolve("r")));
			Set<String> listed = relative(dir.resolve("r"), tree.toList());

			// copy: the listed members, plus the parents of members whose parent is no member
			FilePath out = dir.resolve("out");
			tree.copy().to(out);
			FilePath rootTarget = tree.getIncludeRoot() ? out.resolve("r") : out;
			Set<String> expected = withParents(listed);
			Set<String> copied = entries(rootTarget);
			if (!copied.equals(expected))
				failures.add(s.getKey() + ": copy created " + copied + ", expected " + expected);
		}
		failures.addAll(checkDelete(base, fixture, settings));
		return failures;
	}


	private static List<String> checkDelete(FilePath base, String[] fixture, Map<String,UnaryOperator<FileTree>> settings) throws IOException
	{
		List<String> failures = new ArrayList<>();
		for (Map.Entry<String,UnaryOperator<FileTree>> s : settings.entrySet())
		{
			FilePath dir = fresh(base, fixture);
			FilePath root = dir.resolve("r");
			FileTree tree = s.getValue().apply(FileTree.of(root));
			if (!isDeleteLegal(tree))
				continue;
			Set<String> listed = relative(root, tree.toList());
			Set<String> before = entries(root);
			before.add("");

			int count = tree.delete();

			Set<String> after = entries(root);
			if (root.existsNoFollowLinks())
				after.add("");
			Set<String> removed = new TreeSet<>(before);
			removed.removeAll(after);
			// every listed member is removed, unless it is a directory which still contains an entry
			Set<String> expected = new TreeSet<>();
			for (String member : listed)
			{
				if (after.stream().noneMatch(rest -> isBelow(rest, member)))
					expected.add(member);
			}
			if (!removed.equals(expected) || count != removed.size())
				failures.add(s.getKey() + ": delete removed " + removed + " and returned " + count + ", expected " + expected);
		}
		return failures;
	}


	private static boolean isDeleteLegal(FileTree tree)
	{
		boolean restricted = tree.getFileFilter() != null || tree.getDirFilter() != null || tree.getMaxDepth() != Integer.MAX_VALUE;
		return !tree.getFollowLinks() && (!restricted || tree.getExcludeDirs());
	}


	private static FilePath fresh(FilePath base, String[] fixture) throws IOException
	{
		FilePath dir = base.resolve("case");
		if (dir.existsNoFollowLinks())
			FileTree.of(dir).delete();
		TestTree.create(dir.resolve("r").createDirectories(), fixture);
		FilePath gone = dir.resolve("r", "gone");
		if (gone.existsNoFollowLinks()) // the target of a broken junction
			gone.delete();
		return dir;
	}


	/**
	 * Returns the paths relative to root, with "/" as separator, "" for the root.
	 */
	private static Set<String> relative(FilePath root, List<FilePath> paths)
	{
		return paths.stream().map(p -> name(root, p.toNioPath())).collect(Collectors.toCollection(TreeSet::new));
	}


	/**
	 * Returns every entry below dir, relative to dir, empty if dir does not exist. It descends only into
	 * real directories: Files.walk would open a junction like a directory, and fail on a broken one.
	 */
	private static Set<String> entries(FilePath dir) throws IOException
	{
		Set<String> result = new TreeSet<>();
		if (dir.getEntryType() == FilePath.EntryType.DIRECTORY)
			addEntries(dir, dir.toNioPath(), result);
		return result;
	}


	private static void addEntries(FilePath root, Path dir, Set<String> result) throws IOException
	{
		try (DirectoryStream<Path> s = Files.newDirectoryStream(dir))
		{
			for (Path p : s)
			{
				result.add(name(root, p));
				if (FilePath.of(p).getEntryType() == FilePath.EntryType.DIRECTORY)
					addEntries(root, p, result);
			}
		}
	}


	/**
	 * Adds the parents of each path, without the root "", which the copy target is anyway.
	 */
	private static Set<String> withParents(Set<String> paths)
	{
		Set<String> result = new TreeSet<>();
		for (String p : paths)
		{
			for (int i = p.indexOf('/'); i >= 0; i = p.indexOf('/', i + 1))
				result.add(p.substring(0, i));
			result.add(p);
		}
		result.remove("");
		return result;
	}


	private static boolean isBelow(String path, String dir)
	{
		return dir.isEmpty() ? !path.isEmpty() : path.startsWith(dir + "/");
	}


	private static String name(FilePath root, Path p)
	{
		return root.toNioPath().relativize(p).toString().replace('\\', '/');
	}
}
