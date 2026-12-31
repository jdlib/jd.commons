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
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import jd.commons.process.ProcessRunner;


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
	public void testCopyFailsOnExistingFileUnlessReplaceExisting(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "src/f.txt=new", "out/src/f.txt=old");
		FilePath out = temp.resolve("out");
		expectError(() -> FileTree.of(temp.resolve("src")).copy().to(out)).isA(FileAlreadyExistsException.class);
		TestTree.expectList(out, "src/", "src/f.txt=old");
		FileTree.of(temp.resolve("src")).copy(StandardCopyOption.REPLACE_EXISTING).to(out);
		TestTree.expectList(out, "src/", "src/f.txt=new");
	}


	@Test
	public void testCopySkipExisting(@FilePathTempDir FilePath temp) throws IOException
	{
		// existing files stay, missing ones are copied, also into an existing directory: a second run changes nothing
		TestTree.create(temp, "src/a.txt=new", "src/sub/b.txt=new", "src/sub/c.txt=new", "src/new/d.txt=new",
			"out/src/a.txt=old", "out/src/sub/b.txt=old");
		FilePath out = temp.resolve("out");
		FileTree tree = FileTree.of(temp.resolve("src"));
		tree.copy(FileTree.TreeCopyOption.SKIP_EXISTING, StandardCopyOption.COPY_ATTRIBUTES).to(out);
		TestTree.expectList(out, "src/", "src/a.txt=old", "src/new/", "src/new/d.txt=new", "src/sub/", "src/sub/b.txt=old", "src/sub/c.txt=new");
		tree.copy(FileTree.TreeCopyOption.SKIP_EXISTING).to(out);
		TestTree.expectList(out, "src/", "src/a.txt=old", "src/new/", "src/new/d.txt=new", "src/sub/", "src/sub/b.txt=old", "src/sub/c.txt=new");
	}


	@Test
	public void testCopySkipExistingRejectsDirectoryInPlaceOfFile(@FilePathTempDir FilePath temp) throws IOException
	{
		// skipping would hide the conflict
		TestTree.create(temp, "src/a.txt=new", "out/src/a.txt/");
		expectError(() -> FileTree.of(temp.resolve("src")).copy(FileTree.TreeCopyOption.SKIP_EXISTING).to(temp.resolve("out")))
			.isA(FileSystemException.class);
		TestTree.expectList(temp.resolve("out"), "src/", "src/a.txt/");
	}


	@Test
	public void testCopySkipExistingContradictsReplaceExisting(@FilePathTempDir FilePath temp)
	{
		expectError(() -> FileTree.of(temp).copy(FileTree.TreeCopyOption.SKIP_EXISTING, StandardCopyOption.REPLACE_EXISTING))
			.isA(IllegalArgumentException.class);
	}


	@Test
	public void testCopyAttributesSetsTimesOnlyOfCreatedDirectories(@FilePathTempDir FilePath temp) throws IOException
	{
		// a merge into an existing directory keeps its time: it is not a copy of the source directory
		TestTree.create(temp, "src/old/a.txt=a", "src/new/b.txt=b", "out/old/");
		FileTime oldSrc = FileTime.from(Instant.parse("2010-01-01T00:00:00Z"));
		FileTime newSrc = FileTime.from(Instant.parse("2011-01-01T00:00:00Z"));
		temp.resolve("src", "old").attributes().setLastModifiedTime(oldSrc);
		temp.resolve("src", "new").attributes().setLastModifiedTime(newSrc);

		FilePath out = temp.resolve("out");
		FileTree.of(temp.resolve("src")).excludeRoot().copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);

		TestTree.expectList(out, "new/", "new/b.txt=b", "old/", "old/a.txt=a");
		expectEqual(newSrc, out.resolve("new").attributes().basic().lastModifiedTime());
		expectFalse(oldSrc.equals(out.resolve("old").attributes().basic().lastModifiedTime()));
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
		FileTree.of(temp.resolve("src")).filterDirs(e -> !e.getName().equals("b")).copy(StandardCopyOption.COPY_ATTRIBUTES).to(out);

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
	public void testCopyRejectsSelectedJunction(@FilePathTempDir FilePath root) throws IOException
	{
		// a junction is a leaf unless the tree follows links, and the copy can't recreate it: it fails.
		// src/sub/j leads back to src, max depth bounds the walk in case the junction is entered
		TestTree.create(root, "src/a.txt=a", "src/sub/j => ..");
		FileTree tree = FileTree.of(root.resolve("src")).maxDepth(10);
		expectError(() -> tree.copy().to(root.resolve("out"))).isA(FileSystemException.class).message().contains("junction");

		// a junction which the tree excludes is no problem
		tree.excludeRoot().filterFiles(e -> !e.getName().equals("j")).copy().to(root.resolve("out2"));
		TestTree.expectList(root.resolve("out2"), "a.txt=a", "sub/");
		tree.excludeRoot().pruneDirs(e -> e.getName().equals("j")).copy().to(root.resolve("out3"));
		TestTree.expectList(root.resolve("out3"), "a.txt=a", "sub/");
	}


	@Test
	public void testCopyRejectsAppExecutionAlias(@FilePathTempDir FilePath temp) throws IOException
	{
		// an app execution alias is a file reparse point, which the JDK reports as other entry.
		// The test uses an alias Windows installed, it can't create one
		IoTestUtil.assumeWindows();
		String localAppData = System.getenv("LOCALAPPDATA");
		Assumptions.assumeTrue(localAppData != null);
		FilePath apps = FilePath.of(Path.of(localAppData, "Microsoft", "WindowsApps"));
		FileTree aliases = FileTree.of(apps).excludeRoot().maxDepth(1).excludeDirs().filterFiles(e -> e.getAttributes().isOther());
		FilePath alias = aliases.toList().stream().findFirst().orElse(null);
		Assumptions.assumeTrue(alias != null, "no app execution alias found");

		expectError(() -> FileTree.of(alias).copy().to(temp.resolve("out"))).isA(FileSystemException.class).message().contains("special entry");
		expectError(() -> FileTree.of(apps).pruneDirs(e -> true).copy().to(temp.resolve("out")))
			.isA(FileSystemException.class).message().contains("special entry");

		// a filter excludes them
		FileTree.of(apps).excludeRoot().pruneDirs(e -> true).filterFiles(e -> !e.getAttributes().isOther()).copy().to(temp.resolve("out2"));
		expectThat(FileTree.of(temp.resolve("out2")).filterFiles(e -> e.getAttributes().isOther()).excludeDirs().toList()).empty();
	}


	@Test
	@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD) // copying a named pipe blocks
	public void testCopyRejectsNamedPipe(@FilePathTempDir FilePath temp) throws IOException
	{
		Assumptions.assumeFalse(IoTestUtil.OS_WINDOWS);
		TestTree.create(temp, "src/a.txt=a");
		FilePath pipe = temp.resolve("src", "pipe");
		ProcessRunner.Result result = ProcessRunner.of("mkfifo", pipe.toString()).run();
		Assumptions.assumeTrue(result.exitCode() == 0, "mkfifo failed");

		expectError(() -> FileTree.of(temp.resolve("src")).copy().to(temp.resolve("out"))).isA(FileSystemException.class).message().contains("named pipe");
		FileTree.of(temp.resolve("src")).filterFiles(e -> e.getType() != FilePath.EntryType.OTHER).copy().to(temp.resolve("out2"));
		TestTree.expectList(temp.resolve("out2"), "src/", "src/a.txt=a");
	}


	@Test
	public void testCopyPrunesJunctionLoopBeforeCheckingIt(@FilePathTempDir FilePath temp) throws IOException
	{
		// r/a/j leads back to r, but pruneDirs prunes j: the loop is never entered, so the copy succeeds
		TestTree.create(temp, "r/a/x=x", "r/a/j => ..");
		FilePath out = temp.resolve("out");

		FileTree.of(temp.resolve("r")).maxDepth(4).pruneDirs(e -> e.getName().equals("j")).copy().to(out);

		TestTree.expectList(out, "r/", "r/a/", "r/a/x=x");
	}


	@Test
	public void testCopyRejectsJunctionInDestination(@FilePathTempDir FilePath temp) throws IOException
	{
		// out/src/sub is a junction to other: the copy of src/sub/f.txt must not land in other
		TestTree.create(temp, "src/sub/f.txt=f", "other/", "out/src/sub => ../../other");

		expectError(() -> FileTree.of(temp.resolve("src")).copy().to(temp.resolve("out"))).isA(FileSystemException.class);

		expectThat(TestTree.list(temp.resolve("other"))).empty();
	}


	@Test
	public void testCopyWritesThroughJunctionTarget(@FilePathTempDir FilePath temp) throws IOException
	{
		// the target itself may be a junction: the copy goes to the directory it leads to
		TestTree.create(temp, "src/a.txt=a", "real/", "out => real");

		FileTree.of(temp.resolve("src")).copy().to(temp.resolve("out"));

		TestTree.expectList(temp.resolve("real"), "src/", "src/a.txt=a");
	}


	@Test
	public void testFollowedJunctionLoopFailsInEveryOperation(@FilePathTempDir FilePath temp) throws IOException
	{
		// r/a/j leads back to r. A tree which follows links reports the loop the same way in every operation.
		// Max depth bounds the walk in case the loop is not detected
		TestTree.create(temp, "r/a/x=x", "r/a/j => ..");
		FileTree tree = FileTree.of(temp.resolve("r")).followLinks().maxDepth(4);

		expectError(() -> tree.toList()).isA(FileSystemLoopException.class);
		expectError(() -> tree.accept(e -> {})).isA(FileSystemLoopException.class);
		expectError(() -> tree.copy().to(temp.resolve("out"))).isA(FileSystemLoopException.class);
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
		// only a tree which follows links enters a junction
		FileTree tree = FileTree.of(temp.resolve("src")).followLinks().filterDirs(e -> !e.getName().startsWith("x")).maxDepth(12);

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
		expectEqual(target.resolve("dir"), FileTreeCopy.getRootTargetOrFail(fileTreeOf("dir"), target));
		expectEqual(target.resolve("file.txt"), FileTreeCopy.getRootTargetOrFail(fileTreeOf("file.txt"), target));
		expectEqual(target.resolve(cwdName), FileTreeCopy.getRootTargetOrFail(fileTreeOf("."), target));
		expectEqual(target.resolve(cwdName), FileTreeCopy.getRootTargetOrFail(fileTreeOf(""), target));
		expectEqual(target.resolve("dir"), FileTreeCopy.getRootTargetOrFail(fileTreeOf("dir/sub/.."), target));

		expectEqual(target, FileTreeCopy.getRootTargetOrFail(fileTreeOf("dir").excludeRoot(), target));

		FilePath driveRoot = FilePath.workingDir().getRoot();
		expectError(() -> FileTreeCopy.getRootTargetOrFail(FileTree.of(driveRoot), target))
			.isA(IllegalStateException.class)
			.message().contains("has no name");
		expectEqual(target, FileTreeCopy.getRootTargetOrFail(FileTree.of(driveRoot).excludeRoot(), target));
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
		// only a tree which follows links enters a junction
		TestTree.create(root, "src/file.txt=x", "out/", "src/link => ../out");
		expectCopyDoesNotDescendIntoItsOwnOutput(FileTree.of(root.resolve("src")).followLinks(), root.resolve("out"));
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
		tree = tree.maxDepth(8);
		copyAndExpectNoOwnOutput(tree, out);

		// the filter rejects src/link/copy (= the target), but the walk still descends into it:
		// the output check must also see the directories which the filter rejects
		copyAndExpectNoOwnOutput(tree.filterDirs(e -> !e.getName().equals("copy")), out);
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
		FileTree.of(src).filterDirs(e -> filtered.add(e.getPath())).filterFiles(e -> filtered.add(e.getPath())).copy().to(root.resolve("out"));

		expectEqual(List.of(src, src.resolve("file.txt")), filtered);
	}


	@Test
	public void testCopyIntoAncestorWithoutOverlap(@FilePathTempDir FilePath temp) throws IOException
	{
		// the root lies inside the target, but its content does not contain the path down to the root: no overwrite
		TestTree.create(temp, "b/src/f.txt=f", "b/src/sub/g.txt=g");
		FileTree.of(temp.resolve("b", "src")).excludeRoot().copy().to(temp.resolve("b"));
		TestTree.expectList(temp.resolve("b"), "f.txt=f", "src/", "src/f.txt=f", "src/sub/", "src/sub/g.txt=g", "sub/", "sub/g.txt=g");
	}


	@Test
	public void testCopyMissingRootCopiesNothing(@FilePathTempDir FilePath temp) throws IOException
	{
		FileTree.of(temp.resolve("missing")).copy().to(temp.resolve("out"));
		expectFalse(temp.resolve("out").existsNoFollowLinks());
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
		FileTree.of(temp.resolve("src")).excludeDirs().filterFiles(e -> e.getName().endsWith(".txt")).copy().to(out);
		TestTree.expectList(out, "src/", "src/a.txt=a", "src/s1/", "src/s1/c.txt=c", "src/s4/", "src/s4/deep/", "src/s4/deep/e.txt=e");
	}


	@Test
	public void testCopyPrunesDirs(@FilePathTempDir FilePath temp) throws IOException
	{
		TestTree.create(temp, "src/a.txt=a", "src/.git/config=c", "src/sub/.git/x=x", "src/sub/b.txt=b");
		FilePath out = temp.resolve("out");
		FileTree.of(temp.resolve("src")).excludeRoot().pruneDirs(e -> e.getName().equals(".git")).copy().to(out);
		TestTree.expectList(out, "a.txt=a", "sub/", "sub/b.txt=b");
	}


	private static void expectOverwriteExpected(FileTree tree, FilePath target)
	{
		expectError(() -> tree.copy(StandardCopyOption.REPLACE_EXISTING).to(target))
			.isA(IllegalArgumentException.class).message().contains("would overwrite");
	}
}
