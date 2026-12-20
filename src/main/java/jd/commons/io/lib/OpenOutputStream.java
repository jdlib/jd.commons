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


import java.io.IOException;
import java.io.OutputStream;
import jd.commons.check.Check;


/**
 * A FilterOutputStream which does not close the underlying stream
 * when its {@link #close()} method is called.
 */
public class OpenOutputStream extends ProxyOutputStream
{
	/**
	 * Returns am OpenOutputStream which wraps the given OutputStream and does nothing when its close method is called.
	 * If the provided stream is already an OpenOutputStream it is returned unchanged.
	 * @param out an OutputStream, not null
	 * @return an OpenOutputStream
	 */
	public static OpenOutputStream wrap(OutputStream out)
	{
		Check.notNull(out, "out");
		return out instanceof OpenOutputStream ? (OpenOutputStream)out : new OpenOutputStream(out);
	}


	/**
	 * Creates a new OpenOutputStream.
	 * @param out another OutputStream
	 */
	protected OpenOutputStream(OutputStream out)
	{
		super(out);
	}


	/**
	 * Calls flush.
	 */
	@Override
	public void close() throws IOException
	{
		out_.flush();
	}
}
