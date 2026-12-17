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
package jd.commons.util;


/**
 * SetString is a service interface that provides default methods that allow to convert
 * various types to a String and forward the value to a single abstract method {@link #to(String)}.
 * @param <T> the result type of {@link #to(String)} and all "to" methods in the interface
 */
public interface SetString<T>
{
	/**
	 * Processes the given string and returns the result
	 * @param s a string
	 * @return the result.
	 */
	public T to(String s);


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(boolean value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(byte value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(char value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(double value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(float value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(int value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(long value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T to(short value)
	{
		return to(String.valueOf(value));
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T toClass(Class<?> value)
	{
		return to(value != null ? value.getName() : null);
	}


	/**
	 * Converts the value to a String and forwards to {@link #to(String)} and returns its result.
	 * @param value a value
	 * @return the result
	 */
	public default T toObject(Object value)
	{
		return to(value != null ? value.toString() : null);
	}
}
