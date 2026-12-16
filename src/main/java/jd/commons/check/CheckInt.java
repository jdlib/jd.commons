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
// derives from CheckIntBase which only has package access
public class CheckInt extends CheckIntBase<CheckInt>
{
	/**
	 * Creates a new CheckInt class
	 * @param value a int value
	 * @param what describes the value
	 */
	protected CheckInt(int value, String what)
	{
		super(value, what);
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
	 * Checks that this value is positive.
	 * @return this
	 */
	public CheckInt positive()
	{
		return greater(0);
	}
}
