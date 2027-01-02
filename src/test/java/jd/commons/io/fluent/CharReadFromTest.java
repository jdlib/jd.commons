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


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import static jd.commons.io.fluent.FluentIO.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;


public class CharReadFromTest
{
	private static final IOHandler<CharSource,Reader,String,Exception> HANDLER = new IOHandler<>()
	{
		@Override
		public IOHandler<?,?,?,?> getInner()
		{
			return null;
		}

		@Override
		public String runSupplier(CharSource arg) throws Exception
		{
			try (Reader reader = arg.getReader())
			{
				return runDirect(reader);
			}
		}

		@Override
		public String runDirect(Reader arg) throws Exception
		{
			return arg.getClass().getName();
		}
	};
	private static final CharReadFrom<String,Exception> FROM = new CharReadFrom<>(HANDLER);


	@Test
	public void test() throws Exception
	{
		expectEqual("java.io.StringReader", FROM.from(Chars.fromString("a")));
		expectEqual("java.io.Reader$1", FROM.from(Reader.nullReader()));
		expectEqual("java.io.BufferedReader", FROM.wrap(BufferedReader::new).fromString("a"));

		IOException ioe = new IOException();
		CharSource throwingSource = () -> { throw ioe;};
		expectSame(ioe, FROM.silent().from(throwingSource));
		expectError(() -> FROM.throwing(SQLException::new).from(throwingSource))
			.isA(SQLException.class)
			.cause(ioe);
		expectError(() -> FROM.unchecked().from(throwingSource))
			.isA(UncheckedIOException.class)
			.cause(ioe);
	}


	@Test
	public void testAs() throws Exception
	{
		CharReadFrom<String,IOException> readAll = new CharReadFrom<>(new IOHandler<>()
		{
			@Override
			public IOHandler<?,?,?,?> getInner()
			{
				return null;
			}

			@Override
			public String runSupplier(CharSource source) throws IOException
			{
				try (Reader reader = source.getReader())
				{
					return runDirect(reader);
				}
			}

			@Override
			public String runDirect(Reader reader) throws IOException
			{
				return new BufferedReader(reader).readLine();
			}
		});

		String s = "\u00e4\u20ac";
		byte[] utf8 = s.getBytes(StandardCharsets.UTF_8);
		expectEqual(s, readAll.asUtf8().from(utf8));
		expectEqual("\u00c3\u00a4\u00e2\u0082\u00ac", readAll.asLatin1().from(utf8));
		expectError(() -> readAll.as(null)).isA(IllegalArgumentException.class).message("charset is null");
	}
}
