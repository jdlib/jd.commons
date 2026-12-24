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


import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntConsumer;
import jd.commons.check.Check;


/**
 * Slice represents a slice expression as defined in
 * <a href="https://www.rfc-editor.org/rfc/rfc9535#name-array-slice-selector">JSON Path</a>.
 * It represents the elements at indices starting at start, incrementing by step,
 * and ending with end (which is itself excluded).
 */
public class Slice
{
	/**
	 * The start value, can be null.
	 */
	public final Integer start;

	/**
	 * The end value, can be null.
	 */
	public final Integer end;

	/**
	 * The step value, can be null.
	 */
	public final Integer step;


	/**
	 * @return a Builder to build a Slice.
	 */
	public static Builder builder()
	{
		return new Builder();
	}


	/**
	 * A Slice builder class.
	 */
	public static class Builder
	{
		private Integer start;
		private Integer end;
		private Integer step;


		/**
		 * Sets the start value.
		 * @param value the value
		 * @return this
		 */
		public Builder start(int value)
		{
			this.start = value;
			return this;
		}


		/**
		 * Sets the end value.
		 * @param value the value
		 * @return this
		 */
		public Builder end(int value)
		{
			this.end = value;
			return this;
		}


		/**
		 * Sets the step value.
		 * @param value the value
		 * @return this
		 */
		public Builder step(int value)
		{
			this.step = value;
			return this;
		}


		/**
		 * @return the new Slice
		 */
		public Slice build()
		{
			return new Slice(start, end, step);
		}
	}


	/**
	 * Creates a new Slice.
	 * @param start the start value, can be null
	 * @param end the end value, can be null
	 * @param step the step value, can be null
	 */
	public Slice(Integer start, Integer end, Integer step)
	{
		this.start = start;
		this.end = end;
		this.step = step;
	}


	/**
	 * Applies the slice to the given list and returns the result list.
	 * @param <T> the type of the list elements
	 * @param list a list, not null
	 * @return the result list.
	 */
	public <T> List<T> applyTo(List<T> list)
	{
		Check.notNull(list, "list");
		Indexes indexes = indexes(list.size());
		List<T> result = new ArrayList<>(indexes.size);
		indexes.forEach((src,dest) -> result.add(list.get(src)));
		return result;
	}


	/**
	 * Applies the slice to the given array and returns the result array.
	 * @param <T> the type of the array elements
	 * @param array an array, not null
	 * @return the result list.
	 */
	public <T> T[] applyTo(T[] array)
	{
		Check.notNull(array, "array");
		Indexes indexes = indexes(array.length);
		T[] result = Utils.newArray(array, indexes.size);
		indexes.forEach((src,dest) -> result[dest] = array[src]);
		return result;
	}


	private int calcStart(int len, int step)
	{
		int start;
		if (this.start != null)
			start = this.start.intValue();
		else
			start = step >= 0 ? 0 : len - 1;
		// normalize
		return start >= 0 ? start : len + start;
	}


	private int calcEnd(int len, int step)
	{
		int end;
		if (this.end != null)
			end = this.end.intValue();
		else
			end = step >= 0 ? len : -len - 1;
		// normalize
		return end >= 0 ? end : len + end;
	}


	/**
	 * Calculates the indexes if the slice is applied to a list with the given size
	 * @param size a size
	 * @return the Indexes. If size &lt;= 0 or step is 0, then the Indexes are empty.
	 */
	public Indexes indexes(int size)
	{
		if (size <= 0)
			return Indexes.EMPTY;

		int step = this.step != null ? this.step.intValue() : 1;
		if (step == 0)
			return Indexes.EMPTY; // RFC 9535: a step 0 selects nothing

		int start = calcStart(size, step);
		int end = calcEnd(size, step);
		return indexes(size, start, end, step);
	}


	private static Indexes indexes(int srcLen, int start, int end, int step)
	{
		int lower, upper, destLen;
		if (step >= 0)
		{
			// forward
			lower 	= Math.min(Math.max(start, 0), srcLen);
			upper 	= Math.min(Math.max(end, 0), srcLen);
			destLen = lower < upper ? ceil(upper - lower, step) : 0;
		}
		else
		{
			// backward
			upper	= Math.min(Math.max(start, -1), srcLen - 1);
			lower 	= Math.min(Math.max(end, -1), srcLen - 1);
			destLen = lower < upper ? ceil(upper - lower, -(long)step) : 0;
		}

		return destLen > 0 ? new Indexes(lower, upper, step, destLen) : Indexes.EMPTY;
	}


	private static int ceil(long nominator, long denominator)
	{
		return (int)((nominator + denominator - 1) / denominator); // both > 0, denominator <= 2^31
	}


	/**
	 * A consumer that will receive the indexes of a slice operation
	 * for a certain list or array.
	 */
	@FunctionalInterface
	public interface SliceConsumer
	{
		/**
		 * Feeds the next index pair into the consumer.
		 * @param src the index into the source list or array
		 * @param dest the index into the destination. The first dest index
		 * 		is 0, and in each invocation the dest index is the previous + 1.
		 */
		void accept(int src, int dest);
	}


	/**
	 * Indexes represents the result of applying a Slice on a list of a certain size.
	 * It specifies the lower and upper index, the effective step and the number
	 * of indexes (size) and can generate an int array containing all indexes
	 * or enumerate the indexes.
	 */
	public static class Indexes
	{
		public static final Indexes EMPTY = new Indexes(0, 0, 1, 0);
		public final int lower;
		public final int upper;
		public final int step;
		public final int size;


		private Indexes(int lower, int upper, int step, int size)
		{
			this.lower = lower;
			this.upper = upper;
			this.step  = step;
			this.size  = size;
		}


		/**
		 * @return an array containing all indexes represented by this Indexes object.
		 */
		public int[] get()
		{
			int result[] = new int[size];
			forEach((src,dest) -> result[dest] = src);
			return result;
		}


		/**
		 * Feeds the source indexes into the consumer.
		 * @param consumer a consumer, not null
		 */
		public void forEach(IntConsumer consumer)
		{
			Check.notNull(consumer, "consumer");
			SliceConsumer sc = (src, dest) -> consumer.accept(src);
			forEach(sc);
		}


		/**
		 * Feeds pairs of source index and dest index into the consumer.
		 * @param consumer a consumer, not null
		 */
		public void forEach(SliceConsumer consumer)
		{
			Check.notNull(consumer, "consumer");
			int first = step > 0 ? lower : upper;
			int src = first;
			for (int dest = 0; dest < size; dest++)
			{
				consumer.accept(src, dest);
				src += step;
			}
		}
	}


	@Override
	public int hashCode()
	{
		return Objects.hash(start, end, step);
	}


	@Override
	public boolean equals(Object other)
	{
		if (other instanceof Slice)
		{
			Slice o = (Slice)other;
			return Objects.equals(start, o.start)
				&& Objects.equals(end, o.end)
				&& Objects.equals(step, o.step);
		}
		return false;
	}


	/**
	 * Returns a String representation of this Slice.
	 */
	@Override
	public String toString()
	{
		StringBuilder sb = new StringBuilder();
		if (start != null)
			sb.append(start);
		sb.append(':');
		if (end != null)
			sb.append(end);
		if (step != null)
			sb.append(':').append(step);
		return sb.toString();
	}
}
