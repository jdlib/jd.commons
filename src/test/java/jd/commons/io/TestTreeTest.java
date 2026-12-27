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
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Tests the TestTree fixture: what create builds, list must report in the same notation.
 */
public class TestTreeTest
{
	@Test
	public void testRoundTripFilesAndDirectories(@FilePathTempDir FilePath temp) throws IOException
	{
		// sub/deep/ is not given: create makes it as parent, list reports it
		TestTree.create(temp, "a.txt=abc", "empty.txt", "sub/b.txt=b", "sub/deep/c.txt=c", "dir/");
		TestTree.expectList(temp,
			"a.txt=abc", "dir/", "empty.txt", "sub/", "sub/b.txt=b", "sub/deep/", "sub/deep/c.txt=c");
	}


	@Test
	public void testListOfEmptyDirectory(@FilePathTempDir FilePath temp) throws IOException
	{
		expectThat(TestTree.list(temp)).empty();
	}


	@Test
	public void testRoundTripSymlinksOnJimfs() throws IOException
	{
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath root = FilePath.of(Files.createDirectory(fs.getPath("/t")));
			TestTree.create(root, "a.txt=abc", "sub/b.txt=b", "flink -> a.txt", "dlink -> sub", "broken -> missing");
			TestTree.expectList(root,
				"a.txt=abc", "broken -> missing", "dlink -> sub", "flink -> a.txt", "sub/", "sub/b.txt=b");
		}
	}


	@Test
	public void testRoundTripSymlinksOnDefaultFileSystem(@FilePathTempDir FilePath temp) throws IOException
	{
		// aborted (skipped) if the platform can't create symbolic links, e.g. Windows without the privilege
		TestTree.create(temp, "a.txt=abc", "flink -> a.txt", "broken -> missing");
		TestTree.expectList(temp, "a.txt=abc", "broken -> missing", "flink -> a.txt");
	}


	@Test
	public void testJunctionOutsideWindowsIsAborted() throws IOException
	{
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath root = FilePath.of(Files.createDirectory(fs.getPath("/t")));
			expectError(() -> TestTree.create(root, "target/", "j => target")).isA(TestAbortedException.class);
		}
	}


	@Test
	public void testRoundTripJunction(@FilePathTempDir FilePath temp) throws IOException
	{
		IoTestUtil.assumeWindows();
		TestTree.create(temp, "target/x.txt=x", "sub/j => ../target");
		TestTree.expectList(temp, "sub/", "sub/j => ../target", "target/", "target/x.txt=x");

		Path target = temp.resolve("target").toNioPath();
		Files.delete(target.resolve("x.txt"));
		Files.delete(target);
		TestTree.expectList(temp, "sub/", "sub/j => ?");
		// the temp dir cleanup deletes the dangling junction
	}
}
