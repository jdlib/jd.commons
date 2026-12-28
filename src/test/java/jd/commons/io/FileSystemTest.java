package jd.commons.io;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.nio.file.FileSystem;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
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
	}
}
