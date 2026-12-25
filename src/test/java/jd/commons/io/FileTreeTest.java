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
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import deepdive.actual.java.util.ListActual;


public class FileTreeTest
{
	private static FileTreeFs fs;


	@BeforeAll
	public static void beforeAll(@TempDir File temp) throws Exception
	{
		fs = new FileTreeFs(temp);
	}


	@Test
	public void testGetters() throws Exception
	{
		FileTree tree = FileTree.of(fs.root);
		expectEqual(tree.getRoot(), FileTree.of(fs.root.toNioPath()).getRoot());
		expectEqual(tree.getRoot(), FileTree.of(fs.root.toFile()).getRoot());
		expectSame(fs.root, tree.getRoot());
		expectTrue(tree.getIncludeRoot());
		expectEqual(Integer.MAX_VALUE, tree.getMaxDepth());
		expectNull(tree.getFilter());
		expectEqual(Set.of(), tree.getOptions());
		expectEqual("Tree[" + fs.root + ']', tree.toString());
	}


	@Test
	public void testSetters() throws Exception
	{
		FileTree tree = FileTree.of(fs.root);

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
		FileTree tree = FileTree.of(fs.root);

		FileTree clone = tree.clone();
		clone.setExcludeRoot();

		expectTrue(tree.getIncludeRoot());
		expectFalse(clone.getIncludeRoot());
	}


	@Test
	public void testToList() throws Exception
	{
		FileTree tree = FileTree.of(fs.root);
		expectThat(tree.toList())
			.contains().exactly(fs.root, fs.root_atxt, fs.root_sub, fs.root_sub_btxt);
		expectThat(tree.clone().setExcludeRoot().toList())
			.contains().exactly(fs.root_atxt, fs.root_sub, fs.root_sub_btxt);
		expectThat(tree.clone().addDirFilter((f,a) -> !f.getName().equals("sub")).toList())
			.contains().exactly(fs.root, fs.root_atxt, fs.root_sub_btxt);
		// empty tree
		expectThat(FileTree.of(fs.root.resolve("doesnotexist")).toList()).empty();
		// coverage for follow-links filter
		expectThat(tree.clone().setFollowLinks().addFileFilter((p,a) -> p.getName().equals("a.txt")).toList())
			.contains().exactly(fs.root, fs.root_atxt, fs.root_sub);
	}


	@Test
	public void testAccept() throws Exception
	{
		expectAccept(FileTree.of(fs.root))
			.contains().exactly(fs.root, fs.root_atxt, fs.root_sub, fs.root_sub_btxt);

		expectAccept(FileTree.of(fs.root).setExcludeRoot())
			.contains().exactly(fs.root_atxt, fs.root_sub, fs.root_sub_btxt);

		expectAccept(FileTree.of(fs.root).addFileFilter((p,a) -> p.getName().equals("a.txt")))
			.contains().exactly(fs.root, fs.root_atxt, fs.root_sub);

		expectAccept(FileTree.of(fs.root).addDirFilter((p,a) -> !p.getName().equals("sub")))
			.contains().exactly(fs.root, fs.root_atxt, fs.root_sub_btxt);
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
	public void testSkipRootProxy() throws Exception
	{
		FileTree rootTree = FileTree.of(fs.root);
		FileTree.SkipRootProxy srp = rootTree.new SkipRootProxy(new Visited());
		IOException ioe = new IOException();

		expectError(() -> srp.visitFileFailed(fs.root, ioe)).same(ioe);
		expectSame(FileVisitResult.CONTINUE, srp.visitFileFailed(fs.root_atxt, ioe));
		expectSame(FileVisitResult.TERMINATE, srp.visitFile(fs.root, null));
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
