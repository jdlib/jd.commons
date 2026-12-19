package jd.commons.io.fluent;


import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import jd.commons.io.fluent.handler.IOHandler;
import jd.commons.io.fluent.handler.TransferBytesHandler;
import jd.commons.io.fluent.handler.TransferCharsHandler;


/**
 * Prevents a copy of a file onto itself, which would truncate the file before it is read.
 */
class SameFile
{
	/**
	 * Returns a target which checks, right before it is opened, that it is not the file read by the source
	 * of the handler chain. The check runs inside the chain, so its exception is handled
	 * by the error mode of the chain like any other open failure.
	 */
	static ByteTarget guard(IOHandler<?,?,?,?> handler, ByteTarget target)
	{
		Path targetPath = pathOf(target);
		Path sourcePath = targetPath != null ? sourcePathOf(handler) : null;
		return sourcePath == null ? target : () -> {
			check(sourcePath, targetPath);
			return target.getOutputStream();
		};
	}


	/**
	 * Called when the source is already open, so it exists.
	 * A target which does not exist cannot be the source.
	 */
	static void check(Path source, Path target) throws IOException
	{
		if (Files.exists(target) && Files.isSameFile(source, target))
			throw new FileSystemException(source.toString(), target.toString(), "source and target are the same file");
	}


	/**
	 * Keeps the path of a file based source when it is wrapped or decoded:
	 * the derived source still reads the same file.
	 */
	static ByteSource keepPath(Object origin, ByteSource derived)
	{
		Path path = pathOf(origin);
		return path == null ? derived : new PathByteView(path, derived);
	}


	static CharSource keepPath(Object origin, CharSource derived)
	{
		Path path = pathOf(origin);
		return path == null ? derived : new PathCharView(path, derived);
	}


	private static Path sourcePathOf(IOHandler<?,?,?,?> handler)
	{
		for (IOHandler<?,?,?,?> h = handler; h != null; h = h.getInner())
		{
			if (h instanceof TransferBytesHandler)
				return pathOf(((TransferBytesHandler)h).getSource());
			if (h instanceof TransferCharsHandler)
				return pathOf(((TransferCharsHandler)h).getSource());
		}
		return null;
	}


	private static Path pathOf(Object o)
	{
		return o instanceof PathSupplier ? ((PathSupplier)o).getPath() : null;
	}


	private static final class PathByteView implements ByteSource, PathSupplier
	{
		private final Path path_;
		private final ByteSource source_;


		PathByteView(Path path, ByteSource source)
		{
			path_	= path;
			source_	= source;
		}


		@Override
		public Path getPath()
		{
			return path_;
		}


		@Override
		public InputStream getInputStream() throws IOException
		{
			return source_.getInputStream();
		}
	}


	private static final class PathCharView implements CharSource, PathSupplier
	{
		private final Path path_;
		private final CharSource source_;


		PathCharView(Path path, CharSource source)
		{
			path_	= path;
			source_	= source;
		}


		@Override
		public Path getPath()
		{
			return path_;
		}


		@Override
		public Reader getReader() throws IOException
		{
			return source_.getReader();
		}
	}
}