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
package jd.commons.util.function;


import java.util.function.Predicate;
import jd.commons.check.Check;
import jd.commons.util.UncheckedException;


/**
 * Represents a predicate (boolean-valued function) of one argument.
 * This interface is similar to {@link Predicate} but can throw checked exceptions.
 * @param <T> the type of the input to the predicate
 * @param <E> the type of the Exception
 */
@FunctionalInterface
public interface XPredicate<T,E extends Exception>
{
	/**
	 * @return a XPredicate that always returns true.
	 */
	@SuppressWarnings("unchecked")
	public static <T,E extends Exception> XPredicate<T,E> TRUE()
	{
		return (XPredicate<T, E>)TrueXPredicate.INSTANCE;
	}


	/**
	 * @return a XPredicate that always returns false.
	 */
	@SuppressWarnings("unchecked")
	public static <T,E extends Exception> XPredicate<T,E> FALSE()
	{
		return (XPredicate<T, E>)FalseXPredicate.INSTANCE;
	}


	/**
	 * Evaluates this predicate on the given argument.
	 * @param t the input argument
	 * @return {@code true} if the input argument matches the predicate,
	 * otherwise {@code false}
	 * @throws E thrown if the operation fails
	 */
	boolean test(T t) throws E;

	/**
	 * Returns a composed predicate that represents a short-circuiting logical
	 * AND of this predicate and another.  When evaluating the composed
	 * predicate, if this predicate is {@code false}, then the {@code other}
	 * predicate is not evaluated.
	 *
	 * <p>Any exceptions thrown during evaluation of either predicate are relayed
	 * to the caller; if evaluation of this predicate throws an exception, the
	 * {@code other} predicate will not be evaluated.
	 *
	 * @param other a predicate that will be logically-ANDed with thispredicate
	 * @return a composed predicate that represents the short-circuiting logical
	 * AND of this predicate and the {@code other} predicate
	 * @throws NullPointerException if other is null
	 */
	default XPredicate<T,E> and(XPredicate<? super T,E> other)
	{
		Check.notNull(other, "other");
		return t -> test(t) && other.test(t);
	}


	/**
	 * Returns a predicate that represents the logical negation of this
	 * predicate.
	 *
	 * @return a predicate that represents the logical negation of this
	 * predicate
	 */
	default XPredicate<T,E> negate()
	{
		return t -> !test(t);
	}

	/**
	 * Returns a composed predicate that represents a short-circuiting logical
	 * OR of this predicate and another.  When evaluating the composed
	 * predicate, if this predicate is {@code true}, then the {@code other}
	 * predicate is not evaluated.
	 *
	 * <p>Any exceptions thrown during evaluation of either predicate are relayed
	 * to the caller; if evaluation of this predicate throws an exception, the
	 * {@code other} predicate will not be evaluated.
	 *
	 * @param other a predicate that will be logically-ORed with this
	 *              predicate
	 * @return a composed predicate that represents the short-circuiting logical
	 * OR of this predicate and the {@code other} predicate
	 * @throws NullPointerException if other is null
	 */
	default XPredicate<T,E> or(XPredicate<? super T,E> other)
	{
		Check.notNull(other, "other");
		return t -> test(t) || other.test(t);
	}


	/**
	 * Turns a XPredicate into a unchecked Predicate. Any exception thrown by the original predicate is converted
	 * to a RuntimeException using {@link UncheckedException#wrap(Exception)}
	 * @param predicate a XPredicate
	 * @return the unchecked predicate
	 */
	static <T> Predicate<T> uncheck(XPredicate<T,?> predicate)
	{
		Check.notNull(predicate, "predicate");
		return t -> {
			try
			{
				return predicate.test(t);
			}
			catch (Exception e)
			{
				throw UncheckedException.wrap(e);
			}
		};
	}
}


class TrueXPredicate<T,E extends Exception> implements XPredicate<T,E>
{
	public static final TrueXPredicate<?,?> INSTANCE = new TrueXPredicate<>();


	@Override public boolean test(T t) throws E
	{
		return true;
	}


	@SuppressWarnings("unchecked")
	@Override public XPredicate<T,E> and(XPredicate<? super T,E> other)
	{
		Check.notNull(other, "other");
		return (XPredicate<T, E>)other;
	}


	@Override public XPredicate<T,E> negate()
	{
		return XPredicate.FALSE();
	}


	@Override public XPredicate<T,E> or(XPredicate<? super T,E> other)
	{
		Check.notNull(other, "other");
		return this;
	}
}


class FalseXPredicate<T,E extends Exception> implements XPredicate<T,E>
{
	public static final FalseXPredicate<?,?> INSTANCE = new FalseXPredicate<>();

	@Override public boolean test(T t) throws E
	{
		return false;
	}


	@Override public XPredicate<T,E> and(XPredicate<? super T,E> other)
	{
		Check.notNull(other, "other");
		return this;
	}


	@Override public XPredicate<T,E> negate()
	{
		return XPredicate.TRUE();
	}


	@SuppressWarnings("unchecked")
	@Override public XPredicate<T,E> or(XPredicate<? super T,E> other)
	{
		Check.notNull(other, "other");
		return (XPredicate<T, E>)other;
	}
}