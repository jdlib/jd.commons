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
 * Copyright 2026 the original author or authors.
 */
package jd.commons.util;


import java.util.AbstractMap.SimpleImmutableEntry;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;
import jd.commons.check.Check;



/**
 * An immutable, null-friendly container holding two related elements.
 * @param <A> the type of the first element
 * @param <B> the type of the second element
 */
public final class Pair<A,B>
{
	private final A first_;
	private final B second_;



	/**
	 * Creates a new {@code Pair} containing the specified elements.
	 * @param first the first element, may be {@code null}
	 * @param second the second element, may be {@code null}
	 * @param <A> the type of the first element
	 * @param <B> the type of the second element
	 * @return a new {@code Pair} instance
	 */
	public static <A,B> Pair<A, B> of(A first, B second)
	{
		return new Pair<>(first, second);
	}


	/**
	 * Creates a new {@code Pair} from an existing {@code Map.Entry}.
	 * @param <A> the type of the first element (key)
	 * @param <B> the type of the second element (value)
	 * @param entry the map entry to convert, not null
	 * @return a new {@code Pair} containing the entry's key and value
	 */
	public static <A,B> Pair<A, B> ofEntry(Map.Entry<? extends A, ? extends B> entry)
	{
		Check.notNull(entry, "entry");
		return new Pair<>(entry.getKey(), entry.getValue());
	}


	/**
	 * Returns a sequential {@link Stream} containing both elements of the given homogenous pair in order
	 * ({@code first}, then {@code second}).
	 * <p>
	 * Note: If the pair contains {@code null} elements, terminal operations such as
	 * {@link Stream#findFirst()} will throw a {@link NullPointerException} unless filtered with
	 * {@code Objects::nonNull} first.
	 * @param <T> the common type of both elements
	 * @param pair the pair to stream, must not be {@code null}
	 * @return a {@code Stream} of {@code (first, second)}
	 * @throws NullPointerException if {@code pair} is {@code null}
	 */
	public static <T> Stream<T> stream(Pair<? extends T, ? extends T> pair)
	{
		Check.notNull(pair, "pair");
		return Stream.of(pair.first(), pair.second());
	}


	/**
	 * Creates a new {@code Pair} with the specified elements.
	 * @param first the first element, may be {@code null}
	 * @param second the second element, may be {@code null}
	 */
	public Pair(A first, B second)
	{
		first_  = first;
		second_ = second;
	}


	/**
	 * @return the first element
	 */
	public A first()
	{
		return first_;
	}


	/**
	 * @return the second element
	 */
	public B second()
	{
		return second_;
	}


	/**
	 * Returns a new {@code Pair} with the first element transformed by the given function, keeping the second
	 * element unchanged.
	 * @param <R> the type of the new first element
	 * @param mapper the function to apply to the first element, not null
	 * @return a new {@code Pair} with the mapped first element
	 * @throws NullPointerException if {@code mapper} is {@code null}
	 */
	public <R> Pair<R, B> mapFirst(Function<? super A, ? extends R> mapper)
	{
		Check.notNull(mapper, "mapper");
		return new Pair<>(mapper.apply(first_), second_);
	}


	/**
	 * Returns a new {@code Pair} with the second element transformed by the given function, keeping the first
	 * element unchanged.
	 * @param <R> the type of the new second element
	 * @param mapper the function to apply to the second element, not null
	 * @return a new {@code Pair} with the mapped second element
	 */
	public <R> Pair<A, R> mapSecond(Function<? super B, ? extends R> mapper)
	{
		Check.notNull(mapper, "mapper");
		return new Pair<>(first_, mapper.apply(second_));
	}


	/**
	 * Combines both elements of this pair into a single result using the given function.
	 * @param <R> the type of the combined result
	 * @param combiner the function to combine both elements, not null
	 * @return the result of applying {@code combiner} to the first and second elements
	 */
	public <R> R reduce(BiFunction<? super A, ? super B, ? extends R> combiner)
	{
		Check.notNull(combiner, "combiner");
		return combiner.apply(first_, second_);
	}


	/**
	 * Performs the given action on both elements of this pair.
	 * @param consumer the action to perform on the first and second elements, must not be {@code null}
	 * @throws NullPointerException if {@code consumer} is {@code null}
	 */
	public void accept(BiConsumer<? super A, ? super B> consumer)
	{
		Check.notNull(consumer, "consumer");
		consumer.accept(first_, second_);
	}


	/**
	 * @return a new {@code Pair} containing {@code (second, first)}
	 */
	public Pair<B, A> swap()
	{
		return new Pair<>(second_, first_);
	}


	/**
	 * Converts this pair into an immutable {@link Entry}.
	 * Unlike {@link Map#entry(Object, Object)}, the returned entry permits {@code null} keys and values.
	 * @return an immutable {@link Entry} with the first element as key and second as value
	 */
	public Map.Entry<A, B> toEntry()
	{
		return new SimpleImmutableEntry<>(first_, second_);
	}


	/**
	 * @return a hash code value for this pair, computed from both elements.
	 */
	@Override
	public int hashCode()
	{
		return Objects.hash(first_, second_);
	}


	/**
	 * {@inheritDoc}
	 */
	@Override
	public boolean equals(Object other)
	{
		if (other instanceof Pair)
		{
			Pair<?,?> po = (Pair<?,?>)other;
			return Objects.equals(first_, po.first_) && Objects.equals(second_, po.second_);
		}
		return false;
	}


	/**
	 * {@inheritDoc}
	 */
	@Override
	public String toString()
	{
		return '<' + String.valueOf(first_) + ':' + String.valueOf(second_) + '>';
	}
}
