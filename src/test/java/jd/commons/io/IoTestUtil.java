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
import java.nio.charset.Charset;


class IoTestUtil
{
	public static final boolean OS_WINDOWS = System.getProperty("os.name").startsWith("Windows");


	public static void assumeWindows()
	{
		assumeTrue(OS_WINDOWS);
	}


	public static void createWindowsJunction(FilePath junction, FilePath target) throws IOException, InterruptedException
	{
		if (!OS_WINDOWS)
			throw new UnsupportedOperationException();

		// Convert paths to absolute strings to avoid relative path issues
		String junctionAbsolute = junction.toAbsolutePath().toString();
		String targetAbsolute = target.toAbsolutePath().toString();

		Process process = new ProcessBuilder("cmd.exe", "/c", "mklink", "/J", junctionAbsolute, targetAbsolute)
			.redirectErrorStream(true)
			.start();

		process.getOutputStream().close(); // Immediately signal that no input will be sent

		String output;
		String nativeEncoding = System.getProperty("native.encoding");
		Charset charset = (nativeEncoding != null)
		    ? Charset.forName(nativeEncoding)
		    : Charset.defaultCharset();
		try (InputStream in = process.getInputStream()) {
		    output = new String(in.readAllBytes(), charset);
		}

		int exitCode = process.waitFor();
		if (exitCode != 0)
			throw new IOException("Failed to create junction (Exit code " + exitCode + "): " + output);
	}
}
