package jd.commons.io.fluent;


import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;


class FileByteTarget implements ByteTarget, PathSupplier
{
	private final File file_;
	private final boolean append_;


	public FileByteTarget(File file, boolean append)
	{
		file_   = file;
		append_ = append;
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
	public OutputStream getOutputStream() throws IOException
	{
		return new FileOutputStream(file_, append_);
	}
}
