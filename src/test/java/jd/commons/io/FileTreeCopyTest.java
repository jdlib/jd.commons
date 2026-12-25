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
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


public class FileTreeCopyTest
{
	@Test
	public void testCopy(@TempDir File temp) throws IOException
	{
		FilePath tempPath = FilePath.of(temp);

		FileTreeFs src = new FileTreeFs(tempPath.resolve("src").createDirectory());
		FilePath out = tempPath.resolve("out").createDirectory();
		FileTree.of(src.root).setExcludeRoot().copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);
		List<String> copies = FileTree.of(out).setExcludeRoot().apply(stream -> stream
			.map(p -> out.relativize(p).toString().replace('\\', '/'))
			.collect(Collectors.toList())
		);
		expectThat(copies).elems("a.txt", "sub", "sub/b.txt");

		FilePath subTarget = out.resolve("sub");
		// expect copy(StandardCopyOption.COPY_ATTRIBUTES) to set last modified time of directories
		expectEqual(src.root_sub.attributes().basic().lastModifiedTime(), subTarget.attributes().basic().lastModifiedTime());
	}


	@Test
	public void testCopyAttributesWithFilteredParent(@TempDir Path tempPath) throws IOException
	{
		FilePath temp = FilePath.of(tempPath);
		FilePath out  = temp.resolve("out");
		FilePath src  = temp.resolve("src");
		src.resolve("b", "c").createDirectories().resolve("f.txt").write().asUtf8().string("f");

		// the filter rejects b: its copy must still be created as parent of c
		FileTree.of(src).addDirFilter((p,a) -> !p.getName().equals("b")).copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);

		expectThat(listing(out)).elems("src", "src/b", "src/b/c", "src/b/c/f.txt");
	}


	@Test
	public void testCopyKeepsLinks(@TempDir Path temp) throws IOException
	{
		// the same scenario as in FileTreeCopyLinksTest, but on the default file system
		FilePath base = FilePath.of(temp);
		try
		{
			base.resolve("probe").createSymbolicLink().to(base);
		}
		catch (IOException | UnsupportedOperationException e)
		{
			assumeTrue(false, "cannot create symbolic link: " + e);
		}
		FileTreeCopyLinksTest.expectCopyKeepsLinks(base);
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
	public void testGetRootTargetOrFail()
	{
		// getRootTarget accesses no files: relative roots can be tested without writing to the working directory
		FilePath target = FilePath.of("out");
		String cwdName = FilePath.workingDir().getName();

		// relative roots with a single name have no parent, they must be copied to target/<name> nevertheless
		expectEqual(target.resolve("dir"), fileTreeOf("dir").getRootTargetOrFail(target));
		expectEqual(target.resolve("file.txt"), fileTreeOf("file.txt").getRootTargetOrFail(target));
		expectEqual(target.resolve(cwdName), fileTreeOf(".").getRootTargetOrFail(target));
		expectEqual(target.resolve(cwdName), fileTreeOf("").getRootTargetOrFail(target));
		expectEqual(target.resolve("dir"), fileTreeOf("dir/sub/..").getRootTargetOrFail(target));

		expectEqual(target, fileTreeOf("dir").setExcludeRoot().getRootTargetOrFail(target));

		FilePath driveRoot = FilePath.workingDir().getRoot();
		expectError(() -> FileTree.of(driveRoot).getRootTargetOrFail(target))
			.isA(IllegalStateException.class)
			.message().contains("has no name");
		expectEqual(target, FileTree.of(driveRoot).setExcludeRoot().getRootTargetOrFail(target));
	}


	private static FileTree fileTreeOf(String name)
	{
		return FileTree.of(FilePath.of(name));
	}


	@Test
	public void testCopyIncludesNotNormalizedRoot(@TempDir Path tempPath) throws IOException
	{
		FilePath temp = FilePath.of(tempPath);

		FilePath a = temp.resolve("a");
		a.resolve("sub").createDirectories().resolve("x.txt").write().asUtf8().string("x");
		a.resolve("y.txt").write().asUtf8().string("y");

		FilePath out = temp.resolve("out");
		FileTree.of(a.resolve("sub", "..")).copy().to(out);

		expectThat(listing(out)).elems("a", "a/sub", "a/sub/x.txt", "a/y.txt");
		// nothing escaped the target: besides the source, temp only contains out
		expectThat(listing(temp)).elems("a", "a/sub", "a/sub/x.txt", "a/y.txt",
			"out", "out/a", "out/a/sub", "out/a/sub/x.txt", "out/a/y.txt");
	}


	@Test
	public void testCopyIncludeRootOfNamelessRootFails(@TempDir Path temp) throws IOException
	{
		FilePath driveRoot = FilePath.of(temp).getRoot();
		// max depth 0 keeps the walk bounded in case the check is missing
		expectError(() -> FileTree.of(driveRoot).setMaxDepth(0).copy().to(FilePath.of(temp)))
			.isA(IllegalStateException.class)
			.message().contains("has no name");
	}


	private static List<String> listing(FilePath dir) throws IOException
	{
		return FileTree.of(dir).setExcludeRoot().apply(stream -> stream
			.map(p -> dir.relativize(p).toString().replace('\\', '/'))
			.sorted()
			.collect(Collectors.toList()));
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
}
