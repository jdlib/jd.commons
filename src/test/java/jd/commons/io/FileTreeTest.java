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
import static jd.commons.io.fluent.FluentIO.*;
import static org.junit.jupiter.api.Assumptions.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import deepdive.actual.java.util.ListActual;


public class FileTreeTest
{
	private static FilePath root;
	private static FilePath root_atxt;
	private static FilePath root_sub;
	private static FilePath root_sub_btxt;


	@BeforeAll
	public static void beforeAll(@TempDir File temp) throws Exception
	{
		root = FilePath.of(temp);

		root_atxt = root.resolve("a.txt");
		Chars.fromString("abc").write().asUtf8().to(root_atxt);

		root_sub = root.resolve("sub");
		root_sub.createDirectory();

		root_sub_btxt = root_sub.resolve("b.txt");
		Chars.fromString("1234567890").write().asUtf8().to(root_sub_btxt);
	}


	@Test
	public void testGetters() throws Exception
	{
		FileTree tree = FileTree.of(root);
		expectEqual(tree.getRoot(), FileTree.of(root.toNioPath()).getRoot());
		expectEqual(tree.getRoot(), FileTree.of(root.toFile()).getRoot());
		expectSame(root, tree.getRoot());
		expectTrue(tree.getIncludeRoot());
		expectEqual(Integer.MAX_VALUE, tree.getMaxDepth());
		expectNull(tree.getFilter());
		expectEqual(Set.of(), tree.getOptions());
		expectEqual("Tree[" + root + ']', tree.toString());
	}


	@Test
	public void testSetters() throws Exception
	{
		FileTree tree = FileTree.of(root);

		// filter
		tree.addDirFilter((f,a) -> true);
		tree.addFileFilter((f,a) -> false);
		expectNotNull(tree.getFilter());
		tree.clearFilter();

		// maxDepth
		tree.setMaxDepth(15);
		expectEqual(15, tree.getMaxDepth());

		// include root
		tree.setExcludeRoot();
		expectFalse(tree.getIncludeRoot());

		// options
		expectThat(tree.getOptions()).empty();
		tree.setFollowLinks();
		expectThat(tree.getOptions()).elems(FileVisitOption.FOLLOW_LINKS);
	}


	@Test
	public void testClone() throws Exception
	{
		FileTree tree = FileTree.of(root);

		FileTree clone = tree.clone();
		clone.setExcludeRoot();

		expectTrue(tree.getIncludeRoot());
		expectFalse(clone.getIncludeRoot());
	}


	@Test
	public void testToList() throws Exception
	{
		FileTree tree = FileTree.of(root);
		expectThat(tree.toList())
			.contains().exactly(root, root_atxt, root_sub, root_sub_btxt);
		expectThat(tree.clone().setExcludeRoot().toList())
			.contains().exactly(root_atxt, root_sub, root_sub_btxt);
		expectThat(tree.clone().addDirFilter((f,a) -> !f.getName().equals("sub")).toList())
			.contains().exactly(root, root_atxt, root_sub_btxt);
		// empty tree
		expectThat(FileTree.of(root.resolve("doesnotexist")).toList()).empty();
		// coverage for follow-links filter
		expectThat(tree.clone().setFollowLinks().addFileFilter((p,a) -> p.getName().equals("a.txt")).toList())
			.contains().exactly(root, root_atxt, root_sub);
	}


	@Test
	public void testAccept() throws Exception
	{
		expectAccept(FileTree.of(root))
			.contains().exactly(root, root_atxt, root_sub, root_sub_btxt);

		expectAccept(FileTree.of(root).setExcludeRoot())
			.contains().exactly(root_atxt, root_sub, root_sub_btxt);

		expectAccept(FileTree.of(root).addFileFilter((p,a) -> p.getName().equals("a.txt")))
			.contains().exactly(root, root_atxt, root_sub);

		expectAccept(FileTree.of(root).addDirFilter((p,a) -> !p.getName().equals("sub")))
			.contains().exactly(root, root_atxt, root_sub_btxt);
	}


	@Test
	public void testDelete(@TempDir File temp) throws IOException
	{
		FilePath root 		= FilePath.of(temp);
		FilePath a_txt 		= root.resolve("a.txt").createFile();
		FilePath b_txt 		= root.resolve("b.txt").createFile();
		FilePath sub   		= root.resolve("sub").createDirectory();
		FilePath sub_a_txt  = sub.resolve("a.txt").createFile();
		FilePath sub_b_txt  = sub.resolve("b.txt").createFile();
		expectTrue(a_txt.isRegularFile());
		expectTrue(b_txt.isRegularFile());
		expectTrue(sub_a_txt.isRegularFile());
		expectTrue(sub_b_txt.isRegularFile());

		FileTree tree = FileTree.of(root);
		tree.clone().addFileFilter((p,a) -> p.getName().equals("a.txt")).delete();
		expectFalse(a_txt.exists());
		expectTrue(b_txt.exists());
		expectFalse(sub_a_txt.exists());
		expectTrue(sub.exists());
		expectTrue(sub_b_txt.exists());

		expectEqual(4, tree.delete()); // <tempdir>/sub/b.txt, <tempdir>/sub/, <tempdir>/b.txt, <tempdir>/
		expectFalse(root.exists());
	}

	@Test
	public void testDeleteFiltered(@TempDir File temp) throws IOException
	{
		FilePath root = FilePath.of(temp);
		FilePath sub  = root.resolve("sub").createDirectory();
		FileTree tree = FileTree.of(root).setExcludeRoot().addDirFilter((fp,attr) -> false);
		expectEqual(0, tree.delete());
		expectTrue(sub.existsNoFollowLinks());
	}


	@Test
	public void testDeleteFilteredFollowLinksRejected(@TempDir File temp) throws IOException
	{
		FileTree tree = FileTree.of(temp).setOptions(FileVisitOption.FOLLOW_LINKS);
		expectError(() -> tree.delete()).isA(IllegalStateException.class).message("delete does not support FileVisitOption.FOLLOW_LINKS");
	}


	@Test
	public void testDeleteRemovesWindowsJunctionNotItsTarget(@TempDir Path temp) throws Exception
	{
		IoTestUtil.assumeWindows();
		FilePath root = FilePath.of(temp);

		FilePath sub1 = root.resolve("sub1").createDirectory();
		FilePath sub2 = root.resolve("sub2").createDirectory();
		FilePath junction = sub1.resolve("junction");
		IoTestUtil.createWindowsJunction(junction, sub2);
		try
		{
			expectTrue(sub1.existsNoFollowLinks());
			expectTrue(junction.existsNoFollowLinks());
			expectTrue(sub2.existsNoFollowLinks());

			FileTree.of(sub1).delete();
			expectFalse(sub1.existsNoFollowLinks());
			expectFalse(junction.existsNoFollowLinks());
			expectTrue(sub2.existsNoFollowLinks());
		}
		finally
		{
			junction.deleteIfExists();
		}
	}


	@Test
	public void testCopy(@TempDir File temp) throws IOException
	{
		FilePath target = FilePath.of(temp);
		FileTree.of(root).setExcludeRoot().copy(StandardCopyOption.COPY_ATTRIBUTES).to(target);
		List<String> copies = FileTree.of(temp).setExcludeRoot().apply(stream -> stream
			.map(p -> target.relativize(p).toString().replace('\\', '/'))
			.collect(Collectors.toList())
		);
		expectThat(copies).elems("a.txt", "sub", "sub/b.txt");

		FilePath subTarget = target.resolve("sub");
		// expect copy(StandardCopyOption.COPY_ATTRIBUTES) to set last modified time of directories
		expectEqual(root_sub.attributes().basic().lastModifiedTime(), subTarget.attributes().basic().lastModifiedTime());

		FilePath sub2Target = FileTree.of(subTarget).copy().toSibling("sub2"); // covers FileTreeTarget.toSibling()
		expectTrue(subTarget.exists());
		expectTrue(sub2Target.exists());
		expectEqual(target.resolve("sub2"), sub2Target);
	}


	@Test
	public void testCopyToItselfFails(@TempDir Path temp) throws IOException
	{
		FilePath dir = FilePath.of(temp);
		FilePath sub = dir.resolve("sub").createDirectory();
		expectError(() -> FileTree.of(dir).copy().to(dir)).isA(IllegalArgumentException.class).message().contains("cannot copy");
		expectError(() -> FileTree.of(dir).copy().to(sub)).isA(IllegalArgumentException.class).message().contains("cannot copy");
	}


	@Test
	public void testCopyDoesNotDescendIntoItsOwnOutputThroughJunction(@TempDir Path temp) throws Exception
	{
		IoTestUtil.assumeWindows();

		FilePath root = FilePath.of(temp);
		FilePath src  = root.resolve("src").createDirectory();
		FilePath out  = root.resolve("out").createDirectory();
		FilePath link = src.resolve("link");
		IoTestUtil.createWindowsJunction(link, out); // walkFileTree descends into junctions even without FOLLOW_LINKS
		try
		{
			expectCopyDoesNotDescendIntoItsOwnOutput(FileTree.of(src), out);
		}
		finally
		{
			link.deleteIfExists();
		}
	}


	@Test
	public void testCopyDoesNotDescendIntoItsOwnOutputThroughFollowedSymlink(@TempDir Path temp) throws Exception
	{
		FilePath root = FilePath.of(temp);
		FilePath src  = root.resolve("src").createDirectory();
		FilePath out  = root.resolve("out").createDirectory();
		FilePath link = src.resolve("link");
		try
		{
			link.createSymbolicLink().to(out);
		}
		catch (IOException | UnsupportedOperationException e)
		{
			assumeTrue(false, "cannot create symbolic link: " + e);
		}
		expectCopyDoesNotDescendIntoItsOwnOutput(FileTree.of(src).setFollowLinks(), out);
	}


	/**
	 * src/
	 * +-- file.txt
	 * +-- link/ -> out/
	 * out/
	 * +-- copy/ [the target of the copy operation]
	 *     +-- old.txt
	 */
	private void expectCopyDoesNotDescendIntoItsOwnOutput(FileTree tree, FilePath out) throws IOException
	{
		Chars.fromString("x").write().asUtf8().to(tree.getRoot().resolve("file.txt"));
		FilePath target = out.resolve("copy");

		// max depth limits the walk if the copy falsely descends into its own output (copy/src/link/copy/src/link).
		tree.setMaxDepth(8);
		copyAndExpectNoOwnOutput(tree, target);

		// the filter rejects src/link/copy (= the target), but the walk still descends into it:
		// the output check must also see the directories which the filter rejects
		copyAndExpectNoOwnOutput(tree.clone().addDirFilter((p,a) -> !p.getName().equals("copy")), target);
	}


	private void copyAndExpectNoOwnOutput(FileTree tree, FilePath target) throws IOException
	{
		Chars.fromString("old").write().asUtf8().to(target.createDirectories().resolve("old.txt"));

		tree.copy().to(target);
		expectTrue(target.resolve("src", "file.txt").exists());
		expectTrue(target.resolve("src", "link").isDirectory());
		expectFalse(target.resolve("src", "link", "copy").exists());
		target.deleteRecursively();
	}


	@Test
	public void testCopyCallsFilterOncePerPath(@TempDir Path temp) throws IOException
	{
		FilePath root = FilePath.of(temp);
		FilePath src = root.resolve("src").createDirectory();
		Chars.fromString("x").write().asUtf8().to(src.resolve("file.txt"));

		List<FilePath> filtered = new ArrayList<>();
		FileTree.of(src).addFilter((p,a) -> filtered.add(p)).copy().to(root.resolve("out"));

		expectEqual(List.of(src, src.resolve("file.txt")), filtered);
	}


	@Test
	public void testSkipRootProxy() throws Exception
	{
		FileTree rootTree = FileTree.of(root);
		FileTree.SkipRootProxy srp = rootTree.new SkipRootProxy(new Visited());
		IOException ioe = new IOException();

		expectError(() -> srp.visitFileFailed(root, ioe)).same(ioe);
		expectSame(FileVisitResult.CONTINUE, srp.visitFileFailed(root_atxt, ioe));
		expectSame(FileVisitResult.TERMINATE, srp.visitFile(root, null));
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
