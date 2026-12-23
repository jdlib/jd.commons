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


import java.util.Collection;


/**
 * A Check class for the elements of a Collection.
 * @param <T> the type of the collection elements
 */
public final class CheckElems<T> extends CheckHelper
{
	private final Collection<T> collection_;
	private final String what_;


	/**
	 * Creates a new CheckElems object.
	 * @param collection a collection
	 * @param what describes the collection
	 */
	CheckElems(Collection<T> collection, String what)
	{
		collection_	= Check.notNull(collection, what);
		what_ 		= what;
	}


	/**
	 * Checks that the elements are not empty.
	 * @return this
	 */
	public CheckElems<T> notEmpty()
	{
		if (collection_.isEmpty())
			throw new IllegalArgumentException(normWhat(what_) + " is empty");
		return this;
	}


	/**
	 * Checks that none of the elements is null.
	 * @return this
	 */
	public CheckElems<T> noneNull()
	{
		return notContains(null);
	}


	/**
	 * Checks that the elements do not contain the given value.
	 * @param value a value
	 * @return this
	 */
	public CheckElems<T> notContains(T value)
	{
		if (doesContain(value))
			throw new IllegalArgumentException(normWhat(what_) + " contains " + argString(value));
		return this;
	}


	/**
	 * Checks that the elements do contain the given value.
	 * Lookups use the contains method of the collection, so a comparator-based set
	 * uses its comparator; a collection that rejects null by throwing a NullPointerException
	 * is treated as not containing null.
	 * @param value a value
	 * @return this
	 */
	public CheckElems<T> contains(T value)
	{
		if (!doesContain(value))
			throw new IllegalArgumentException(normWhat(what_) + " not contains " + argString(value));
		return this;
	}


	private boolean doesContain(T value)
	{
		try
		{
			return collection_.contains(value);
		}
		catch (NullPointerException e)
		{
			if (value == null)
				return false; // the collection does not permit null elements, e.g. List.of, Set.of, a TreeSet with natural order etc.
			throw e;
		}
		catch (ClassCastException e)
		{
			// value's type is incompatible with the collection, e.g. a Treeset with a type comparator (raw types only)
			return false;
		}
	}
}


