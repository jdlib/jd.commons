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


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.attribute.AclEntryPermission;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import deepdive.actual.java.util.ListActual;


public class FileTreeTest
{
	@FilePathTempDir
	private static FilePath base;
	private static FilePath base_atxt;
	private static FilePath base_sub;
	private static FilePath base_sub_btxt;


	@BeforeAll
	public static void beforeAll() throws IOException
	{
		TestTree.create(base, "a.txt=abc", "sub/b.txt=1234567890");
		base_atxt     = base.resolve("a.txt");
		base_sub      = base.resolve("sub");
		base_sub_btxt = base_sub.resolve("b.txt");
	}


	@Test
	public void testConfiguration() throws Exception
	{
		FileTree tree = FileTree.of(base);

		expectEqual(tree.getRoot(), FileTree.of(base.toNioPath()).getRoot());
		expectEqual(tree.getRoot(), FileTree.of(base.toFile()).getRoot());
		expectSame(base, tree.getRoot());

		expectTrue(tree.getIncludeRoot());
		expectFalse(tree.excludeRoot().getIncludeRoot());

		expectNull(tree.getFileFilter());
		expectNull(tree.getDirFilter());
		expectNotNull(tree.filterFiles(e -> false).getFileFilter());
		expectNotNull(tree.filterDirs(e -> true).getDirFilter());

		expectFalse(tree.getFollowLinks());
		expectTrue(tree.followLinks().getFollowLinks());

		expectEqual(Integer.MAX_VALUE, tree.getMaxDepth());
		expectEqual(15, tree.maxDepth(15).getMaxDepth());

		expectFalse(tree.getExcludeDirs());
		expectTrue(tree.excludeDirs().getExcludeDirs());

		expectNull(tree.getPruneDirs());
		expectNotNull(tree.pruneDirs(e -> true).getPruneDirs());

		expectEqual("Tree[" + base + ']', tree.toString());
	}


	@Test
	public void testPredicatesCombine(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "a.txt", "b.txt", "a.dat", "x/", "y/", "z/");
		// filters combine with AND
		expectThat(relative(root, FileTree.of(root).excludeRoot().excludeDirs()
			.filterFiles(e -> e.getName().startsWith("a")).filterFiles(e -> e.getName().endsWith(".txt")).toList())).elems("a.txt");
		expectThat(relative(root, FileTree.of(root).excludeRoot().filterFiles(e -> false)
			.filterDirs(e -> !e.getName().equals("x")).filterDirs(e -> !e.getName().equals("y")).toList())).elems("z");
		// pruneDirs combine with OR
		expectThat(relative(root, FileTree.of(root).excludeRoot().filterFiles(e -> false)
			.pruneDirs(e -> e.getName().equals("x")).pruneDirs(e -> e.getName().equals("y")).toList())).elems("z");
	}


	@Test
	public void testFiltersOfDerivedTreesDoNotAccumulate() throws Exception
	{
		FileTree tree = FileTree.of(base);
		FileTree a = tree.filterFiles(e -> e.getName().equals("a.txt"));
		FileTree b = tree.filterFiles(e -> e.getName().equals("b.txt"));
		expectNull(tree.getFileFilter());
		expectThat(a.toList()).contains().exactly(base, base_atxt, base_sub);
		expectThat(b.toList()).contains().exactly(base, base_sub, base_sub_btxt);
	}


	@Test
	public void testToList() throws Exception
	{
		FileTree tree = FileTree.of(base);
		expectThat(tree.toList())
			.contains().exactly(base, base_atxt, base_sub, base_sub_btxt);
		expectThat(tree.excludeRoot().toList())
			.contains().exactly(base_atxt, base_sub, base_sub_btxt);
		expectThat(tree.filterDirs(e -> !e.getName().equals("sub")).toList())
			.contains().exactly(base, base_atxt, base_sub_btxt);
		expectThat(tree.excludeDirs().toList())
			.contains().exactly(base_atxt, base_sub_btxt);
		expectThat(tree.pruneDirs(e -> e.getName().equals("sub")).toList())
			.contains().exactly(base, base_atxt);
		// the root is never pruned
		expectThat(tree.pruneDirs(e -> true).toList())
			.contains().exactly(base, base_atxt);
		// empty tree
		expectThat(FileTree.of(base.resolve("doesnotexist")).toList()).empty();
		// coverage for follow-links filter
		expectThat(tree.followLinks().filterFiles(e -> e.getName().equals("a.txt")).toList())
			.contains().exactly(base, base_atxt, base_sub);
	}


	@Test
	public void testAccept() throws Exception
	{
		expectAccept(FileTree.of(base))
			.contains().exactly(base, base_atxt, base_sub, base_sub_btxt);

		expectAccept(FileTree.of(base).excludeRoot())
			.contains().exactly(base_atxt, base_sub, base_sub_btxt);

		expectAccept(FileTree.of(base).filterFiles(e -> e.getName().equals("a.txt")))
			.contains().exactly(base, base_atxt, base_sub);

		expectAccept(FileTree.of(base).filterDirs(e -> !e.getName().equals("sub")))
			.contains().exactly(base, base_atxt, base_sub_btxt);
	}


	@Test
	public void testOperationsReportUnreadableRoot(@FilePathTempDir FilePath temp) throws IOException
	{
		// an unreadable root is no missing root: every operation reports the error instead of seeing an empty tree.
		// Deny ACLs make the attributes of locked/root unreadable
		TestTree.create(temp, "locked/root/f.txt=f");
		FilePath locked = temp.resolve("locked");
		FilePath root = locked.resolve("root");
		FileTree tree = FileTree.of(root);

		try (DenyAcls acls = new DenyAcls())
		{
			acls.deny(root, AclEntryPermission.READ_ATTRIBUTES);
			acls.deny(locked, AclEntryPermission.LIST_DIRECTORY);
			Assumptions.assumeTrue(root.getEntryType() == FilePath.EntryType.UNKNOWN, "the deny ACLs did not make the root unreadable");

			expectError(() -> tree.toList()).isA(IOException.class);
			expectError(() -> tree.findFirst(e -> true)).isA(IOException.class);
			expectError(() -> tree.copy().to(temp.resolve("out"))).isA(IOException.class);
			expectError(() -> tree.delete()).isA(IOException.class);
			expectError(() -> tree.excludeRoot().delete()).isA(IOException.class);
			RecordingVisitor rec = new RecordingVisitor();
			tree.accept(rec);
			expectEqual(1, rec.log.size());
			expectTrue(rec.log.get(0).startsWith("failed "));
		}
		TestTree.expectList(root, "f.txt=f");
	}


	@Test
	public void testAcceptMissingRootIsEmpty(@FilePathTempDir FilePath temp) throws IOException
	{
		// FileTree.md: if the root does not exist, the tree is empty. toList() is, accept() must not call the visitor
		RecordingVisitor rec = new RecordingVisitor();
		FileTree.of(temp.resolve("missing")).accept(rec);
		FileTree.of(temp.resolve("missing")).excludeRoot().accept(rec);
		expectThat(rec.log).empty();
	}


	@Test
	public void testExcludedLinkRootIsFollowed() throws IOException
	{
		// with the root excluded, the tree is the content of the directory the link leads to, reported below the link.
		// Links below the root are not followed
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath base = FilePath.of(fs.getPath("/test")).createDirectories();
			TestTree.create(base, "target/f.txt=f", "target/sub/g.txt=g", "target/inner -> ../other", "other/o.txt=o", "link -> target");
			FilePath link = base.resolve("link");
			FileTree tree = FileTree.of(link).excludeRoot();

			// an included root link is a member itself
			expectThat(FileTree.of(link).toList()).elems(link);

			expectThat(relative(link, tree.toList())).elems("f.txt", "inner", "sub", "sub/g.txt");
			List<FilePath> visited = new ArrayList<>();
			tree.accept(e -> visited.add(e.getPath()));
			expectThat(relative(link, visited)).elems("f.txt", "inner", "sub", "sub/g.txt");

			tree.copy().to(base.resolve("out"));
			TestTree.expectList(base.resolve("out"), "f.txt=f", "inner -> ../other", "sub/", "sub/g.txt=g");

			expectEqual(4, tree.delete()); // f.txt, inner, sub/g.txt, sub
			expectThat(TestTree.list(base.resolve("target"))).empty();
			TestTree.expectList(base.resolve("other"), "o.txt=o");
			expectEqual("target", Files.readSymbolicLink(link.toNioPath()).toString());
		}
	}


	@Test
	public void testFindFirst(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "a/x.txt=x", "b/y.txt=y", "c.dat");
		FileTree tree = FileTree.of(root);

		FileTree.Entry found = tree.findFirst(e -> e.getName().endsWith(".txt")).orElseThrow();
		expectThat(List.of(root.resolve("a", "x.txt"), root.resolve("b", "y.txt"))).contains(found.getPath());
		expectEqual(2, found.getDepth());
		expectSame(FilePath.EntryType.REGULAR_FILE, found.getType());

		// the walk stops at the first match
		List<FilePath> tested = new ArrayList<>();
		expectTrue(tree.findFirst(e -> tested.add(e.getPath())).isPresent());
		expectThat(tested).elems(root);

		// only members are tested
		expectTrue(tree.excludeDirs().findFirst(FileTree.Entry::isDirectory).isEmpty());
		expectTrue(tree.filterFiles(e -> !e.getName().equals("c.dat")).findFirst(e -> e.getName().equals("c.dat")).isEmpty());
		expectTrue(FileTree.of(root.resolve("missing")).findFirst(e -> true).isEmpty());
	}


	@Test
	public void testEntryOfExcludedLinkRoot() throws IOException
	{
		// entries below an excluded link root report their paths below the link, relative to the link
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath base = FilePath.of(fs.getPath("/test")).createDirectories();
			TestTree.create(base, "target/sub/g.txt=g", "link -> target");
			FilePath link = base.resolve("link");

			FileTree.Entry g = FileTree.of(link).excludeRoot().findFirst(e -> e.getName().equals("g.txt")).orElseThrow();
			expectEqual(link.resolve("sub", "g.txt"), g.getPath());
			expectEqual("sub/g.txt", g.getRelativePath().toString());
			expectEqual(2, g.getDepth());

			FileTree.Entry root = FileTree.of(link).findFirst(e -> true).orElseThrow();
			expectTrue(root.isRoot());
			expectSame(FilePath.EntryType.SYMBOLIC_LINK, root.getType());
			expectSame(FilePath.EntryType.DIRECTORY, FileTree.of(link).followLinks().findFirst(e -> true).orElseThrow().getType());
		}
	}


	@Test
	public void testExcludedJunctionRootIsFollowed(@FilePathTempDir FilePath root) throws IOException
	{
		// with the root excluded, the tree is the content of the directory the junction leads to.
		// Delete removes that content and keeps the junction, which is no member
		TestTree.create(root, "target/f.txt=f", "j => target");
		FileTree tree = FileTree.of(root.resolve("j")).excludeRoot();

		expectThat(tree.toList()).elems(root.resolve("j", "f.txt"));
		expectEqual(1, tree.delete());
		TestTree.expectList(root, "j => target", "target/");
	}


	@Test
	public void testListDoesNotEnterJunctionByDefault(@FilePathTempDir FilePath root) throws IOException
	{
		// r/a/j leads back to r. A junction is a leaf unless the tree follows links. Max depth bounds the walk
		TestTree.create(root, "r/a/x=x", "r/a/j => ..");
		FilePath r = root.resolve("r");

		expectThat(relative(r, FileTree.of(r).excludeRoot().maxDepth(4).toList())).elems("a", "a/j", "a/x");
	}


	@Test
	public void testJunctionHasNoMembersBelowIt(@FilePathTempDir FilePath root) throws IOException
	{
		// t/j leads to t, so t/j/j is a junction too. A junction is a leaf: nothing below it is a member
		TestTree.create(root, "t/j => .");
		FilePath t = root.resolve("t");

		expectThat(FileTree.of(t).excludeDirs().maxDepth(2).toList()).elems(t.resolve("j"));
	}


	/**
	 * @return the paths relative to root, with "/" as separator, sorted: the walk order of siblings is unspecified
	 */
	private static List<String> relative(FilePath root, List<FilePath> paths)
	{
		return paths.stream().map(p -> root.relativize(p).toString().replace('\\', '/')).sorted().collect(Collectors.toList());
	}


	private ListActual<FilePath,?,?,?> expectAccept(FileTree tree) throws IOException
	{
		List<FilePath> visited = new ArrayList<>();
		tree.accept(e -> visited.add(e.getPath()));
		return expectThat(visited);
	}
}
