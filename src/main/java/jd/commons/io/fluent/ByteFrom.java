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


import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import jd.commons.check.Check;
import jd.commons.check.PathLike;
import jd.commons.function.XSupplier;


/**
 * ByteFrom allows you to specify a {@link ByteSource} for byte input.
 * <ul>
 * <li>Directly specify a {@link #from(ByteSource) ByteSource}
 * <li>Directly provide a {@link #from(InputStream) InputStream} to be used as ByteSource
 * <li>Specify IO related objects which
 *     can be turned into an InputStream or ByteSource. The default implementations
 *     of these methods forward them to {@link #from(ByteSource)}
 * </ul>
 * The return value computed from the InputStream or ByteSource depends on the implementation.
 * @param<R> the result type
 * @param<E> the exception thrown by the ByteFrom methods
 */
public interface ByteFrom<R,E extends Exception>
{
	/**
	 * Accepts a ByteSource.
	 * @param source a ByteSource, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public R from(ByteSource source) throws E;


	/**
	 * Accepts an InputStream.
	 * @param in an InputStream, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public R from(InputStream in) throws E;


	/**
	 * Creates a ByteSource for the InputStream provided by the Path.
	 * @param path a path, not null
	 * @param options specifying how the path is opened
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see Files#newInputStream(Path, OpenOption...)
	 */
	public default R from(Path path, OpenOption... options) throws E
	{
		return from(new PathByteSource(Check.notNull(path, "path"), options));
	}


	/**
	 * Creates a ByteSource for the path provided by the PathLike object.
	 * Forwards the call to {@link #from(Path, OpenOption...)} using the Path provided by the PathLike.
	 * @param path a PathLike object, providing a Path, not null
	 * @param options specifying how the path is opened
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see Files#newInputStream(Path, OpenOption...)
	 */
	public default R from(PathLike path, OpenOption... options) throws E
	{
		return from(Check.notNull(path, "path").toNioPath(), options);
	}


	/**
	 * Creates a ByteSource which returns a FileInputStream for the File.
	 * @param file a file, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see FileInputStream
	 */
	public default R from(File file) throws E
	{
		Check.notNull(file, "file");
		return from(new FileByteSource(file));
	}


	/**
	 * Creates a ByteSource to read from the file with the given name.
	 * @param fileName a file name, not null or empty
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see #fromFile(String)
	 */
	public default R fromFile(String fileName) throws E
	{
		Check.notEmpty(fileName, "fileName");
		return from(new File(fileName));
	}


	/**
	 * Creates a ByteSource to return the given bytes
	 * @param bytes the bytes, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R from(byte[] bytes) throws E
	{
		Check.notNull(bytes, "bytes");
		// don't call "from(new ByteArrayInputStream(byte))", but create a ByteSource which
		// can be called repeatedly
		return from(() -> new ByteArrayInputStream(bytes));
	}


	/**
	 * Creates a ByteSource to read from a URL.
	 * @param url the URL, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R from(URL url) throws E
	{
		return from(Check.notNull(url, "url")::openStream);
	}


	/**
	 * Creates a ByteSource to read from a URLConnection.
	 * @param con the connection, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R from(URLConnection con) throws E
	{
		return from(Check.notNull(con, "con")::getInputStream);
	}


	/**
	 * Creates a ByteSource to read from the URI.
	 * @param uri a URI, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R from(URI uri) throws E
	{
		Check.notNull(uri, "uri");
		Path path;
		try
		{
			// try to turn into a Path which is preferred
			// since  we can detect writing a Path into the same Path
			path = Path.of(uri);
		}
		catch (IllegalArgumentException | FileSystemNotFoundException | SecurityException e)
		{
			path = null;
		}
		return path != null ? from(path) : from(() -> uri.toURL().openStream());
	}


	/**
	 * Creates a ByteSource to read from the channel.
	 * @param channel a channel, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see Channels#newInputStream(ReadableByteChannel)
	 */
	public default R from(ReadableByteChannel channel) throws E
	{
		Check.notNull(channel, "channel");
		return from(() -> Channels.newInputStream(channel));
	}


	/**
	 * Creates a ByteSource to read the socket.
	 * Note that when an InputStream is obtained from the socket and closed,
	 * then the socket will also be closed.
	 * @param socket a socket, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see Socket#getInputStream()
	 */
	public default R from(Socket socket) throws E
	{
		Check.notNull(socket, "socket");
		return from(socket::getInputStream);
	}


	/**
	 * Creates a ByteSource which throws the exception when an InputStream is requested.
	 * @param e either an exception (which is turned into a RuntimeException or IOException),
	 * 		or any other object which is used as message for an IOException.
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R fromError(Object e) throws E
	{
		return fromSupplier(IOHelper.getThrowsIOorRTException(e));
	}


	/**
	 * Creates a ByteSource which invokes the given supplier to return an InputStream.
	 * @param supplier a supplier, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R fromSupplier(XSupplier<? extends InputStream,?> supplier) throws E
	{
		Check.notNull(supplier, "supplier");
		return from(new GenericByteSource<>(supplier));
	}
}
