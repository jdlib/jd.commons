package jd.commons.io.fluent;


import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import jd.commons.io.fluent.handler.PathSupplier;


public class PathByteTarget implements ByteTarget, PathSupplier
{
	private final Path path_;
	private final OpenOption[] options_;


	public PathByteTarget(Path path, OpenOption[] options)
	{
		path_	 = path;
		options_ = options;
	}


	@Override
	public Path getPath()
	{
		return path_;
	}


	@Override
	public OutputStream getOutputStream() throws IOException
	{
		return Files.newOutputStream(path_, options_);
	}
}
