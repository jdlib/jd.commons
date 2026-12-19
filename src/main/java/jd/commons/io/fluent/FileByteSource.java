package jd.commons.io.fluent;


import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;


class FileByteSource implements ByteSource, PathSupplier
{
	private final File file_;


	public FileByteSource(File file)
	{
		file_ = file;
	}


	@Override
	public Path getPath()
	{
		try
		{
			return file_.toPath();
		}
		catch (InvalidPathException e)
		{
			return null;
		}
	}


	@Override
	public InputStream getInputStream() throws IOException
	{
		return new FileInputStream(file_);
	}
}
