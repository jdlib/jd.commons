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


import java.io.Reader;
import java.nio.charset.Charset;
import java.util.function.Consumer;
import java.util.function.Function;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.function.XFunction;


/**
 * CharReadFrom allows you to specify a {@link CharSource} for char input
 * which is then used to read the content and return a result.
 * To read byte input, first specify a charset
 * @param<R> the type of the computed result
 * @param<E> the exception thrown by CharReadFrom methods
 */
public class CharReadFrom<R,E extends Exception> implements CharFrom<R,E>, AsCharset<ByteReadFrom<R,E>>
{
	/**
	 * The handler.
	 */
	protected final IOHandler<CharSource,Reader,R,E> handler_;


	/**
	 * Creates a new CharReadFrom.
	 * @param handler the handler
	 */
	public CharReadFrom(IOHandler<CharSource,Reader,R,E> handler)
	{
		handler_ = Check.notNull(handler, "handler");
	}


	/**
	 * Instructs the CharReadFrom to decode byte input using the given charset.
	 * @param charset a Charset, not null
	 * @return a new ByteReadFrom builder to specify where to read the byte content from.
	 */
	@CheckReturnValue
	@Override
	public ByteReadFrom<R,E> as(Charset charset)
	{
		Check.notNull(charset, "charset");
		return new ByteReadFrom<>(new DecodeHandler<>(handler_, charset));
	}


	@Override
	public R from(CharSource source) throws E
	{
		Check.notNull(source, "source");
		return handler_.runSupplier(source);
	}


	@Override
	public R from(Reader in) throws E
	{
		Check.notNull(in, "in");
		return handler_.runDirect(in);
	}


	/**
	 * @return a new CharReadFrom which catches any exception and returns it as result of the
	 *		operation. No checked exception is thrown by the new CharReadFrom object.
	 */
	@CheckReturnValue
	public CharReadFrom<Exception,RuntimeException> silent()
	{
		return silent(null);
	}


	/**
	 * @return a new CharReadFrom which catches any exception, forwards to the consumer
	 * 		(which for instance may log the exception) and returns the exception as result of the
	 *		operation. No checked exception is thrown by the new CharReadFrom object.
	 */
	@CheckReturnValue
	public CharReadFrom<Exception,RuntimeException> silent(Consumer<Exception> log)
	{
		return new CharReadFrom<>(new ErrorHandler<>(handler_, ErrorFunction.silent(log)));
	}


	/**
	 * @return a new CharReadFrom which catches any exception thrown by this CharReadFrom
	 * 		and rethrows it as RuntimeException.
	 */
	@CheckReturnValue
	public CharReadFrom<R,RuntimeException> unchecked()
	{
		return new CharReadFrom<>(new ErrorHandler<>(handler_, ErrorFunction.throwUnchecked()));
	}


	/**
	 * Returns a new CharReadFrom which converts thrown exceptions to a new type.
	 * @param factory a factory which receives a thrown exception. It must either
	 * 		throw its own exception of type F or create an exception of type F
	 * 		(which is then thrown). The second case makes it easy to use
	 * 		method handles to specify a factory (e.g. {@code IllegalStateException::new}).
	 * @param <F> an exception type
	 * @return the CharReadFrom
	 */
	@CheckReturnValue
	public <F extends Exception> CharReadFrom<R,F> throwing(XFunction<Exception,F,F> factory)
	{
		return new CharReadFrom<>(new ErrorHandler<>(handler_, ErrorFunction.throwing(factory)));
	}


	/**
	 * @return a new CharReadFrom which wraps the Reader of this CharReadFrom in another Reader.
	 * @param wrapper wraps a Reader
	 */
	@CheckReturnValue
	public CharReadFrom<R,E> wrap(Function<Reader,? extends Reader> wrapper)
	{
		return new CharReadFrom<>(WrapHandler.forCharSource(handler_, wrapper));
	}
}
