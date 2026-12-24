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
package jd.commons.util.function;


import java.io.IOException;
import java.io.UncheckedIOException;
import jd.commons.check.Check;


/**
 * UncheckedException is a RuntimeException which wraps
 * a checked exception, i.e. a Exception which is not a RuntimeException.
 * One could use other RuntimeException classes for the same purpose,
 * e.g. {@link IllegalStateException} but UncheckedException uniquely expresses
 * the fact the original exception was a checked exception.
 * <p>
 * In addition it also recognizes and handles {@link UncheckedIOException}.
 * You can't instantiate UncheckedException directly but given an Exception
 * you call {@link #wrap(Exception)} and get a RuntimeException back,
 * which is either the original exception (if already a RuntimeException),
 * a new UncheckedIOException (if the original exception was an IOException)
 * or a new UncheckedException else.
 */
public class UncheckedException extends RuntimeException
{
	private static final long serialVersionUID = 754284922465931902L;


	/**
	 * Turns an Exception into an unchecked exception, i.e. a RuntimeException.
	 * <ul>
	 * <li>if e is a RuntimeException it is returned
	 * <li>else if e is a IOException, then a new {@link UncheckedIOException} is returned
	 * <li>else a new UncheckedException with e as cause is returned.
	 * </ul>
	 * If e is a caught exception and you want to rethrow it as RuntimeException then you might want to
	 * call {@link #wrapCaught(Exception)} instead, which recognizes if e is an InterruptedException
	 * and restores the interrupt flag of the current thread.
	 * @param e an exception, not null
	 * @return a RuntimeException which either is e itself or has e as cause.
	 */
	public static RuntimeException wrap(Exception e)
	{
		Check.notNull(e, "e");
		if (e instanceof RuntimeException)
			return (RuntimeException)e;
		else if (e instanceof IOException)
			return new UncheckedIOException((IOException)e);
		else
			return new UncheckedException(e);
	}


	/**
	 * Calls {@link #restoreInterrupt(Exception)} and then {@link #wrap(Exception)}.
	 * Call this method from catch blocks that rethrow unchecked.
	 * @param e an exception
	 * @return the wrapped exception
	 */
	public static RuntimeException wrapCaught(Exception e)
	{
		restoreInterrupt(e);
		return wrap(e);
	}


	/**
	 * Restores the interrupt status if e is an InterruptedException.
	 * Call this method from a catch block for an exception thrown on the current thread.
	 * @param e an exception
	 */
	public static void restoreInterrupt(Exception e)
	{
		if (e instanceof InterruptedException)
			Thread.currentThread().interrupt();
	}


	/**
	 * Given an exception this method rethrows it as either a RuntimeException or
	 * an exception of the provided exception type. If e is {@link InterruptedException}
	 * the interrupt status is restored.
	 *<ul>
	 * <li>throws e if it is an instance of exceptionType
	 * <li>throws e.getCause() if e is an {@link UncheckedIOException} and exceptionType is {@code IOException.class}
	 * <li>throws e.getCause() if e is an {@link UncheckedException} whose cause is an instance of exceptionType
	 * <li>throws e if it is a RuntimeException
	 * <li>else throws a new UncheckedException wrapping e (see {@link #wrap(Exception)})
	 * </ul>
	 * @param e an exception
	 * @param exceptionType the exception type
	 * @param <E> an exception type
	 * @param <T> a pseudo return type
	 * @return this function always throws an exception and never returns a value
	 */
	@SuppressWarnings("unchecked")
	public static <T,E extends Exception> T rethrow(Exception e, Class<E> exceptionType) throws E
	{
		Check.notNull(e, "e");
		Check.notNull(exceptionType, "exceptionType");
		restoreInterrupt(e);
		if (exceptionType.isInstance(e))
			throw (E)e;
		else if ((e instanceof UncheckedException || e instanceof UncheckedIOException)
			&& exceptionType.isInstance(e.getCause()))
			throw (E)e.getCause();
		else
			throw wrap(e);
	}


	/**
	 * Tests if the given RuntimeException is a UncheckedIOException or UncheckedException,
	 * and returns the cause. Else null is returned.
	 * @param e an exception
	 * @return the checked Exception or null
	 */
	public static Exception checkedCause(RuntimeException e)
	{
		return (e instanceof UncheckedException || e instanceof UncheckedIOException) ?
			(Exception)e.getCause() :
			null;
	}


	private UncheckedException(Exception e)
	{
		super(e);
	}


	@Override
	public Exception getCause()
	{
		return (Exception)super.getCause();
	}
}
