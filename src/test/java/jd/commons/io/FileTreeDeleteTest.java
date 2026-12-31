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
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Tests FileTree.delete().
 */
public class FileTreeDeleteTest
{
	@Test
	public void testDelete(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "a.txt", "b.txt", "sub/a.txt", "sub/b.txt");

		FileTree tree = FileTree.of(root);
		tree.excludeDirs().filterFiles(e -> e.getName().equals("a.txt")).delete();
		TestTree.expectList(root, "b.txt", "sub/", "sub/b.txt");

		expectEqual(4, tree.delete()); // <tempdir>/sub/b.txt, <tempdir>/sub/, <tempdir>/b.txt, <tempdir>/
		expectFalse(root.exists());
	}


	@Test
	public void testFilteredDeleteNeedsExcludeDirs(@FilePathTempDir FilePath root) throws IOException
	{
		// a directory filter accepts all files: the delete would delete pom.xml and src/Main.java
		TestTree.create(root, "pom.xml", "src/Main.java", "target/Main.class");
		FileTree tree = FileTree.of(root).filterDirs(e -> e.getName().equals("target"));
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
		expectEqual(2, FileTree.of(root).excludeDirs().filterFiles(e -> e.getName().endsWith(".txt")).delete());
		TestTree.expectList(root, "b.dat", "empty/", "sub/");
	}


	@Test
	public void testDeleteFilesTestsSymbolicLinks(@FilePathTempDir FilePath root) throws IOException
	{
		// the file filter also tests links: a link it rejects stays. TestTree skips the test if links can't be created
		TestTree.create(root, "a.txt", "link -> a.txt");
		expectEqual(1, FileTree.of(root).excludeDirs().filterFiles(e -> e.getName().endsWith(".txt")).delete());
		TestTree.expectList(root, "link -> a.txt");
	}


	@Test
	public void testDeleteFilesTestsJunctions(@FilePathTempDir FilePath root) throws IOException
	{
		// the file filter also tests junctions: a junction it rejects stays
		TestTree.create(root, "a.txt", "sub/b.txt", "j => sub");
		expectEqual(2, FileTree.of(root).excludeDirs().filterFiles(e -> e.getName().endsWith(".txt")).delete());
		TestTree.expectList(root, "j => sub", "sub/");
	}


	@Test
	public void testDeleteKeepsPrunedDirs(@FilePathTempDir FilePath root) throws IOException
	{
		// keep/ stays, and with it the root which contains it
		TestTree.create(root, "a.txt", "keep/k.txt", "sub/b.txt");
		expectEqual(3, FileTree.of(root).pruneDirs(e -> e.getName().equals("keep")).delete()); // a.txt, sub/b.txt, sub/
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


	/**
	 * Opens the files with java.io, which on Windows does not share delete access:
	 * the files can't be deleted until the returned streams are closed.
	 */
	private static List<FileInputStream> lock(FilePath... files) throws IOException
	{
		List<FileInputStream> streams = new ArrayList<>();
		for (FilePath file : files)
			streams.add(new FileInputStream(file.toFile()));
		return streams;
	}


	private static void unlock(List<FileInputStream> streams) throws IOException
	{
		for (FileInputStream stream : streams)
			stream.close();
	}


	@Test
	public void testDeleteContinuesAfterFailure(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		// a.txt sorts before locked.txt, c and e.txt after it: the delete must go on after the failure,
		// and keep only the locked file and the directories which contain it
		TestTree.create(root, "r/a/b.txt", "r/a/locked.txt", "r/c/d.txt", "r/e.txt");
		List<FileInputStream> locks = lock(root.resolve("r", "a", "locked.txt"));
		try
		{
			expectError(() -> FileTree.of(root.resolve("r")).delete()).isA(IOException.class);
			TestTree.expectList(root, "r/", "r/a/", "r/a/locked.txt");

			// the same for a filtered delete
			TestTree.create(root, "r/a/x.tmp", "r/c/y.tmp", "r/c/keep.txt");
			FileTree tmpFiles = FileTree.of(root.resolve("r")).excludeDirs().filterFiles(e -> !e.getName().endsWith(".txt") || e.getName().equals("locked.txt"));
			expectError(tmpFiles::delete).isA(IOException.class);
			TestTree.expectList(root, "r/", "r/a/", "r/a/locked.txt", "r/c/", "r/c/keep.txt");
		}
		finally
		{
			unlock(locks);
		}
	}


	@Test
	public void testDeleteContinuesAfterPermissionFailure(@FilePathTempDir FilePath root) throws IOException
	{
		// the POSIX variant of testDeleteContinuesAfterFailure: without write permission on r/a its entries can't be deleted.
		// The failure is an AccessDeniedException of a file which is not read-only
		Assumptions.assumeTrue(root.toNioPath().getFileSystem().supportedFileAttributeViews().contains("posix"), "no POSIX permissions");
		TestTree.create(root, "r/a/x.txt", "r/a/y.txt", "r/b.txt");
		Path a = root.resolve("r", "a").toNioPath();
		Set<PosixFilePermission> original = Files.getPosixFilePermissions(a);
		Files.setPosixFilePermissions(a, PosixFilePermissions.fromString("r-x------"));
		try
		{
			Assumptions.assumeFalse(Files.isWritable(a), "the user can write without permission, e.g. root");
			IOException e = expectError(() -> FileTree.of(root.resolve("r")).delete()).isA(FileSystemException.class)
				.cast(FileSystemException.class).message().contains("failed to delete 2").back().value();
			expectEqual(2, e.getSuppressed().length);
			for (Throwable t : e.getSuppressed())
				expectTrue(t instanceof AccessDeniedException);
		}
		finally
		{
			Files.setPosixFilePermissions(a, original);
		}
		TestTree.expectList(root, "r/", "r/a/", "r/a/x.txt", "r/a/y.txt");
	}


	@Test
	public void testDeleteReportsAllFailures(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		TestTree.create(root, "r/a/x", "r/b/y", "r/c/z");
		List<FileInputStream> locks = lock(root.resolve("r", "a", "x"), root.resolve("r", "b", "y"));
		try
		{
			// several failures: one exception, which carries each failure
			FileSystemException e = expectError(() -> FileTree.of(root.resolve("r")).excludeRoot().delete())
				.cast(FileSystemException.class).message().contains("deleted 2 paths, but failed to delete 2").back().value();
			expectEqual(2, e.getSuppressed().length);
			TestTree.expectList(root, "r/", "r/a/", "r/a/x", "r/b/", "r/b/y");
		}
		finally
		{
			unlock(locks);
		}
	}


	@Test
	public void testDeleteLimitsAttachedFailures(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		int count = FileTreeDelete.MAX_FAILURES + 6;
		FilePath[] files = new FilePath[count];
		for (int i = 0; i < count; i++)
		{
			files[i] = root.resolve("r", "f" + i);
			TestTree.create(root, "r/f" + i);
		}
		List<FileInputStream> locks = lock(files);
		try
		{
			FileSystemException e = expectError(() -> FileTree.of(root.resolve("r")).delete())
				.cast(FileSystemException.class).message().contains("failed to delete " + count).back().value();
			expectEqual(FileTreeDelete.MAX_FAILURES, e.getSuppressed().length);
		}
		finally
		{
			unlock(locks);
		}
	}


	@Test
	public void testDeleteContinuesAfterUnreadableDirectory(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		// the walk can't open r/b: that is a failure of r/b, the delete goes on with r/c
		TestTree.create(root, "r/a.txt", "r/b/x.txt", "r/c/y.txt");
		try (DenyAcls acls = new DenyAcls())
		{
			acls.deny(root.resolve("r", "b"), AclEntryPermission.LIST_DIRECTORY);
			expectError(() -> FileTree.of(root.resolve("r")).delete()).isA(IOException.class);
		}
		TestTree.expectList(root, "r/", "r/b/", "r/b/x.txt");
	}


	@Test
	public void testDeleteReportsAccessDenied(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		// r/a.txt is not read-only, but the ACLs forbid its delete: the delete reports it and goes on with r/b.txt
		TestTree.create(root, "r/a.txt", "r/b.txt");
		FilePath a = root.resolve("r", "a.txt");
		try (DenyAcls acls = new DenyAcls())
		{
			denyDelete(acls, a);
			expectError(() -> FileTree.of(root.resolve("r")).delete()).isA(AccessDeniedException.class);
		}
		TestTree.expectList(root, "r/", "r/a.txt");
		expectEqual(Boolean.FALSE, Files.getAttribute(a.toNioPath(), "dos:readonly"));
	}


	@Test
	public void testDeleteRestoresReadOnlyAfterFailedRetry(@FilePathTempDir FilePath root) throws IOException
	{
		IoTestUtil.assumeWindows();
		// the delete clears the read-only attribute and tries again. If that fails too, the attribute is set again
		TestTree.create(root, "r/a.txt");
		FilePath a = root.resolve("r", "a.txt");
		a.attributes().set("dos:readonly", true);
		try (DenyAcls acls = new DenyAcls())
		{
			denyDelete(acls, a);
			expectError(() -> FileTree.of(root.resolve("r")).delete()).isA(AccessDeniedException.class);
		}
		TestTree.expectList(root, "r/", "r/a.txt");
		expectEqual(Boolean.TRUE, Files.getAttribute(a.toNioPath(), "dos:readonly"));
	}


	/**
	 * Forbids deleting the file: neither the file's ACL nor its parent's allows it.
	 */
	private static void denyDelete(DenyAcls acls, FilePath file) throws IOException
	{
		acls.deny(file, AclEntryPermission.DELETE);
		acls.deny(file.getParent(), AclEntryPermission.DELETE_CHILD);
	}


	@Test
	public void testDeleteExcludedBrokenLinkRoot() throws IOException
	{
		// an excluded broken link has no content: nothing is deleted, the link stays
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath base = FilePath.of(fs.getPath("/test")).createDirectories();
			TestTree.create(base, "l -> missing");
			expectEqual(0, FileTree.of(base.resolve("l")).excludeRoot().delete());
			TestTree.expectList(base, "l -> missing");
		}
	}


	@Test
	public void testDeleteExcludedBrokenJunctionRoot(@FilePathTempDir FilePath root) throws IOException
	{
		TestTree.create(root, "gone/", "j => gone");
		root.resolve("gone").delete();
		expectEqual(0, FileTree.of(root.resolve("j")).excludeRoot().delete());
		TestTree.expectList(root, "j => ?"); // TestTree lists a broken junction without target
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
	public void testDeleteRefusesFileSystemRoot() throws IOException
	{
		// runs on Jimfs only: a mistake here must never reach a real drive
		for (Configuration config : List.of(Configuration.unix(), Configuration.windows()))
		{
			try (FileSystem fs = Jimfs.newFileSystem(config))
			{
				FilePath fsRoot = FilePath.of(fs.getRootDirectories().iterator().next());
				TestTree.create(fsRoot, "test/a.txt=a", "test/sub/b.txt=b", "test/rootlink -> " + fsRoot);
				FilePath test = fsRoot.resolve("test");
				FilePath rootLink = test.resolve("rootlink");
				List<String> before = TestTree.list(fsRoot);

				expectRefused(FileTree.of(fsRoot));
				expectRefused(FileTree.of(fsRoot).excludeRoot());
				expectRefused(FileTree.of(fsRoot).excludeDirs().filterFiles(e -> true));
				expectRefused(FileTree.of(fsRoot).excludeDirs().maxDepth(1));
				expectRefused(FileTree.of(fsRoot).pruneDirs(e -> false));
				expectRefused(FileTree.of(test.resolve("..")).excludeRoot());
				expectRefused(FileTree.of(rootLink).excludeRoot());
				expectError(() -> fsRoot.deleteRecursively()).isA(IllegalStateException.class);
				expectThat(TestTree.list(fsRoot)).elems(before.toArray(new String[0]));

				// an included link is only unlinked: allowed
				expectEqual(1, FileTree.of(rootLink).delete());
				TestTree.expectList(test, "a.txt=a", "sub/", "sub/b.txt=b");
			}
		}
	}


	private static void expectRefused(FileTree tree)
	{
		expectError(() -> tree.delete()).isA(IllegalStateException.class).message().contains("file system root");
	}
}
