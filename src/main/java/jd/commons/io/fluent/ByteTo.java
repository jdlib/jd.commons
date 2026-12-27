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


import java.io.File;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import jd.commons.check.Check;
import jd.commons.check.PathLike;
import jd.commons.util.function.XSupplier;


/**
 * ByteTo allows you to specify a target for byte output.
 * <ul>
 * <li>Directly specify a {@link #to(OutputStream) OutputStream}
 * <li>Directly specify a {@link #to(ByteTarget) ByteTarget}
 * <li>Specify IO related objects which
 *     can be turned into an OutputStream or ByteTarget. The default implementations
 *     of these methods forward them to {@link #to(OutputStream)} or {@link #to(ByteTarget)}
 * </ul>
 * The return value computed from the Writer or ByteTarget depends on the implementation.
 * @param<R> the result type
 * @param<E> the exception thrown by the ByteTo methods
 */
public interface ByteTo<R,E extends Exception>
{
	/**
	 * Accepts a ByteTarget.
	 * @param target the target, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public R to(ByteTarget target) throws E;


	/**
	 * Accepts an OutputStream.
	 * The OutputStream will not be closed by subsequent IO operations.
	 * @param out the OutputStream, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public R to(OutputStream out) throws E;


	/**
	 * Creates a file from the file name and forwards to {@link #to(File)}.
	 * @param fileName the file name, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R toFile(String fileName) throws E
	{
		Check.notEmpty(fileName, "fileName");
		return to(new File(fileName));
	}


	/**
	 * Calls {@link #to(File, boolean) to(file, false)}.
	 * @param file a file, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R to(File file) throws E
	{
		return to(file, false);
	}


	/**
	 * Creates a ByteTarget that returns a FileOutputStream for the file.
	 * @param file a file, not null
	 * @param append true if bytes should be appended, false if not
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R to(File file, boolean append) throws E
	{
		Check.notNull(file, "file");
		return to(new FileByteTarget(file, append));
	}


	/**
	 * Creates a ByteTarget for the path.
	 * @param path a path, not null
	 * @param options optional open options
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R to(Path path, OpenOption... options) throws E
	{
		Check.notNull(path, "path");
		return to(new PathByteTarget(path, options));
	}


	/**
	 * Creates a ByteTarget for the path provided by the PathLike object.
	 * @param path provides a path, not null
	 * @param options optional open options
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R to(PathLike path, OpenOption... options) throws E
	{
		Check.notNull(path, "path");
		return to(path.toNioPath(), options);
	}


	/**
	 * Creates a ByteTarget for the channel.
	 * @param channel a channel, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see Channels#newOutputStream(WritableByteChannel)
	 */
	public default R to(WritableByteChannel channel) throws E
	{
		Check.notNull(channel, "channel");
		return to(() -> Channels.newOutputStream(channel));
	}


	/**
	 * Creates a ByteTarget for the socket.
	 * Note that when an OutputStream is obtained from the socket and closed,
	 * then the socket will also be closed.
	 * @param socket a socket, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 * @see Socket#getOutputStream()
	 */
	public default R to(Socket socket) throws E
	{
		Check.notNull(socket, "socket");
		return to(socket::getOutputStream);
	}


	/**
	 * Creates a ByteTarget which throws the exception when an OutputStream is requested.
	 * @param e either an exception (which is turned into a RuntimeException or IOException),
	 * 		or any other object which is used as message for an IOException.
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R toError(Object e) throws E
	{
		return toSupplier(IOHelper.getThrowsIOorRTException(e));
	}


	/**
	 * Calls {@link #to(OutputStream)} passing {@link OutputStream#nullOutputStream()}.
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R toNull() throws E
	{
		return to(OutputStream.nullOutputStream());
	}


	/**
	 * Creates a ByteTarget which returns the OutputStream provided by the supplier.
	 * @param supplier a supplier, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default R toSupplier(XSupplier<? extends OutputStream,?> supplier) throws E
	{
		Check.notNull(supplier, "supplier");
		return to(new GenericByteTarget<>(supplier));
	}
}
