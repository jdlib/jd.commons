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
package jd.commons.io.fluent;


import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;


/**
 * Prevents a copy of a file onto itself, which would truncate the file before it is read.
 */
class SameFile
{
	/**
	 * Returns a ByteTarget which checks, right before it is opened, that it is not the file read by the source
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
	 * Returns a CharTarget which checks, right before it is opened, that it is not the file read by the source
	 * of the handler chain. The check runs inside the chain, so its exception is handled
	 * by the error mode of the chain like any other open failure.
	 */
	static CharTarget guard(IOHandler<?,?,?,?> handler, CharTarget target)
	{
		Path targetPath = pathOf(target);
		Path sourcePath = targetPath != null ? sourcePathOf(handler) : null;
		return sourcePath == null ? target : () -> {
			check(sourcePath, targetPath);
			return target.getWriter();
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
	static ByteSource keepPath(Object origin, ByteSource source)
	{
		Path path = pathOf(origin);
		if (path == null)
			return source;

		final class View implements ByteSource, PathSupplier
		{
			@Override
			public Path getPath()
			{
				return path;
			}

			@Override
			public InputStream getInputStream() throws IOException
			{
				return source.getInputStream();
			}
		}
		return new View();
	}


	/**
	 * Keeps the path of a file based target when it is wrapped or decoded:
	 * the derived source still reads the same file.
	 */
	static ByteTarget keepPath(Object origin, ByteTarget derived)
	{
		Path path = pathOf(origin);
		if (path == null)
			return derived;

		final class View implements ByteTarget, PathSupplier
		{
			@Override
			public Path getPath()
			{
				return path;
			}

			@Override
			public OutputStream getOutputStream() throws IOException
			{
				return derived.getOutputStream();
			}
		}
		return new View();
	}


	static CharSource keepPath(Object origin, CharSource source)
	{
		Path path = pathOf(origin);
		if (path == null)
			return source;

		final class View implements CharSource, PathSupplier
		{
			@Override
			public Path getPath()
			{
				return path;
			}

			@Override
			public Reader getReader() throws IOException
			{
				return source.getReader();
			}
		}
		return new View();
	}


	static CharTarget keepPath(Object origin, CharTarget target)
	{
		Path path = pathOf(origin);
		if (path == null)
			return target;

		final class View implements CharTarget, PathSupplier
		{
			@Override
			public Path getPath()
			{
				return path;
			}

			@Override
			public Writer getWriter() throws IOException
			{
				return target.getWriter();
			}
		}
		return new View();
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
}