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


import static org.junit.jupiter.api.Assumptions.*;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.Charset;
import java.nio.file.FileSystems;
import java.nio.file.Path;


class IoTestUtil
{
	public static final boolean OS_WINDOWS = System.getProperty("os.name").startsWith("Windows");


	public static void assumeWindows()
	{
		assumeTrue(OS_WINDOWS);
	}


	/**
	 * Creates a Windows directory junction with mklink /J.
	 * Aborts (skips) the test if not running on Windows, or if a path is not on the default
	 * file system: mklink acts on the real disk.
	 */
	public static void createWindowsJunction(Path junction, Path target) throws IOException
	{
		assumeTrue(OS_WINDOWS
			&& (junction.getFileSystem() == FileSystems.getDefault())
			&& (target.getFileSystem() == FileSystems.getDefault()),
			"junctions need Windows and the default file system");

		// Convert paths to absolute strings to avoid relative path issues
		Process process = new ProcessBuilder("cmd.exe", "/c", "mklink", "/J",
				junction.toAbsolutePath().toString(), target.toAbsolutePath().toString())
			.redirectErrorStream(true)
			.start();

		process.getOutputStream().close(); // Immediately signal that no input will be sent

		String nativeEncoding = System.getProperty("native.encoding");
		Charset charset = (nativeEncoding != null) ? Charset.forName(nativeEncoding) : Charset.defaultCharset();
		String output;
		try (InputStream in = process.getInputStream())
		{
			output = new String(in.readAllBytes(), charset);
		}

		int exitCode;
		try
		{
			exitCode = process.waitFor();
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new InterruptedIOException("interrupted while creating junction " + junction);
		}
		if (exitCode != 0)
			throw new IOException("Failed to create junction (Exit code " + exitCode + "): " + output);
	}


	public static void createWindowsJunction(FilePath junction, FilePath target) throws IOException
	{
		createWindowsJunction(junction.toNioPath(), target.toNioPath());
	}
}
