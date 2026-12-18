package jd.commons.io.fluent;


import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import jd.commons.io.fluent.handler.PathSupplier;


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
		return file_.toPath();
	}


	@Override
	public InputStream getInputStream() throws IOException
	{
		return new FileInputStream(file_);
	}
}
