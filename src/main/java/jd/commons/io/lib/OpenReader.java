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


import java.io.FilterReader;
import java.io.Reader;
import jd.commons.check.Check;


/**
 * A FilterReader which does not close the underlying reader
 * when its {@link #close()} method is called.
 */
public class OpenReader extends FilterReader
{
	/**
	 * Returns an OpenReader which wraps the given Reader and does nothing when its close method is called.
	 * If the provided reader is already an OpenReader it is returned unchanged.
	 * @param reader a Reader, not null
	 * @return an OpenReader
	 */
	public static OpenReader wrap(Reader reader)
	{
		Check.notNull(reader, "reader");
		return reader instanceof OpenReader ? (OpenReader)reader : new OpenReader(reader);
	}


	/**
	 * Creates a new OpenReader.
	 * @param reader another reader
	 */
	protected OpenReader(Reader reader)
	{
		super(reader);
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
