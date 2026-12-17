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
