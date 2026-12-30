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
import java.nio.file.FileSystem;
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
}
