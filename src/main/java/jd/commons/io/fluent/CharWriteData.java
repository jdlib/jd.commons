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
 * Copyright 2025 the original author or authors.
 */
package jd.commons.io.fluent;


import java.io.Writer;
import java.util.Arrays;
import java.util.function.Consumer;
import javax.annotation.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.io.fluent.handler.ErrorFunction;
import jd.commons.util.function.UncheckedException;
import jd.commons.util.function.XConsumer;
import jd.commons.util.function.XFunction;


/**
 * CharWriteData allows to specify what to write to a {@link CharTarget}.
 * @param<R> the result type of any write operation
 * @param<E> the exception thrown by any write operation
 */
public class CharWriteData<R,E extends Exception>
{
	protected final CharTarget target_;
	protected final ErrorFunction<?,R,E> error_;


	/**
	 * Creates a new CharWriteData instance.
	 * @param target the target to write to, not null
	 * @param error handles errors, not null
	 */
	public CharWriteData(CharTarget target, ErrorFunction<?,R,E> error)
	{
		target_ = Check.notNull(target, "target");
		error_	= Check.notNull(error, "error");
	}


	/**
	 * Writes the given CharSequence to the target.
	 * @param s the CharSequence, not null
	 * @return the write result
	 * @throws E thrown if an error occurs
	 */
	public R string(CharSequence s) throws E
	{
		Check.notNull(s, "s");
		return apply(writer -> writer.append(s));
	}


	/**
	 * Forwards to {@link #lines(Iterable)}.
	 */
	public R lines(CharSequence... lines) throws E
	{
		Check.notNull(lines, "lines");
		return lines(Arrays.asList(lines));
	}


	/**
	 * Writes the given CharSequences as lines to the target.
	 * <code>System.lineSeparator()</code> is used as line separator.
	 * @param lines the lines, not null
	 * @return the write result
	 * @throws E thrown if an error occurs
	 */
	public R lines(Iterable<? extends CharSequence> lines) throws E
	{
		Check.notNull(lines, "lines");
		return linesUsingSeparator(System.lineSeparator(), lines);
	}


	/**
	 * Writes the given CharSequences as lines to the target.
	 * @param separator the line separator, not null
	 * @param lines the lines, not null
	 * @return the write result
	 * @throws E thrown if an error occurs
	 */
	public R linesUsingSeparator(String separator, Iterable<? extends CharSequence> lines) throws E
	{
		Check.notNull(separator, "separator");
		Check.notNull(lines, "lines");
		return apply(writer -> {
			for (CharSequence line : lines)
			{
				writer.append(line);
				writer.write(separator);
			}
		});
	}


	/**
	 * Writes the chars of this CharWriteData to a Writer consumer.
	 * @param consumer a consumer of a Writer
	 * @return the write result
	 * @throws E thrown if an error occurs
	 */
	public R apply(XConsumer<Writer,?> consumer) throws E
	{
		Check.notNull(consumer, "consumer");
		try (Writer writer = target_.getWriter())
		{
			consumer.accept(writer);
			return null;
		}
		catch (Exception e)
		{
			UncheckedException.restoreInterrupt(e);
			return error_.handleException(e);
		}
	}


	/**
	 * @return a new CharWriteData which catches any exception and returns it as result of the
	 *     operation. No checked exceptions are thrown by the new CharWriteData.
	 */
	@CheckReturnValue
	public CharWriteData<Exception,RuntimeException> silent(Consumer<Exception> log)
	{
		return new CharWriteData<>(target_, ErrorFunction.silent(log));
	}


	/**
	 * Returns new CharWriteData which converts thrown exceptions to a new type.
	 * @param factory a factory which receives a thrown exception. It must either
	 * 		throw an own exception of type F or create an exception of type F
	 * 		(which is then thrown). The second case makes it easy to use
	 * 		method handles to specify a factory (e.g. {@code IllegalStateException::new}).
	 * @param <F> an exception type
	 * @return the CharWriteData
	 */
	@CheckReturnValue
	public <F extends Exception> CharWriteData<Void,F> throwing(XFunction<Exception,F,F> factory)
	{
		return new CharWriteData<>(target_, ErrorFunction.throwing(factory));
	}


	/**
	 * @return a new CharWriteData which catches any exception thrown by this CharWriteData
	 * 		and rethrows it as RuntimeException.
	 */
	@CheckReturnValue
	public CharWriteData<R,RuntimeException> unchecked()
	{
		return new CharWriteData<>(target_, ErrorFunction.throwUnchecked());
	}
}
