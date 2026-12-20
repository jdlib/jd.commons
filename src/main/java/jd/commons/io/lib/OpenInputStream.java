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
package jd.commons.io.lib;


import java.io.FilterInputStream;
import java.io.InputStream;
import jd.commons.check.Check;


/**
 * A FilterInputStream which does not close the underlying stream
 * when its {@link #close()} method is called.
 */
public class OpenInputStream extends FilterInputStream
{
	/**
	 * Returns an OpenInputStream which wraps the given InputStream and does nothing when its close method is called.
	 * If the provided stream is already an OpenInputStream it is returned unchanged.
	 * @param in an InputStream, not null
	 * @return an OpenInputStream
	 */
	public static OpenInputStream wrap(InputStream in)
	{
		Check.notNull(in, "in");
		return in instanceof OpenInputStream ? (OpenInputStream)in : new OpenInputStream(in);
	}


	/**
	 * Creates a new OpenInputStream.
	 * @param in another InputStream
	 */
	protected OpenInputStream(InputStream in)
	{
		super(in);
	}


	/**
	 * Does nothing.
	 */
	@Override
	public void close()
	{
		// does nothing
	}
}
