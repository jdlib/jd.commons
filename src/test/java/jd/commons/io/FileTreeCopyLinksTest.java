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
import java.nio.file.CopyOption;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemException;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Tests how FileTree.copy handles symbolic links.
 * Runs on Jimfs which can create symbolic links on every OS without privileges.
 * Jimfs implements Files.copy itself: These tests verify which options the copy passes,
 * {@link FileTreeCopyTest#testCopyKeepsLinks(FilePath)} runs the same scenario on
 * the default file system.
 */
public class FileTreeCopyLinksTest
{
	private FileSystem fs;
	private FilePath root;


	@BeforeEach
	public void beforeEach() throws IOException
	{
		fs   = Jimfs.newFileSystem(Configuration.unix());
		root = FilePath.of(fs.getPath("/test")).createDirectories();
	}


	@AfterEach
	public void afterEach() throws IOException
	{
		fs.close();
	}


	@Test
	public void testCopyKeepsLinks() throws IOException
	{
		expectCopyKeepsLinks(root);
	}


	@Test
	public void testFollowLinksCopiesLinkedDirAsDirectory() throws IOException
	{
		TestTree.create(root, "src/", "other/x.txt=x", "src/dlink -> ../other");
		FilePath out = root.resolve("out");

		// COPY_ATTRIBUTES must not recreate the followed link: else the copy is written through it into other
		FileTree.of(root.resolve("src")).followLinks().copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);

		TestTree.expectList(out, "src/", "src/dlink/", "src/dlink/x.txt=x");
		out.resolve("src", "dlink", "x.txt").write().asUtf8().string("changed");
		TestTree.expectList(root.resolve("other"), "x.txt=x");
	}


	@Test
	public void testFollowLinksCopiesBrokenLinkAsLink() throws IOException
	{
		TestTree.create(root, "src/broken -> missing");
		FilePath out = root.resolve("out");

		// a followed link whose target is missing can't be followed: it is copied as link
		FileTree.of(root.resolve("src")).followLinks().copy().to(out);

		TestTree.expectList(out, "src/", "src/broken -> missing");
	}


	@Test
	public void testToListReportsBrokenLinkRoot() throws IOException
	{
		// a root which is a broken link exists as link: it is a tree member, like a broken link below the root
		TestTree.create(root, "src/broken -> missing");
		FilePath broken = root.resolve("src", "broken");

		expectThat(FileTree.of(broken).toList()).elems(broken);
		expectThat(FileTree.of(broken).followLinks().toList()).elems(broken);
		expectThat(FileTree.of(root.resolve("src")).excludeRoot().toList()).elems(broken);
	}


	@Test
	public void testCopyRejectsDirectoryLinkInDestination() throws IOException
	{
		// dest/src/sub leads to other: the copy of src/sub/file must not land in other,
		// whether the copy creates sub as member, with attributes, or as parent of a file
		TestTree.create(root, "src/sub/file=f", "other/", "dest/src/sub -> ../../other");
		FilePath dest = root.resolve("dest");
		FileTree tree = FileTree.of(root.resolve("src"));

		expectError(() -> tree.copy().to(dest)).isA(FileSystemException.class);
		expectError(() -> tree.copy(StandardCopyOption.COPY_ATTRIBUTES).to(dest)).isA(FileSystemException.class);
		expectError(() -> tree.excludeDirs().copy().to(dest)).isA(FileSystemException.class);

		expectThat(TestTree.list(root.resolve("other"))).empty();
		TestTree.expectList(dest, "src/", "src/sub -> ../../other");
	}


	@Test
	public void testCopyRejectsLinkAboveExistingDirectory() throws IOException
	{
		// dest/src leads to elsewhere, where sub exists. excludeDirs() hides the root, so the copy first
		// meets dest/src/sub, which looks like a directory through the link: it must still check dest/src
		TestTree.create(root, "src/sub/file=f", "elsewhere/sub/", "dest/src -> ../elsewhere");

		expectError(() -> FileTree.of(root.resolve("src")).excludeDirs().copy().to(root.resolve("dest"))).isA(FileSystemException.class);

		TestTree.expectList(root.resolve("elsewhere"), "sub/");
	}


	@Test
	public void testCopyRecognizesExistingOutputDirectoryInOtherCase() throws IOException
	{
		// a file system which ignores case in lookups but compares paths with case, like macOS.
		// out/SRC exists, the copy of src merges into it under the name src. The followed link src/link leads
		// into that output: the copy must recognize out/SRC as its output and skip the link,
		// although the names differ in case. Max depth bounds the walk in case it does not
		try (FileSystem macFs = Jimfs.newFileSystem(Configuration.osX()))
		{
			FilePath base = FilePath.of(macFs.getPath("/test")).createDirectories();
			TestTree.create(base, "out/SRC/", "src/a.txt=a", "src/link -> ../out/SRC");

			FileTree.of(base.resolve("src")).followLinks().maxDepth(6).copy().to(base.resolve("out"));

			TestTree.expectList(base.resolve("out"), "SRC/", "SRC/a.txt=a");
		}
	}


	@Test
	public void testCopyRejectsBrokenLinkInDestination() throws IOException
	{
		// dest/src/sub leads nowhere: the copy must not create the link's target
		TestTree.create(root, "src/sub/file=f", "dest/src/sub -> ../../missing");

		expectError(() -> FileTree.of(root.resolve("src")).copy().to(root.resolve("dest"))).isA(FileSystemException.class);

		expectFalse(root.resolve("missing").existsNoFollowLinks());
	}


	@Test
	public void testCopyWritesThroughLinkedTarget() throws IOException
	{
		// the target itself may be a link: the copy goes to the directory it leads to
		TestTree.create(root, "src/a.txt=a", "real/", "dest -> real");

		FileTree.of(root.resolve("src")).copy().to(root.resolve("dest"));

		TestTree.expectList(root.resolve("real"), "src/", "src/a.txt=a");
	}


	@Test
	public void testCopyRejectsFileInPlaceOfEmptyDirectory() throws IOException
	{
		TestTree.create(root, "s/d/", "out/s/d=existing");

		expectError(() -> FileTree.of(root.resolve("s")).copy().to(root.resolve("out"))).isA(FileSystemException.class);

		TestTree.expectList(root.resolve("out"), "s/", "s/d=existing");
	}


	@Test
	public void testCopyRejectsDirectoryInPlaceOfFile() throws IOException
	{
		// the opposite conflict: a source file or link meets an existing directory.
		// REPLACE_EXISTING replaces files, but must not remove a directory, even an empty one
		TestTree.create(root, "s/f=f", "s/l -> f", "out/s/f/", "out/s/l/");
		FileTree tree = FileTree.of(root.resolve("s"));
		FilePath out = root.resolve("out");

		expectError(() -> tree.copy(StandardCopyOption.REPLACE_EXISTING).to(out)).isA(FileSystemException.class)
			.message().contains("directory");
		expectError(() -> tree.filterFiles(e -> e.getName().equals("l")).copy(StandardCopyOption.REPLACE_EXISTING).to(out))
			.isA(FileSystemException.class).message().contains("directory");
		TestTree.expectList(out, "s/", "s/f/", "s/l/");

		// a non-empty directory, and a copy without REPLACE_EXISTING, failed before too
		TestTree.create(root, "out/s/f/x=x");
		expectError(() -> tree.copy(StandardCopyOption.REPLACE_EXISTING).to(out)).isA(FileSystemException.class);
		expectError(() -> tree.copy().to(out)).isA(FileSystemException.class);
		TestTree.expectList(out, "s/", "s/f/", "s/f/x=x", "s/l/");
	}


	@Test
	public void testFollowLinksRejectsNoFollowLinksOption() throws IOException
	{
		TestTree.create(root, "src/f=f", "src/l -> f");
		FilePath out = root.resolve("out");

		// rejected by copy(), before anything is created
		FileTree following = FileTree.of(root.resolve("src")).followLinks();
		expectError(() -> following.copy(LinkOption.NOFOLLOW_LINKS)).isA(IllegalArgumentException.class);
		expectFalse(out.existsNoFollowLinks());

		// copy() keeps its own copy of the options: a later change of the caller's array has no effect
		CopyOption[] options = { StandardCopyOption.REPLACE_EXISTING };
		FileTarget target = following.copy(options);
		options[0] = LinkOption.NOFOLLOW_LINKS;
		target.to(out);
		TestTree.expectList(out, "src/", "src/f=f", "src/l=f");

		// without followLinks() NOFOLLOW_LINKS only repeats the default
		FilePath out2 = root.resolve("out2");
		FileTree.of(root.resolve("src")).copy(LinkOption.NOFOLLOW_LINKS).to(out2);
		TestTree.expectList(out2, "src/", "src/f=f", "src/l -> f");
	}


	@Test
	public void testCopyBrokenLinkRoot() throws IOException
	{
		// a broken link below the root is copied as link (see expectCopyKeepsLinks): the same holds for the root
		TestTree.create(root, "src/broken -> missing");
		FilePath broken = root.resolve("src", "broken");

		FileTree.of(broken).copy().to(root.resolve("out1"));
		FileTree.of(broken).followLinks().copy().to(root.resolve("out2"));

		TestTree.expectList(root.resolve("out1"), "broken -> missing");
		TestTree.expectList(root.resolve("out2"), "broken -> missing");

		// excluded, the broken link has no content to copy
		FileTree.of(broken).excludeRoot().copy().to(root.resolve("out3"));
		TestTree.expectList(root.resolve("out3"));
	}


	/**
	 * Copies, without following links,
	 * <pre>
	 * src/
	 * +-- a.txt
	 * +-- sub/b.txt
	 * +-- flink  -> a.txt
	 * +-- dlink  -> sub
	 * +-- broken -> missing
	 * </pre>
	 * and expects the links to be copied as links.
	 */
	static void expectCopyKeepsLinks(FilePath base) throws IOException
	{
		TestTree.create(base, "src/a.txt=a", "src/sub/b.txt=b", "src/flink -> a.txt", "src/dlink -> sub", "src/broken -> missing");
		FilePath out = base.resolve("out");

		FileTree.of(base.resolve("src")).copy().to(out);

		TestTree.expectList(out,
			"src/", "src/a.txt=a", "src/broken -> missing",
			"src/dlink -> sub", "src/flink -> a.txt", "src/sub/", "src/sub/b.txt=b");
	}


	@Test
	public void testCopySkipExistingKeepsLinksInTarget() throws IOException
	{
		// an existing link, also a broken one, is an existing entry: it stays, and the copy does not write through it
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath base = FilePath.of(fs.getPath("/test")).createDirectories();
			TestTree.create(base, "src/a.txt=new", "src/b.txt=new", "src/l -> a.txt", "other.txt=other",
				"out/src/a.txt -> ../../other.txt", "out/src/b.txt -> missing");
			FileTree.of(base.resolve("src")).copy(FileTree.TreeCopyOption.SKIP_EXISTING).to(base.resolve("out"));
			TestTree.expectList(base.resolve("out"), "src/", "src/a.txt -> ../../other.txt", "src/b.txt -> missing", "src/l -> a.txt");
			TestTree.expectList(base, "other.txt=other", "out/", "out/src/", "out/src/a.txt -> ../../other.txt", "out/src/b.txt -> missing",
				"out/src/l -> a.txt", "src/", "src/a.txt=new", "src/b.txt=new", "src/l -> a.txt");
		}
	}
}
