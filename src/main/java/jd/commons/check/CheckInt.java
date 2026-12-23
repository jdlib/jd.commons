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
 * A Check class for int values.
 */
public final class CheckInt extends CheckHelper
{
	private final int value_;
	private final String what_;


	/**
	 * Creates a new CheckInt class
	 * @param value an int value
	 * @param what describes the value
	 */
	CheckInt(int value, String what)
	{
		value_ = value;
		what_  = what;
	}


	/**
	 * Checks that this value is equal to the given value.
	 * @param other a value to compare
	 * @return this
	 */
	public CheckInt equal(int other)
	{
		return compare(other, CheckOp.EQ);
	}


	/**
	 * @return the value of this CheckInt object.
	 */
	public int get()
	{
		return value_;
	}


	/**
	 * Checks that this value is greater than the given value.
	 * @param other a value to compare
	 * @return this
	 */
	public CheckInt greater(int other)
	{
		return compare(other, CheckOp.GREATER);
	}


	/**
	 * Checks that this value is greater than or equal to the given value.
	 * @param other a value to compare
	 * @return this
	 */
	public CheckInt greaterEq(int other)
	{
		return compare(other, CheckOp.GREATER_EQ);
	}


	/**
	 * Checks that this value is less than the given value.
	 * @param other a value to compare
	 * @return this
	 */
	public CheckInt less(int other)
	{
		return compare(other, CheckOp.LESS);
	}


	/**
	 * Checks that this value is less than or equal to the given value.
	 * @param other a value to compare
	 * @return this
	 */
	public CheckInt lessEq(int other)
	{
		return compare(other, CheckOp.LESS_EQ);
	}


	/**
	 * Checks that this value is negative.
	 * @return this
	 */
	public CheckInt negative()
	{
		return less(0);
	}


	/**
	 * Checks that this value is not equal to the given value.
	 * @param other a value to compare
	 * @return this
	 */
	public CheckInt notEqual(int other)
	{
		return compare(other, CheckOp.NOT_EQ);
	}


	/**
	 * Checks that this value is positive.
	 * @return this
	 */
	public CheckInt positive()
	{
		return greater(0);
	}


	/**
	 * Checks that this value equals true when compared to the other value using the operator.
	 * @param other the other value
	 * @param op the Operator
	 * @return the value under test
	 * @throws IllegalArgumentException if the comparison fails
	 */
	private CheckInt compare(int other, CheckOp op)
	{
		if (!op.compare(value_, other))
			throw failCompareEx(what(), value_, other, op);
		return this;
	}


	/**
	 * @return the {@link #normWhat(String) normed what description}.
	 */
	private String what()
	{
		return normWhat(what_);
	}
}
