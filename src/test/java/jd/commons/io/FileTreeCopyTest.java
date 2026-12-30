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
import java.nio.file.FileSystemLoopException;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;


public class FileTreeCopyTest
{
	@Test
	public void testCopy(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "src/a.txt=abc", "src/sub/b.txt=1234567890", "out/");
		FilePath out = temp.resolve("out");
		FileTree.of(temp.resolve("src")).excludeRoot().copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);
		TestTree.expectList(out, "a.txt=abc", "sub/", "sub/b.txt=1234567890");

		// expect copy(StandardCopyOption.COPY_ATTRIBUTES) to set last modified time of directories
		expectEqual(temp.resolve("src", "sub").attributes().basic().lastModifiedTime(),
			out.resolve("sub").attributes().basic().lastModifiedTime());
	}


	@Test
	public void testCopyWithMaxDepthCreatesDirsAtTheLimit(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "src/a.txt=a","src/sub/b.txt=b");
		FilePath src  = temp.resolve("src");
		FilePath out  = temp.resolve("out");
		FileTree tree = FileTree.of(src).excludeRoot().maxDepth(1);

		// at the depth limit the walk reports sub/ to visitFile, without entering it: the copy creates it empty
		tree.copy().to(out);
		TestTree.expectList(out, "a.txt=a", "sub/");

		// over a full copy, where sub/ is not empty
		FileTree.of(src).excludeRoot().copy(StandardCopyOption.REPLACE_EXISTING).to(out);
		tree.copy(StandardCopyOption.REPLACE_EXISTING).to(out);
		TestTree.expectList(out, "a.txt=a", "sub/", "sub/b.txt=b");

		// with attributes
		FilePath outAttrs = temp.resolve("outAttrs");
		tree.copy(StandardCopyOption.COPY_ATTRIBUTES).to(outAttrs);
		TestTree.expectList(outAttrs, "a.txt=a", "sub/");
		expectEqual(temp.resolve("src", "sub").attributes().basic().lastModifiedTime(),
			outAttrs.resolve("sub").attributes().basic().lastModifiedTime());
	}


	@Test
	public void testCopyAttributesWithFilteredParent(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "src/b/c/f.txt=f");
		FilePath out = temp.resolve("out");

		// the filter rejects b: its copy must still be created as parent of c
		FileTree.of(temp.resolve("src")).filterDirs((p,a) -> !p.getName().equals("b")).copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);

		TestTree.expectList(out, "src/", "src/b/", "src/b/c/", "src/b/c/f.txt=f");
	}


	@Test
	public void testCopyKeepsLinks(@FilePathTempDir FilePath base) throws IOException
	{
		// the same scenario as in FileTreeCopyLinksTest, but on the default file system.
		// TestTree skips the test if the platform can't create symbolic links
		FileTreeCopyLinksTest.expectCopyKeepsLinks(base);
	}


	@Test
	public void testCopyRejectsJunctionLoop(@FilePathTempDir FilePath root) throws IOException
	{
		// src/sub/j leads back to src: a walk which enters j descends endlessly
		TestTree.create(root, "src/a.txt=a", "src/sub/j => ..");
		// max depth bounds the walk in case the loop is not detected
		FileTree tree = FileTree.of(root.resolve("src")).maxDepth(10);
		expectError(() -> tree.copy().to(root.resolve("out"))).isA(FileSystemLoopException.class);
	}


	@Test
	public void testCopyToItselfFails(@FilePathTempDir FilePath dir) throws IOException
	{
		TestTree.create(dir, "sub/");
		FilePath sub = dir.resolve("sub");
		expectError(() -> FileTree.of(dir).copy().to(dir)).isA(IllegalArgumentException.class).message().contains("cannot copy");
		expectError(() -> FileTree.of(dir).copy().to(sub)).isA(IllegalArgumentException.class).message().contains("cannot copy");
	}


	@Test
	public void testCopyOntoItselfThroughRootNameFails(@FilePathTempDir FilePath temp) throws IOException
	{
		// a/b copied into a lands on a/b: the target a is not inside a/b, but the destination a/b is
		TestTree.create(temp, "a/b/f.txt=f");
		FilePath a = temp.resolve("a");
		FilePath b = a.resolve("b");
		expectError(() -> FileTree.of(b).copy().to(a)).isA(IllegalArgumentException.class).message().contains("cannot copy");
		expectError(() -> FileTree.of(b).copy(StandardCopyOption.REPLACE_EXISTING).to(a)).isA(IllegalArgumentException.class);
		TestTree.expectList(temp, "a/", "a/b/", "a/b/f.txt=f");
	}


	@Test
	public void testCopyIntoSourceThroughJunctionFails(@FilePathTempDir FilePath temp) throws IOException
	{
		// out/a is a junction to a/sub: copying a to out would write a's content into a/sub
		TestTree.create(temp, "a/f.txt=f", "a/sub/", "out/a => ../a/sub");
		expectError(() -> FileTree.of(temp.resolve("a")).copy().to(temp.resolve("out"))).isA(IllegalArgumentException.class);
		TestTree.expectList(temp.resolve("a"), "f.txt=f", "sub/");
	}


	@Test
	public void testCopyDoesNotDescendIntoImplicitlyCreatedOutput(@FilePathTempDir FilePath temp) throws IOException
	{
		// the dir filter rejects xd, so the copy creates out/copy/src/xd only as parent of f.txt.
		// The junction xj leads to that directory: the copy must not read its own output through it,
		// and a second run must give the same result.
		TestTree.create(temp, "out/copy/src/xd/", "src/xd/f.txt=f", "src/xd/xj => ../../out/copy/src/xd");
		FilePath target = temp.resolve("out", "copy");
		target.resolve("src").deleteRecursively(); // the junction target only had to exist while creating xj
		FileTree tree = FileTree.of(temp.resolve("src")).filterDirs((p,a) -> !p.getName().startsWith("x")).maxDepth(12);

		tree.copy(StandardCopyOption.REPLACE_EXISTING).to(target);
		TestTree.expectList(target, "src/", "src/xd/", "src/xd/f.txt=f");
		tree.copy(StandardCopyOption.REPLACE_EXISTING).to(target);
		TestTree.expectList(target, "src/", "src/xd/", "src/xd/f.txt=f");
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

		expectEqual(target, fileTreeOf("dir").excludeRoot().getRootTargetOrFail(target));

		FilePath driveRoot = FilePath.workingDir().getRoot();
		expectError(() -> FileTree.of(driveRoot).getRootTargetOrFail(target))
			.isA(IllegalStateException.class)
			.message().contains("has no name");
		expectEqual(target, FileTree.of(driveRoot).excludeRoot().getRootTargetOrFail(target));
	}


	private static FileTree fileTreeOf(String name)
	{
		return FileTree.of(FilePath.of(name));
	}


	@Test
	public void testCopyIncludesNotNormalizedRoot(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "a/sub/x.txt=x", "a/y.txt=y");
		FilePath out = temp.resolve("out");
		FileTree.of(temp.resolve("a", "sub", "..")).copy().to(out);

		TestTree.expectList(out, "a/", "a/sub/", "a/sub/x.txt=x", "a/y.txt=y");
		// nothing escaped the target: besides the source, temp only contains out
		TestTree.expectList(temp, "a/", "a/sub/", "a/sub/x.txt=x", "a/y.txt=y",
			"out/", "out/a/", "out/a/sub/", "out/a/sub/x.txt=x", "out/a/y.txt=y");
	}


	@Test
	public void testCopyIncludeRootOfNamelessRootFails(@FilePathTempDir FilePath temp) throws IOException
	{
		FilePath driveRoot = temp.getRoot();
		// max depth 0 keeps the walk bounded in case the check is missing
		expectError(() -> FileTree.of(driveRoot).maxDepth(0).copy().to(temp))
			.isA(IllegalStateException.class)
			.message().contains("has no name");
	}


	@Test
	public void testCopyDoesNotDescendIntoItsOwnOutputThroughJunction(@FilePathTempDir FilePath root) throws IOException
	{
		// walkFileTree descends into junctions even without FOLLOW_LINKS
		TestTree.create(root, "src/file.txt=x", "out/", "src/link => ../out");
		expectCopyDoesNotDescendIntoItsOwnOutput(FileTree.of(root.resolve("src")), root.resolve("out"));
	}


	@Test
	public void testCopyDoesNotDescendIntoItsOwnOutputThroughFollowedSymlink(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "src/file.txt=x", "out/", "src/link -> ../out");
		expectCopyDoesNotDescendIntoItsOwnOutput(FileTree.of(root.resolve("src")).followLinks(), root.resolve("out"));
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
		// max depth limits the walk if the copy falsely descends into its own output (copy/src/link/copy/src/link).
		tree.maxDepth(8);
		copyAndExpectNoOwnOutput(tree, out);

		// the filter rejects src/link/copy (= the target), but the walk still descends into it:
		// the output check must also see the directories which the filter rejects
		copyAndExpectNoOwnOutput(tree.filterDirs((p,a) -> !p.getName().equals("copy")), out);
	}


	private void copyAndExpectNoOwnOutput(FileTree tree, FilePath out) throws IOException
	{
		TestTree.create(out, "copy/old.txt=old");
		FilePath target = out.resolve("copy");

		tree.copy().to(target);
		// src/link is copied as directory, without the copy target inside it
		TestTree.expectList(target, "old.txt=old", "src/", "src/file.txt=x", "src/link/");
		target.deleteRecursively();
	}


	@Test
	public void testCopyCallsFilterOncePerPath(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "src/file.txt=x");
		FilePath src = root.resolve("src");

		List<FilePath> filtered = new ArrayList<>();
		FileTree.of(src).filter((p,a) -> filtered.add(p)).copy().to(root.resolve("out"));

		expectEqual(List.of(src, src.resolve("file.txt")), filtered);
	}


	@Test
	public void testCopyIntoAncestorFailsIfItWouldOverwriteSource(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp,
			"a/x/x/f.txt=outer", "a/x/x/x/f.txt=inner",
			"b/src/f.txt=outer", "b/src/src/f.txt=inner",
			"c/p/q/f.txt=outer", "c/p/q/p/q/f.txt=inner");
		FilePath root_a = temp.resolve("a", "x", "x");
		FilePath root_b = temp.resolve("b", "src");
		FilePath root_c = temp.resolve("c", "p", "q");
		expectOverwriteExpected(FileTree.of(root_a), temp.resolve("a"));
		expectOverwriteExpected(FileTree.of(root_b).excludeRoot(), temp.resolve("b"));
		expectOverwriteExpected(FileTree.of(root_c).excludeRoot(), temp.resolve("c"));
		TestTree.expectList(root_a, "f.txt=outer", "x/", "x/f.txt=inner");
		TestTree.expectList(root_b, "f.txt=outer", "src/", "src/f.txt=inner");
		TestTree.expectList(root_c, "f.txt=outer", "p/", "p/q/", "p/q/f.txt=inner");
	}


	@Test
	public void testCopyExcludeDirsCreatesOnlyDirsWithFiles(@FilePathTempDir FilePath temp) throws IOException
	{
		// s2 and s3 contain no .txt file, so they are not created
		TestTree.create(temp, "src/a.txt=a", "src/b.dat=b", "src/s1/c.txt=c", "src/s2/d.dat=d", "src/s3/", "src/s4/deep/e.txt=e");
		FilePath out = temp.resolve("out");
		FileTree.of(temp.resolve("src")).excludeDirs().filterFiles((f,a) -> f.getName().endsWith(".txt")).copy().to(out);
		TestTree.expectList(out, "src/", "src/a.txt=a", "src/s1/", "src/s1/c.txt=c", "src/s4/", "src/s4/deep/", "src/s4/deep/e.txt=e");
	}


	@Test
	public void testCopySkipsDirs(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "src/a.txt=a", "src/.git/config=c", "src/sub/.git/x=x", "src/sub/b.txt=b");
		FilePath out = temp.resolve("out");
		FileTree.of(temp.resolve("src")).excludeRoot().skipDirs((d,a) -> d.getName().equals(".git")).copy().to(out);
		TestTree.expectList(out, "a.txt=a", "sub/", "sub/b.txt=b");
	}


	private static void expectOverwriteExpected(FileTree tree, FilePath target)
	{
		expectError(() -> tree.copy(StandardCopyOption.REPLACE_EXISTING).to(target))
			.isA(IllegalArgumentException.class).message().contains("would overwrite");
	}
}
