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


import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import jd.commons.check.Check;


/**
 * Arguments allows easy processing of command line arguments.
 */
public class Arguments
{
	private final List<String> args_ = new ArrayList<>();
	private int index_;


	/**
	 * Creates an Arguments object.
	 * @param args the string arguments passed to the main method. Null items are ignored.
	 */
	public Arguments(String... args)
	{
		this(args != null ? Arrays.asList(args) : List.of());
	}


	/**
	 * Creates an Arguments object.
	 * @param args a list of arguments. Null items are ignored.
	 */
	public Arguments(List<String> args)
	{
		if (args != null)
		{
			for (String arg : args)
			{
				if (arg != null)
					args_.add(arg);
			}
		}
	}


	/**
	 * Loops over all arguments and replaces any argument starting with "@" with the content of the associated
	 * file.
	 * @return this
	 * @throws IOException if an I/O error occurs
	 */
	public Arguments resolveIncludes() throws IOException
	{
		return resolveIncludes("@");
	}


	/**
	 * Loops over all arguments and replaces any argument starting with the given prefix with the content of
	 * the associated file.
	 * @param prefix a prefix
	 * @return this
	 * @throws IOException if an I/O error occurs
	 */
	public Arguments resolveIncludes(String prefix) throws IOException
	{
		Check.notNull(prefix, "prefix");
		List<String> resolved = new ArrayList<>();
		expandIncludes(prefix, args_, resolved, new HashSet<>());
		args_.clear();
		args_.addAll(resolved);
		return this;
	}


	private void expandIncludes(String prefix, List<String> argsIn, List<String> argsOut, Set<Path> stack) throws IOException
	{
		for (String arg : argsIn)
		{
			if (!arg.startsWith(prefix))
			{
				argsOut.add(arg);
				continue;
			}
			File file = new File(arg.substring(prefix.length())).getAbsoluteFile();
			Path key = file.toPath().normalize();
			if (!stack.add(key))
				throw new IllegalArgumentException("circular inclusion of file " + file);
			expandIncludes(prefix, readIncludeArgs(file), argsOut, stack);
			stack.remove(key);
		}
	}


	private List<String> readIncludeArgs(File file) throws IOException
	{
		List<String> result = new ArrayList<>();
		List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
		for (String line : lines)
		{
			if (!Utils.isBlank(line))
			{
				line = line.trim();
				if (!line.startsWith("#"))
				{
					String[] args = line.trim().split("\\s+");
					Collections.addAll(result, args);
				}
			}
		}
		return result;
	}


	/**
	 * @return if there are more arguments left.
	 */
	public boolean hasMore()
	{
		return index_ < args_.size();
	}


	/**
	 * @param count the count
	 * @return if there are at least count more arguments.
	 */
	public boolean hasMore(int count)
	{
		Check.value(count, "count").greater(0);
		return count <= args_.size() - index_;
	}


	/**
	 * @return the index of the current argument.
	 */
	public int index()
	{
		return index_;
	}


	/**
	 * @return the size of the argument list
	 */
	public int size()
	{
		return args_.size();
	}


	/**
	 * @return the current argument or null if there are no more arguments.
	 */
	public String get()
	{
		return hasMore() ? args_.get(index_) : null;
	}


	/**
	 * Returns the remaining arguments as list.
	 * @return the list, unmodifiable
	 * @see #index()
	 */
	public List<String> getRemaining()
	{
		return Collections.unmodifiableList(args_.subList(index_, args_.size()));
	}


	/**
	 * Returns all arguments as list.
	 * @return the list, unmodifiable
	 */
	public List<String> getAll()
	{
		return Collections.unmodifiableList(args_);
	}


	/**
	 * @return if the next argument matches the given string. If true, the string is consumed, i.e. the
	 *		arguments list advances to the next argument.
	 * @param s a string
	 */
	public boolean consume(String s)
	{
		if (hasMore() && get().equals(s))
		{
			index_++;
			return true;
		}
		else
			return false;
	}


	/**
	 * @return if the current argument matches any of the given strings. If yes the argument is consumed
	 * @param any the strings
	 */
	public boolean consumeAny(String... any)
	{
		for (String s : any)
		{
			if (consume(s))
				return true;
		}
		return false;
	}


	/**
	 * @return a GetValue object which allows to access the next argument and convert to other types
	 * @throws IllegalArgumentException if there are no more arguments
	 */
	public GetString next()
	{
		return next(null);
	}


	/**
	 * @return a Next object which allows to access the next argument and convert to other types
	 * @param what describes the argument and is used in error messages. Can be null.
	 * @throws IllegalArgumentException if there are no more arguments
	 */
	public GetString next(String what)
	{
		if (!hasMore())
			throw iae(what, "expected", null);
		return GetString.of(args_.get(index_++), what);
	}


	/**
	 * @return if the next argument starts matches the given pattern.
	 * @param pattern a pattern
	 */
	public boolean nextMatches(Pattern pattern)
	{
		Check.notNull(pattern, "pattern");
		return hasMore() && pattern.matcher(get()).matches();
	}


	/**
	 * @return if the next argument matches the given test
	 * @param test a test
	 */
	public boolean nextMatches(Predicate<String> test)
	{
		Check.notNull(test, "test");
		return hasMore() && test.test(get());
	}


	/**
	 * @return if the next argument starts with the given string.
	 * @param s a string
	 */
	public boolean nextStartsWith(String s)
	{
		return hasMore() && get().startsWith(s);
	}


	/**
	 * Replaces the current argument with the given replacement string.
	 * @param replacement a string
	 * @return was the current argument replaced?
	 */
	public boolean replace(String replacement)
	{
		Check.notNull(replacement, "replacement");
		if (hasMore())
		{
			args_.set(index_, replacement);
			return true;
		}
		else
			return false;
	}


	/**
	 * @return an IllegalArgumentException created from the parameters.
	 * @param what describes the argument
	 * @param msg an error message
	 * @param cause an error cause
	 */
	protected static IllegalArgumentException iae(String what, String msg, Exception cause)
	{
		StringBuilder s = new StringBuilder();
		if (what != null)
			s.append(what).append(' ');
		s.append("arg ").append(msg);
		return new IllegalArgumentException(s.toString(), cause);
	}
}
