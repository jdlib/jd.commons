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
import java.nio.file.FileSystem;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import jd.commons.check.Check;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Use Jimfs to test IO features that require a specific FileSystem.
 */
class FileSystemTest
{
	@Test
	public void testUnix() throws Exception
	{
		Configuration config = Configuration.unix().toBuilder()
			.setAttributeViews("basic", "owner", "posix", "unix")
			.build();
		try (FileSystem fs = Jimfs.newFileSystem(config))
		{
			testUnix(FilePath.of(fs.getPath("/test")).createDirectories());
		}
	}


	private void testUnix(FilePath root) throws Exception
	{
		PosixFileAttributes attrs = root.attributes().posix();
		expectThat(attrs.permissions()).contains(PosixFilePermission.OWNER_READ);

		FilePath file = root.resolve("a").createFile();
		FilePath link = root.resolve("b").createSymbolicLinkTo(file);

		expectEqual(file, link.resolveSymbolicLink());
		Check.path(link, "link").isSymbolicLink();

		// setLastModifiedTime obeys the link options, unlike File.setLastModifiedTime
		FileTime fileTime = file.attributes().lastModifiedTime();
		FileTime linkTime = FileTime.from(Instant.parse("2020-01-02T03:04:05Z"));
		link.attrsNoFollowLinks().setLastModifiedTime(linkTime);
		expectEqual(linkTime, link.attrsNoFollowLinks().lastModifiedTime());
		expectEqual(fileTime, file.attributes().lastModifiedTime());
		expectEqual(fileTime, link.attributes().lastModifiedTime()); // follows the link
	}
}
