package jd.commons.io.fluent;


import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;


public interface PathSupplier
{
	public static void checkNotSamePath(Object source, Object target) throws IOException
	{
		if (source instanceof PathSupplier && target instanceof PathSupplier)
		{
			Path sourcePath = ((PathSupplier)source).getPath();
			Path targetPath = ((PathSupplier)target).getPath();
			if (Files.isSameFile(sourcePath, targetPath))
				throw new IllegalArgumentException("source equals target: " + sourcePath);
		}
	}

	public Path getPath();
}
