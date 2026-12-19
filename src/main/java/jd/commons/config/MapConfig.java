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
package jd.commons.config;


import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;


/**
 * A Config implementation based on a Map.
 * MapConfig reports itself as mutable, but any modifying
 * operation will fail if the backing Map is unmodifiable.
 */
public class MapConfig extends Config
{
	private final Map<String,String> map_;


	/**
	 * @return a MapConfig which is backed by the environment variables
	 * of the current process.
	 * @see System#getenv()
	 */
	public static MapConfig getenv()
	{
		return new MapConfig(System.getenv());
	}


	/**
	 * Creates a new empty, modifiable MapConfig based
	 * on a HashMap.
	 */
	public MapConfig()
	{
		this(null);
	}


	/**
	 * Creates a new MapConfig object based on the given map.
	 * @param map a map, If null, a new HashMap will be used instead
	 */
	public MapConfig(Map<String,String> map)
	{
		map_ = map != null ? map : new HashMap<>();
	}


	/**
	 * @return the underlying map
	 */
	public Map<String,String> getMap()
	{
		return map_;
	}


	@Override
	protected boolean containsInternal(String key)
	{
		// do not use map_.containsKey(String) since it can return true even if the value is null
		return map_.get(key) != null;
	}


	@Override
	protected String getInternal(String key)
	{
		return map_.get(key);
	}


	@Override
	protected void setInternal(String key, String value)
	{
		if (value == null)
			map_.remove(key);
		else
			map_.put(key, value);
	}


	@Override
	public Config clear()
	{
		map_.clear();
		return this;
	}


	@Override
	public Stream<String> keys()
	{
		return map_.keySet().stream();
	}


	/**
	 * Returns false. The backing map might be unmodifiable
	 * and throw exceptions on any modifying operation,
	 * but we don't have a reliable way to detect this.
	 * @return false
	 */
	@Override
	public boolean isImmutable()
	{
		return false;
	}


	@Override
	protected void describe(StringBuilder s)
	{
		s.append("map");
	}
}
