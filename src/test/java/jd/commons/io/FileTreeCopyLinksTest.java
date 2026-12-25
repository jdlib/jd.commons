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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Tests how FileTree.copy handles symbolic links.
 * Runs on Jimfs which can create symbolic links on every OS without privileges.
 * Jimfs implements Files.copy itself: These tests verify which options the copy passes,
 * {@link FileTreeCopyTest#testCopyKeepsLinks(java.nio.file.Path)} runs the same scenario on the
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
		fs.close();;
	}


	@Test
	public void testCopyKeepsLinks() throws IOException
	{
		expectCopyKeepsLinks(root);
	}


	@Test
	public void testFollowLinksCopiesLinkedDirAsDirectory() throws IOException
	{
		FilePath src   = root.resolve("src").createDirectory();
		FilePath other = root.resolve("other").createDirectory();
		other.resolve("x.txt").write().asUtf8().string("x");
		src.resolve("dlink").createSymbolicLink().to(other);
		FilePath out = root.resolve("out");

		// COPY_ATTRIBUTES must not recreate the followed link: else the copy is written through it into other
		FileTree.of(src).setFollowLinks().copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);

		expectThat(describe(out)).elems("src/", "src/dlink/", "src/dlink/x.txt");
		out.resolve("src", "dlink", "x.txt").write().asUtf8().string("changed");
		expectEqual("x", other.resolve("x.txt").read().asUtf8().all());
	}


	@Test
	public void testFollowLinksCopiesBrokenLinkAsLink() throws IOException
	{
		FilePath src = root.resolve("src").createDirectory();
		src.resolve("broken").createSymbolicLink().to(relpath(root, "missing"));
		FilePath out = root.resolve("out");

		// a followed link whose target is missing can't be followed: it is copied as link
		FileTree.of(src).setFollowLinks().copy().to(out);

		expectThat(describe(out)).elems("src/", "src/broken -> missing");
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
		FilePath src = base.resolve("src").createDirectory();
		src.resolve("a.txt").write().asUtf8().string("a");
		src.resolve("sub").createDirectory().resolve("b.txt").write().asUtf8().string("b");
		src.resolve("flink").createSymbolicLink().to(relpath(base, "a.txt"));
		src.resolve("dlink").createSymbolicLink().to(relpath(base, "sub"));
		src.resolve("broken").createSymbolicLink().to(relpath(base, "missing"));
	}


	/**
	 * @return a relative path in the file system of base, used as link target
	 */
	private static FilePath relpath(FilePath base, String name)
	{
		return FilePath.of(base.toNioPath().getFileSystem().getPath(name));
	}


	/**
	 * @return the sorted paths below dir, without following links:
	 * 		directories end with "/", links show their target
	 */
	private static List<String> describe(FilePath dir) throws IOException
	{
		Path d = dir.toNioPath();
		try (Stream<Path> stream = Files.walk(d))
		{
			return stream
				.filter(p -> !p.equals(d))
				.map(p -> describe(d, p))
				.sorted()
				.collect(Collectors.toList());
		}
	}


	private static String describe(Path dir, Path p)
	{
		String s = dir.relativize(p).toString().replace('\\', '/');
		try
		{
			if (Files.isSymbolicLink(p))
				return s + " -> " + Files.readSymbolicLink(p).toString().replace('\\', '/');
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
		return Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) ? s + "/" : s;
	}
}
