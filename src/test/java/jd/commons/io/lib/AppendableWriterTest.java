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
package jd.commons.io.lib;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.Writer;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import deepdive.actual.java.lang.ThrowableActual;


public class AppendableWriterTest
{
	@Test
	public void testWrite() throws Exception
	{
		StringBuilder s = new StringBuilder();
		try (AppendableWriter w = new AppendableWriter(s))
		{
			expectSame(s, w.getAppendable());

			w.append('a').append("bc").append(".de", 1, 3);
			w.write('f');
			w.write("gh");
			w.write(".ij.", 1, 2);

			expectEqual("abcdefghij", w.toString());
		}
	}


	@Test
	public void testWrap()
	{
		Appendable a1 = Writer.nullWriter();
		expectSame(a1, AppendableWriter.wrap(a1));

		Appendable a2 = new StringBuilder();
		expectInstance(AppendableWriter.class, AppendableWriter.wrap(a2));
	}


	@Test
	public void testWriteArgCheck() throws Exception
	{
		AppendableWriter out = new AppendableWriter(new StringBuilder());
		char[] cbuf = new char[5];
		testWriteArgCheck(out, cbuf, -1, 5);
		testWriteArgCheck(out, cbuf, 6, 5);
		testWriteArgCheck(out, cbuf, 0, -1);
	}


	private void testWriteArgCheck(AppendableWriter out, char[] cbuf, int off, int len) throws Exception
	{
		expectThrows(IndexOutOfBoundsException.class, () -> out.write(cbuf, off, len));
	}


	@SuppressWarnings("try") // auto-closeable resource is never referenced
	@Test
	public void testClose() throws Exception
	{
		CloseableAppendable ca = new CloseableAppendable();
		try (AppendableWriter out = new AppendableWriter(ca))
		{
		}
		expectEqual(1, ca.closed);

		AutoCloseableAppendable aca = new AutoCloseableAppendable(null);
		try (AppendableWriter out = new AppendableWriter(aca))
		{
		}
		expectEqual(1, aca.closed);

		IllegalArgumentException iae = new IllegalArgumentException();
		testAutoCloseableException(iae).same(iae);

		IOException ioe = new FileNotFoundException();
		testAutoCloseableException(ioe).same(ioe);

		SQLException so = new SQLException();
		testAutoCloseableException(so).isA(IOException.class).cause(so);
	}


	@SuppressWarnings("try") // auto-closeable resource is never referenced
	private ThrowableActual<?, ?, ?> testAutoCloseableException(Exception e)
	{
		return expectError(() -> {
			try (AppendableWriter out = new AppendableWriter(new AutoCloseableAppendable(e)))
			{
			}
		});
	}


	private static class BaseAppendable implements Appendable
	{
		public int closed;
		protected final StringBuilder sb_ = new StringBuilder();


		@Override
		public Appendable append(CharSequence s) throws IOException
		{
			sb_.append(s);
			return this;
		}

		@Override
		public Appendable append(CharSequence s, int start, int end) throws IOException
		{
			sb_.append(s, start, end);
			return this;
		}

		@Override
		public Appendable append(char c) throws IOException
		{
			sb_.append(c);
			return this;
		}
	}

	private static class CloseableAppendable extends BaseAppendable implements Closeable
	{
		@Override
		public void close() throws IOException
		{
			closed++;
		}
	}


	@SuppressWarnings("try") // auto-closeable resource has a member method close() that could throw InterruptedException
	private static class AutoCloseableAppendable extends BaseAppendable implements AutoCloseable
	{
		private final Exception toThrow_;

		public AutoCloseableAppendable(Exception toThrow)
		{
			toThrow_ = toThrow;
		}

		@Override
		public void close() throws Exception
		{
			closed++;
			if (toThrow_ != null)
				throw toThrow_;
		}
	}
}
