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
package jd.commons.io.fluent;


import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.Charset;


/**
 * Decodes byte input using a charset and forwards to chars to a char handler.
 * @see EncodeHandler
 */
class DecodeHandler<R,E extends Exception> extends IOHandler<ByteSource,InputStream,R,E>
{
	private final IOHandler<CharSource,Reader,R,E> charHandler_;
	private final Charset charset_;


	public DecodeHandler(IOHandler<CharSource,Reader,R,E> charHandler, Charset charset)
	{
		charHandler_ = charHandler;
		charset_     = charset;
	}


	/**
	 * Returns the inner IOHandler.
	 */
	@Override
	public IOHandler<?,?,?,?> getInner()
	{
		return charHandler_;
	}


	@Override
	public R runSupplier(ByteSource source) throws E
	{
		return charHandler_.runSupplier(source.as(charset_));
	}


	@Override
	public R runDirect(InputStream in) throws E
	{
		return charHandler_.runDirect(new InputStreamReader(in, charset_));
	}
}
