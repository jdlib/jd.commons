package jd.commons.io.fluent;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import static jd.commons.io.fluent.IO.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import deepdive.function.CheckedRunnable;
import jd.commons.util.function.UncheckedException;


public class SameFileTest
{
	private static final String CONTENT = "important";


	@Test
	public void testSameFileRejectedAndContentKept(@TempDir Path dir) throws Exception
	{
		Path p = Files.writeString(dir.resolve("a.txt"), CONTENT);
		File f = p.toFile();

		expectRejected(p, () -> Bytes.from(p).write().to(p));
		expectRejected(p, () -> Bytes.from(f).write().to(f));
		expectRejected(p, () -> Bytes.from(p).write().to(p, StandardOpenOption.APPEND));
		expectRejected(p, () -> Bytes.from(p).write().to(Bytes.to(p).wrap(o -> o)));
		expectRejected(p, () -> Bytes.from(p).write().countBytes().to(p));
		expectRejected(p, () -> Bytes.from(p).write().wrap(o -> o).to(p));
		expectRejected(p, () -> Bytes.from(p).wrap(i -> i).write().to(p));
		expectRejected(p, () -> Bytes.from(f).wrap(i -> i).write().to(f));
		expectRejected(p, () -> Bytes.from(p).asUtf8().write().asUtf8().to(p));
		expectRejected(p, () -> Bytes.from(f).asUtf8().write().asUtf8().to(f));
		expectRejected(p, () -> Bytes.from(p).asUtf8().write().wrap(w -> w).asUtf8().to(p));
		expectRejected(p, () -> Bytes.from(p).asUtf8().wrap(r -> r).write().countChars().asUtf8().to(p));
		expectRejected(p, () -> Bytes.from(f.toURI()).write().to(p));
	}


	@Test
	public void testErrorModes(@TempDir Path dir) throws Exception
	{
		Path p = Files.writeString(dir.resolve("a.txt"), CONTENT);

		expectError(() -> Bytes.from(p).write().unchecked().to(p)).isA(UncheckedException.class);
		Exception e = Bytes.from(p).write().silent(x -> {}).to(p);
		expectTrue(e instanceof FileSystemException);
		expectEqual(CONTENT, Files.readString(p));
	}


	@Test
	public void testCopyToNewAndOtherFile(@TempDir Path dir) throws Exception
	{
		Path p = Files.writeString(dir.resolve("a.txt"), CONTENT);

		Bytes.from(p).write().to(dir.resolve("new1.txt"));
		Bytes.from(p.toFile()).write().to(dir.resolve("new2.txt").toFile());
		Bytes.from(p).asUtf8().write().asUtf8().to(dir.resolve("new3.txt"));
		Bytes.from(p).write().to(dir.resolve("new4.txt"), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
		Path other = Files.writeString(dir.resolve("other.txt"), "x");
		Bytes.from(p).write().to(other);

		for (String name : new String[] { "new1.txt", "new2.txt", "new3.txt", "new4.txt", "other.txt" })
			expectEqual(CONTENT, Files.readString(dir.resolve(name)));
	}


	private void expectRejected(Path p, CheckedRunnable<?> copy) throws IOException
	{
		expectError(copy).isA(FileSystemException.class).message().endsWith(": source and target are the same file");
		expectEqual(CONTENT, Files.readString(p));
	}
}