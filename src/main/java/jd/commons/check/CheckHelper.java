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
package jd.commons.check;


/**
 * Provides utility methods to Check classes.
 */
class CheckHelper
{
	/**
	 * @param what a description
	 * @return the description if not null, else the string "arg"
	 */
	protected static String normWhat(String what)
	{
		return normWhat(what, "arg");
	}


	/**
	 * @param what a description
	 * @param defaultWhat a default description
	 * @return what if not null, else defaultWhat
	 */
	protected static String normWhat(String what, String defaultWhat)
	{
		return what != null ? what : defaultWhat;
	}


	/**
	 * @param arg some argument value
	 * @return a String version of the argument.
	 */
	protected static String argString(Object arg)
	{
		if (arg == null)
			return "null";
		String a  = arg.toString();
		if (arg instanceof String)
			return '"' + a.replace("\"", "\\\"") + '"';
		else if (arg instanceof Long)
			return a + 'L';
		else if (arg instanceof Float)
			return a + 'f';
		else if (arg instanceof Character)
			return '\'' + a.replace("'", "\\\'") + '\'';
		else if (arg instanceof Short)
			return "(short)" + a;
		else if (arg instanceof Byte)
			return "(byte)" + a;
		else
			return a;
	}


	protected static String identityString(Object arg)
	{
		return arg == null ? "null" : argString(arg) + '@' + Integer.toHexString(System.identityHashCode(arg));
	}


	/**
	 * @return an IllegalArgumentException which describes a failed comparison between number values
	 * @param what describes the actual argument
	 * @param actual the actual value
	 * @param expected the expected value
	 * @param op the comparison operator
	 */
	protected static IllegalArgumentException failCompareEx(String what, Number actual, Number expected, CheckOp op)
	{
		return new IllegalArgumentException(normWhat(what) + " is " + actual + ", expected to be " + op.symbol() + ' ' + expected);
	}


	protected static IllegalArgumentException failPairEx(String what1, String arg1, String what2, String arg2, String expectation)
	{
		return new IllegalArgumentException(normWhat(what1, "arg1") + " is " + arg1 + ", " +
			normWhat(what2, "arg2") + " is " + arg2 + ", expected to " + expectation);
	}


	protected static IllegalArgumentException failBothEx(String what1, String what2, String arg, String expectation)
	{
		return new IllegalArgumentException(normWhat(what1, "arg1") + " and " +
			normWhat(what2, "arg2") + " are both " + arg + ", expected to " + expectation);
	}
}
