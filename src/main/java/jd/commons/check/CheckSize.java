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
package jd.commons.check;


/**
 * CheckSize allows you to check a size or length value, and wether index or range value conform to the size.
 */
public final class CheckSize extends CheckLongBase<CheckSize>
{
	private final boolean isSize_; // or length


	CheckSize(long value, String what, boolean isSize)
	{
		super(value, what);
		isSize_	= isSize;
	}


	/**
	 * Checks that the provided value is contained in the interval [0,size),
	 * i.e. is &gt;= 0 and &lt; length.
	 * @param index an index value
	 * @param what describes the index
	 * @return this
	 */
	public CheckSize indexValid(long index, String what)
	{
		if (index < 0 || index >= value_)
			throw failContains(what, index, "<");
		return this;
	}


	/**
	 * Checks that the provided value is contained in the interval [0,size),
	 * i.e. is &gt;= 0 and &lt; length.
	 * @param index an index value
	 * @return this
	 */
	public CheckSize indexValid(long index)
	{
		return indexValid(index, "index");
	}


	/**
	 * Checks that the provided value is contained in the interval [0,size],
	 * i.e. is &gt;= 0 and &lt;= length.
	 * @param end an end value
	 * @param what describes the value
	 * @return this
	 */
	public CheckSize endValid(long end, String what)
	{
		if (end < 0 || end > value_)
			throw failContains(what, end, "<=");
		return this;
	}


	/**
	 * Checks that the provided value is contained in the interval [0,size],
	 * i.e. is &gt;= 0 and &lt;= length.
	 * @param end an end value
	 * @return this
	 */
	public CheckSize endValid(long end)
	{
		return endValid(end, "end");
	}


	/**
	 * Checks that [start,end) is a valid range of this size,  i.e.
	 * {@code &lt;= start &lt;= end &lt;= size},
	 * @param start start of the range, inclusive
	 * @param end end of the range, exclusive
	 * @return this
	 */
	public CheckSize rangeValid(long start, long end)
	{
		return rangeValid(start, "start", end, "end");
	}


	/**
	 * Checks that [start,end) is a valid range of this size,  i.e.
	 * {@code &lt;= start &lt;= end &lt;= size},
	 * @param start start of the range, inclusive
	 * @param startWhat describes start
	 * @param end end of the range, exclusive
	 * @param endWhat describes end
	 * @return this
	 */
	public CheckSize rangeValid(long start, String startWhat, long end, String endWhat)
	{
		endValid(end, endWhat);
		if (start < 0 || start > end)
			throw new IllegalArgumentException(normWhat(startWhat) + " is " + start + ", expected to be >= 0 and <= " + end);
		return this;
	}


	@Override
	protected String what()
	{
		return normWhat(what_) + (isSize_ ? ".size" : ".length");
	}


	protected IllegalArgumentException failContains(String what, long actual, String maxOp)
	{
		return new IllegalArgumentException(normWhat(what) + " is " + actual + ", expected to be >= 0 and " + maxOp + ' ' + value_);
	}
}
