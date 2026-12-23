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
import jd.commons.check.Check;
import jd.commons.io.lib.AppendableWriter;
import jd.commons.util.function.XSupplier;


/**
 * CharTo allows you to specify a target for character output.
 * <ul>
 * <li>Directly specify a {@link #to(Writer) Writer}
 * <li>Directly specify a {@link #to(CharTarget) CharTarget}
 * <li>Specify IO related objects which
 *     can be turned into a Writer or CharTarget. The default implementations
 *     of these methods forward them to {@link #to(Writer)} or {@link #to(CharTarget)}
 * </ul>
 * The return value computed from the Writer or CharTarget depends on the implementation.
 * @param<T> the result type
 * @param<E> the exception thrown by the CharTo methods
 */
public interface CharTo<T,E extends Exception>
{
	/**
	 * Accepts a CharTarget.
	 * @param target the target, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public T to(CharTarget target) throws E;


	/**
	 * Accepts a Writer.
	 * The Writer will not be closed by subsequent IO operations.
	 * @param writer the Writer, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public T to(Writer writer) throws E;


	/**
	 * Accepts an Appendable. Uses {@link AppendableWriter#wrap(Appendable)}
	 * to turn the Appendable into a Writer and forwards to {@link #to(Writer)}.
	 * @param appendable an Appendable, not null
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default T to(Appendable appendable) throws E
	{
		return to(AppendableWriter.wrap(appendable));
	}


	/**
	 * Creates a CharTarget which throws the exception when a Writer is requested.
	 * @param e either an exception (which is turned into a RuntimeException or IOException),
	 * 		or any other objects which is used as message for an IOException.
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default T toError(Object e) throws E
	{
		return toSupplier(IOHelper.getThrowsIOorRTException(e));
	}


	/**
	 * Forwards {@link Writer#nullWriter()} to {@link #to(Writer)}.
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default T toNull() throws E
	{
		return to(Writer.nullWriter());
	}


	/**
	 * Accepts a supplier whose writer will be used in write operations.
	 * @param supplier a supplier, not null, allowed to throw any exception
	 * @return the computed result
	 * @throws E if an error occurs
	 */
	public default T toSupplier(XSupplier<? extends Writer,?> supplier) throws E
	{
		Check.notNull(supplier, "supplier");
		return to(new GenericCharTarget<>(supplier));
	}
}
