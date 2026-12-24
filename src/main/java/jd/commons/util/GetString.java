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
package jd.commons.util;


import java.io.File;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.regex.Pattern;
import jd.commons.check.Check;
import jd.commons.util.function.XFunction;


/**
 * GetString provides a {@link #value() String value}.
 * Additionally it can
 * <ul>
 * <li>guarantee that the string is {@link #notNull() not null} or {@link #notEmpty() not empty}
 * <li>convert the string to a {@link #asInt() variety}  {@link #asEnumOr(Class, Enum) of} {@link #asURL() types}
 * </ul>
 */
public interface GetString
{
	/**
	 * @return a new GetString object for the value.
	 * @param value a string
	 */
	public static GetString of(String value)
	{
		return of(value, null);
	}


	/**
	 * @return a new GetString object for the value.
	 * @param value a string
	 * @param what describes the values
	 */
	public static GetString of(String value, String what)
	{
		return new Simple(value, what);
	}


	/**
	 * @return a string describing the value, can be null.
	 */
	public String what();


	/**
	 * @return the value, can be null.
	 */
	public String value();


	/**
	 * @return the value, or {@code other} if the value is null.
	 * @param other another value
	 */
	public default String valueOr(String other)
	{
		String s = value();
		return s != null ? s : other;
	}


	/**
	 * @return if the value is null.
	 */
	public default boolean isNull()
	{
		return value() == null;
	}


	/**
	 * Ensures that the value is not null.
	 * @return this
	 * @throws IllegalArgumentException if the value is null
	 */
	public default GetString notNull()
	{
		if (isNull())
			throw Helper.nullError(this);
		return this;
	}


	/**
	 * @return if the value is null or empty.
	 */
	public default boolean isEmpty()
	{
		return Utils.isEmpty(value());
	}


	/**
	 * Ensures that the value is not empty.
	 * @return this
	 * @throws IllegalArgumentException if the value is null or empty
	 */
	public default GetString notEmpty()
	{
		if (isEmpty())
			throw Helper.emptyError(this);
		return this;
	}


	/**
	 * Replaces a null value with another value.
	 * @param other the other value
	 * @return this
	 */
	public GetString replaceNull(String other);


	/**
	 * @return the value converted to the function's result.
	 * @param fn a function
	 * @param<T> the result type
	 */
	public default <T> T asResult(XFunction<String,T,?> fn)
	{
		Check.notNull(fn, "fn");
		try
		{
			return fn.apply(value());
		}
		catch (Exception e)
		{
			throw Helper.illegalArg(this, "can't be converted", e);
		}
	}


	/**
	 * @return the value as boolean, using "true" for the true value and "false" for the false value.
	 * 		Parsing is lenient: Whitespace is trimmed and comparison ignores case.
	 * @throws IllegalArgumentException if the value can't be converted to a boolean
	 */
	public default boolean asBoolean()
	{
		return asBoolean("true", "false");
	}


	/**
	 * @return the value as boolean or a default value if the value is null or empty.
	 * 		Parsing is lenient: Whitespace is trimmed and comparison ignores case.
	 * @param defaultValue the result to use if the value is null or empty
	 * @see #asBoolean()
	 */
	public default boolean asBooleanOr(boolean defaultValue)
	{
		return isEmpty() ? defaultValue : asBoolean();
	}


	/**
	 * Parses and returns the value as a boolean. The string value is trimmed and compared while ignoring case
	 * with the given true and false values.
	 * @param trueValue the string value that corresponds to true
	 * @param falseValue the string value that corresponds to false
	 * @return the parsed boolean value
	 * @throws IllegalArgumentException if the value is null or does not match the true or false constant.
	 */
	public default boolean asBoolean(String trueValue, String falseValue)
	{
		String value = notNull().value().trim();
		if (value.equalsIgnoreCase(trueValue))
			return true;
		else if (value.equalsIgnoreCase(falseValue))
			return false;
		else
			throw Helper.convertError(this, "boolean (" + trueValue + '/' + falseValue + ')', null);
	}


	/**
	 * Return the value as byte.
	 * {@link Byte#parseByte(String)} is used to parse the value,
	 * which rejects "0x10", but accepts "+7" and non-ASCII digits
	 * @throws IllegalArgumentException if the value can't be converted to a byte
	 * @return the byte value
	 */
	public default byte asByte()
	{
		try
		{
			return Byte.parseByte(notNull().value().trim());
		}
		catch(NumberFormatException e)
		{
			throw Helper.convertError(this, "byte", e);
		}
	}


	/**
	 * @return the value as char.
	 * @throws IllegalArgumentException if the value can't be converted to a char
	 */
	public default char asChar()
	{
		String s = notNull().value();
		if (s.length() != 1)
			throw Helper.convertError(this, "char", null);
		return s.charAt(0);
	}


	/**
	 * Interprets the value as class name and returns the class.
	 * @param superClass a super class of the class.
	 * @param <T> the superclass type
	 * @return the Class or null if the value is null or empty
	 * @throws IllegalArgumentException if the class cannot be found. Any linkage errors
	 * 		are not caught and will propagate.
	 */
	public default <T> Class<? extends T> asClass(Class<T> superClass)
	{
		Check.notNull(superClass, "superClass");
		Class<?> c = asClass();
		if (c == null)
			return null;

		if (!superClass.isAssignableFrom(c))
			throw Helper.convertError(this, "Class derived from " + superClass.getName(), null);
		return c.asSubclass(superClass);
	}


	/**
	 * Interprets the value as class name and returns the Class for that name.
	 * @return the Class or null if the value is null or empty
	 * @throws IllegalArgumentException if the class cannot be found. Any linkage errors
	 * 		are not caught and will propagate.
	 */
	public default Class<?> asClass()
	{
		return isEmpty() ?
			null :
			ClassLoad.forName(value()).getOrThrow(e -> Helper.illegalArg(this, "can't be loaded as Class", e));
	}


	/**
	 * Return the value as double. {@link Double#parseDouble(String)} is used to parse the value,
	 * which trims the value, and also accepts values like "5d", "5f", "0x1p3" (= 8.0), "NaN", "-Infinity"
	 * @return the parsed value.
	 * @throws IllegalArgumentException if the value can't be converted to a double
	 */
	public default double asDouble()
	{
		try
		{
			return Double.parseDouble(notNull().value()); // also trims the value
		}
		catch(NumberFormatException e)
		{
			throw Helper.convertError(this, "double", e);
		}
	}


	/**
	 * @return the value as double or the default value if the value is null or empty
	 * @param defaultValue the default value
	 * @throws IllegalArgumentException if the value can't be converted to a double
	 * @see #asDouble()
	 */
	public default double asDoubleOr(double defaultValue)
	{
		return isEmpty() ? defaultValue : asDouble();
	}


	/**
	 * Return the value as float. {@link Float#parseFloat(String)} is used to parse the value,
	 * which trims the value, and also accepts values like "5d", "5f", "0x1p3" (= 8.0), "NaN", "-Infinity"
	 * @return the parsed value.
	 * @throws IllegalArgumentException if the value can't be converted to a float
	 */
	public default float asFloat()
	{
		try
		{
			return Float.parseFloat(notNull().value()); // also trims the value
		}
		catch(NumberFormatException e)
		{
			throw Helper.convertError(this, "float", e);
		}
	}


	/**
	 * @return the value as float or the default value if the value is null or empty
	 * @param defaultValue the default value
	 * @throws IllegalArgumentException if the value can't be converted to a float
	 * @see #asFloat()
	 */
	public default float asFloatOr(float defaultValue)
	{
		return isEmpty() ? defaultValue : asFloat();
	}


	/**
	 * @return the value as Enum or null if the value is null or empty.
	 * @param enumClass the class of the expected Enum
	 * @param<E> the enum type
	 * @throws IllegalArgumentException if the value can't be converted to the Enum
	 */
	public default <E extends Enum<E>> E asEnum(Class<E> enumClass)
	{
		return asEnumOr(enumClass, null);
	}


	/**
	 * @return the value as Enum or the defaultValue if the value is null or empty.
	 * @param enumClass the class of the expected Enum
	 * @param<E> the enum type
	 * @throws IllegalArgumentException if the value can't be converted to the Enum
	 */
	public default <E extends Enum<E>> E asEnumOr(Class<E> enumClass, E defaultValue)
	{
		Check.notNull(enumClass, "enumClass");
		if (!isEmpty())
		{
			try
			{
				return Enum.valueOf(enumClass, value().trim());
			}
			catch(IllegalArgumentException e)
			{
				throw Helper.convertError(this, enumClass.getName(), e);
			}
		}
		return defaultValue;
	}


	/**
	 * @return the value as File or null if the value is null.
	 */
	public default File asFile()
	{
		String s = value();
		return s != null ? new File(s) : null;
	}


	/**
	 * Return the value as int.
	 * {@link Integer#parseInt(String)} is used to parse the value,
	 * which rejects "1e3" and "0x10", but accepts "+7" and non-ASCII digits
	 * @return the parsed value
	 * @throws IllegalArgumentException if the value can't be converted to an int
	 */
	public default int asInt()
	{
		try
		{
			return Integer.parseInt(notNull().value().trim());
		}
		catch(NumberFormatException e)
		{
			throw Helper.convertError(this, "int", e);
		}
	}


	/**
	 * @return the value as int or a default value if the value is null or empty.
	 * @param defaultValue the result to use if the value is null or empty
	 * @see #asInt()
	 */
	public default int asIntOr(int defaultValue)
	{
		return isEmpty() ? defaultValue : asInt();
	}


	/**
	 * Splits the value by the given pattern and returns an array of the parts.
	 * If the value is null, an empty array is returned.
	 * @param splitPattern a pattern
	 * @return the split elements
	 */
	public default String[] asSplit(String splitPattern)
	{
		String s = value();
		return s != null ? asSplit(Pattern.compile(splitPattern)) : new String[0];
	}


	/**
	 * Splits the value by the given pattern and returns an array of the parts.
	 * If the value is null, an empty array is returned.
	 * @param splitPattern a pattern
	 * @return the split elements
	 */
	public default String[] asSplit(Pattern splitPattern)
	{
		String s = value();
		return s != null ? splitPattern.split(s) : new String[0];
	}


	/**
	 * Return the value as long.
	 * {@link Long#parseLong(String)} is used to parse the value,
	 * which rejects "1e3" and "0x10", but accepts "+7" and non-ASCII digits
	 * @return the parsed value
	 * @throws IllegalArgumentException if the value can't be converted to a long
	 */
	public default long asLong()
	{
		try
		{
			return Long.parseLong(notNull().value().trim());
		}
		catch(NumberFormatException e)
		{
			throw Helper.convertError(this, "long", e);
		}
	}


	/**
	 * @return the value as long or a default value if the value is null or empty.
	 * @param defaultValue the result to use if the value is null or empty
	 * @see #asLong()
	 */
	public default long asLongOr(long defaultValue)
	{
		return isEmpty() ? defaultValue : asLong();
	}


	/**
	 * @return the value as URI or null if the value is null.
	 */
	public default URI asURI()
	{
		String s = value();
		if (s != null)
		{
			try
			{
				return new URI(s);
			}
			catch (URISyntaxException e)
			{
				throw Helper.convertError(this, URI.class.getName(), e);
			}
		}
		return null;
	}


	/**
	 * @return the value as URL or null if the value is null.
	 */
	public default URL asURL()
	{
		String s = value();
		try
		{
			return s != null ? new URL(s) : null;
		}
		catch (MalformedURLException e)
		{
			throw Helper.convertError(this, URL.class.getName(), e);
		}
	}


	/**
	 * A simple implementation of GetString.
	 * Intentionally public if you want to enhance GetString and derive from Simple.
	 */
	public static class Simple implements GetString
	{
		private final String value_;
		private final String what_;


		public Simple(String value, String what)
		{
			value_ = value;
			what_  = what;
		}


		@Override
		public String what()
		{
			return what_;
		}


		@Override
		public String value()
		{
			return value_;
		}


		@Override
		public GetString replaceNull(String other)
		{
			return value_ == null ? new Simple(other, what_) : this;
		}


		@Override
		public String toString()
		{
			return Helper.toDisplay(value_);
		}
	}


	/**
	 * Helper class to construct error messages.
	 * Intentionally public if you want to enhance GetString and need to construct errors.
	 */
	public interface Helper
	{
		/**
		 * @return a new IllegalArgumentException for a conversion error
		 * @param gs a GetString object
		 * @param expectedType the expected type
		 * @param cause the cause
		 */
		public static IllegalArgumentException convertError(GetString gs, String expectedType, Throwable cause)
		{
			return illegalArg(gs, "can't be converted to " + expectedType, cause);
		}


		public static IllegalArgumentException illegalArg(GetString gs, String msg, Throwable cause)
		{
			StringBuilder sb = new StringBuilder();
			String what = gs.what();
			if (what != null)
				sb.append(what).append(' ');
			toDisplay(gs.value(), sb);
			sb.append(' ').append(msg);
			return new IllegalArgumentException(sb.toString(), cause);
		}
		// (what ' ')? (value as display) ' ' msg


		public static IllegalArgumentException nullError(GetString gs)
		{
			return new IllegalArgumentException(what(gs) + " is null");
		}


		public static IllegalArgumentException emptyError(GetString gs)
		{
			return gs.isNull() ? nullError(gs) : new IllegalArgumentException(what(gs) + " is empty");
		}


		private static String what(GetString gs)
		{
			String what = gs.what();
			return what != null ? what : "value";
		}


		public static String toDisplay(String value)
		{
			return toDisplay(value, new StringBuilder()).toString();
		}


		public static StringBuilder toDisplay(String value, StringBuilder sb)
		{
			if (value == null)
				sb.append("null");
			else
			{
				sb.append('"');
				int len = Math.min(value.length(), 50);
				if (len < value.length() && Character.isHighSurrogate(value.charAt(len - 1)))
					len--;
				for (int i=0; i<len; i++)
				{
					char c = value.charAt(i);
					switch(c)
					{
						case '\b':	sb.append("\\b"); break;
						case '\f':	sb.append("\\f"); break;
						case '\n':	sb.append("\\n"); break;
						case '\r':	sb.append("\\r"); break;
						case '\t':	sb.append("\\t"); break;
						case '\\':	sb.append("\\\\"); break;
						case '"':	sb.append("\\\""); break;
						default:
							if (c < 0x20 || c == 0x7f)
								sb.append("\\u").append(Integer.toHexString(0x10000 | c).substring(1));
							else
								sb.append(c);
							break;
					}
				}
				sb.append('"');
				if (len < value.length())
					sb.append("+<").append(value.length() - len).append(" more>");
			}
			return sb;
		}
	}
}
