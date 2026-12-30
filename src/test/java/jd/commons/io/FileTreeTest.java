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
import java.nio.file.Files;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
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
		expectFalse(tree.includeRoot(false).getIncludeRoot());

		expectNull(tree.getFilter());
		expectNotNull(tree.filterDirs((f,a) -> true).filterFiles((f,a) -> false).getFilter());

		expectFalse(tree.getFollowLinks());
		expectTrue(tree.followLinks().getFollowLinks());

		expectEqual(Integer.MAX_VALUE, tree.getMaxDepth());
		expectEqual(15, tree.maxDepth(15).getMaxDepth());

		expectFalse(tree.getExcludeDirs());
		expectTrue(tree.excludeDirs().getExcludeDirs());

		expectNull(tree.getSkipDirs());
		expectNotNull(tree.skipDirs((d,a) -> true).getSkipDirs());

		expectEqual("Tree[" + base + ']', tree.toString());
	}


	@Test
	public void testFiltersOfDerivedTreesDoNotAccumulate() throws Exception
	{
		FileTree tree = FileTree.of(base);
		FileTree a = tree.filterFiles((f,attrs) -> f.getName().equals("a.txt"));
		FileTree b = tree.filterFiles((f,attrs) -> f.getName().equals("b.txt"));
		expectNull(tree.getFilter());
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
		expectThat(tree.filterDirs((f,a) -> !f.getName().equals("sub")).toList())
			.contains().exactly(base, base_atxt, base_sub_btxt);
		expectThat(tree.excludeDirs().toList())
			.contains().exactly(base_atxt, base_sub_btxt);
		expectThat(tree.skipDirs((d,a) -> d.getName().equals("sub")).toList())
			.contains().exactly(base, base_atxt);
		// the root is never skipped
		expectThat(tree.skipDirs((d,a) -> true).toList())
			.contains().exactly(base, base_atxt);
		// empty tree
		expectThat(FileTree.of(base.resolve("doesnotexist")).toList()).empty();
		// coverage for follow-links filter
		expectThat(tree.followLinks().filterFiles((p,a) -> p.getName().equals("a.txt")).toList())
			.contains().exactly(base, base_atxt, base_sub);
	}


	@Test
	public void testAccept() throws Exception
	{
		expectAccept(FileTree.of(base))
			.contains().exactly(base, base_atxt, base_sub, base_sub_btxt);

		expectAccept(FileTree.of(base).excludeRoot())
			.contains().exactly(base_atxt, base_sub, base_sub_btxt);

		expectAccept(FileTree.of(base).filterFiles((p,a) -> p.getName().equals("a.txt")))
			.contains().exactly(base, base_atxt, base_sub);

		expectAccept(FileTree.of(base).filterDirs((p,a) -> !p.getName().equals("sub")))
			.contains().exactly(base, base_atxt, base_sub_btxt);
	}


	@Test
	public void testDelete(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "a.txt", "b.txt", "sub/a.txt", "sub/b.txt");

		FileTree tree = FileTree.of(root);
		tree.excludeDirs().filterFiles((p,a) -> p.getName().equals("a.txt")).delete();
		TestTree.expectList(root, "b.txt", "sub/", "sub/b.txt");

		expectEqual(4, tree.delete()); // <tempdir>/sub/b.txt, <tempdir>/sub/, <tempdir>/b.txt, <tempdir>/
		expectFalse(root.exists());
	}


	@Test
	public void testFilteredDeleteNeedsExcludeDirs(@FilePathTempDir FilePath root) throws IOException
	{
		// a directory filter accepts all files: the delete would delete pom.xml and src/Main.java
		TestTree.create(root, "pom.xml", "src/Main.java", "target/Main.class");
		FileTree tree = FileTree.of(root).filterDirs((d,a) -> d.getName().equals("target"));
		expectError(() -> tree.delete()).isA(IllegalStateException.class).message().contains("excludeDirs()");
		TestTree.expectList(root, "pom.xml", "src/", "src/Main.java", "target/", "target/Main.class");
	}


	@Test
	public void testDeleteWithMaxDepthNeedsExcludedDirs(@FilePathTempDir FilePath root) throws IOException
	{
		// can't set a depth limit without excludeDirs
		TestTree.create(root, "a.txt", "sub/b.txt");
		FileTree tree = FileTree.of(root).maxDepth(1);
		expectError(() -> tree.delete()).isA(IllegalStateException.class).message().contains("excludeDirs()");
		TestTree.expectList(root, "a.txt", "sub/", "sub/b.txt");

		// with excludeDirit deletes the files up to the depth limit
		expectEqual(1, tree.excludeDirs().delete());
		TestTree.expectList(root, "sub/", "sub/b.txt");
	}


	@Test
	public void testDeleteFilesKeepsDirectories(@FilePathTempDir FilePath root) throws IOException
	{
		// a file filter accepts all directories: excludeDirs() keeps them, also the empty ones
		TestTree.create(root, "a.txt", "b.dat", "sub/c.txt", "empty/");
		expectEqual(2, FileTree.of(root).excludeDirs().filterFiles((f,a) -> f.getName().endsWith(".txt")).delete());
		TestTree.expectList(root, "b.dat", "empty/", "sub/");
	}


	@Test
	public void testDeleteFilesTestsSymbolicLinks(@FilePathTempDir FilePath root) throws IOException
	{
		// the file filter also tests links: a link it rejects stays. TestTree skips the test if links can't be created
		TestTree.create(root, "a.txt", "link -> a.txt");
		expectEqual(1, FileTree.of(root).excludeDirs().filterFiles((f,a) -> f.getName().endsWith(".txt")).delete());
		TestTree.expectList(root, "link -> a.txt");
	}


	@Test
	public void testDeleteFilesTestsJunctions(@FilePathTempDir FilePath root) throws IOException
	{
		// the file filter also tests junctions: a junction it rejects stays
		TestTree.create(root, "a.txt", "sub/b.txt", "j => sub");
		expectEqual(2, FileTree.of(root).excludeDirs().filterFiles((f,a) -> f.getName().endsWith(".txt")).delete());
		TestTree.expectList(root, "j => sub", "sub/");
	}


	@Test
	public void testDeleteKeepsSkippedDirs(@FilePathTempDir FilePath root) throws IOException
	{
		// keep/ stays, and with it the root which contains it
		TestTree.create(root, "a.txt", "keep/k.txt", "sub/b.txt");
		expectEqual(3, FileTree.of(root).skipDirs((d,a) -> d.getName().equals("keep")).delete()); // a.txt, sub/b.txt, sub/
		TestTree.expectList(root, "keep/", "keep/k.txt");
	}


	@Test
	public void testDeleteFilteredFollowLinksRejected(@FilePathTempDir FilePath temp) throws IOException
	{
		FileTree tree = FileTree.of(temp).followLinks();
		expectError(() -> tree.delete()).isA(IllegalStateException.class).message("delete does not support followLinks()");
	}


	@Test
	public void testDeleteRemovesWindowsJunctionNotItsTarget(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "sub1/", "sub2/x.txt=x", "sub1/junction => ../sub2");
		TestTree.expectList(root, "sub1/", "sub1/junction => ../sub2", "sub2/", "sub2/x.txt=x");

		FileTree.of(root.resolve("sub1")).delete();
		TestTree.expectList(root, "sub2/", "sub2/x.txt=x");
	}


	@Test
	public void testDeleteRemovesReadOnlyEntrues(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		FilePath repo = root.resolve("repo");
		TestTree.create(repo, ".git/objects/ab/cdef=x", "ro.txt=y");
		for (FilePath p : List.of(repo.resolve(".git", "objects", "ab", "cdef"), repo.resolve("ro.txt"), repo.resolve(".git", "objects")))
			p.attributes().set("dos:readonly", true);

		expectEqual(6, FileTree.of(repo).delete()); // repo, .git, objects, ab, cdef, ro.txt
		expectFalse(repo.existsNoFollowLinks());
	}


	@Test
	public void testDeleteRemovesDanglingJunction(@FilePathTempDir FilePath root) throws IOException
	{
		// the tree walk fails to open a junction whose target is missing: delete must still remove it and go on
		TestTree.create(root, "gone/", "src/a.txt=a", "src/j => ../gone", "src/z.txt=z");
		Files.delete(root.resolve("gone").toNioPath());
		TestTree.expectList(root, "src/", "src/a.txt=a", "src/j => ?", "src/z.txt=z");

		expectEqual(4, FileTree.of(root.resolve("src")).delete()); // a.txt, j, z.txt, src
		expectThat(TestTree.list(root)).empty();
	}


	@Test
	public void testJunctionLoopProxyStopsRealWalk(@FilePathTempDir FilePath root) throws IOException
	{
		// FileTreeProxyTest feeds made-up events: this test checks the proxy against the JDK walk.
		// r/a/j leads back to r. The inner visitor returns CONTINUE for the looping junction,
		// the walk must still not enter j. Max depth limits the walk in case of a bug.
		TestTree.create(root, "r/a/x.txt", "r/a/j => ..");
		RecordingVisitor rec = new RecordingVisitor();
		Files.walkFileTree(root.resolve("r").toNioPath(), Set.of(), 10, new FileTree.VisitorAdapter(new FileTree.JunctionLoopProxy(rec)));

		String prefix = RecordingVisitor.name(root) + '/';
		List<String> log = rec.log.stream().map(s -> s.replace(prefix, "")).collect(Collectors.toList());
		expectThat(log).elems("pre r", "pre r/a", "failed r/a/j FileSystemLoopException", "file r/a/x.txt", "post r/a", "post r");
	}


	@Test
	public void testSkipRootProxy() throws Exception
	{
		FileTree rootTree = FileTree.of(base);
		FileTree.SkipRootProxy srp = rootTree.new SkipRootProxy(new Visited());
		IOException ioe = new IOException();

		expectError(() -> srp.visitFileFailed(base, ioe)).same(ioe);
		expectSame(FileVisitResult.CONTINUE, srp.visitFileFailed(base_atxt, ioe));
		expectSame(FileVisitResult.TERMINATE, srp.visitFile(base, null));
	}


	private ListActual<FilePath,?,?,?> expectAccept(FileTree tree) throws IOException
	{
		Visited visited = new Visited();
		tree.accept(visited);
		return expectThat(visited.list);
	}


	private static class Visited implements FileVisitor<FilePath>
	{
		public final List<FilePath> list = new ArrayList<>();


		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			list.add(dir);
			return FileVisitResult.CONTINUE;
		}


		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			list.add(file);
			return FileVisitResult.CONTINUE;
		}


		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException exc) throws IOException
		{
			return FileVisitResult.CONTINUE;
		}


		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException exc) throws IOException
		{
			return FileVisitResult.CONTINUE;
		}
	}
}
