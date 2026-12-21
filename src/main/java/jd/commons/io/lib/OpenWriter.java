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


import java.io.FilterWriter;
import java.io.IOException;
import java.io.Writer;
import jd.commons.check.Check;


/**
 * A FilterWriter which does not close the underlying writer
 * when its {@link #close()} method is called.
 */
public class OpenWriter extends FilterWriter
{
	/**
	 * Returns an OpenWriter which wraps the given Writer and does nothing when its close method is called.
	 * If the provided stream is already an OpenWriter it is returned unchanged.
	 * @param writer a Writer, not null
	 * @return an OpenWriter
	 */
	public static OpenWriter wrap(Writer writer)
	{
		Check.notNull(writer, "writer");
		return writer instanceof OpenWriter ? (OpenWriter)writer : new OpenWriter(writer);
	}


	/**
	 * Creates a new OpenWriter.
	 * @param writer Writer reader
	 */
	protected OpenWriter(Writer writer)
	{
		super(writer);
	}


	/**
	 * Calls flush.
	 */
	@Override
	public void close() throws IOException
	{
		flush();
	}
}
