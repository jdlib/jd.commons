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
package jd.commons.util.function;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;


public class XConsumerTest
{
	@Test
	public void test() throws SQLException
	{
		final StringBuilder b = new StringBuilder();
		XConsumer<String,SQLException> c  = s -> b.append(s);
		c.accept("a");
		expectEqual("a", b.toString());

		XConsumer<String,SQLException> c2 = c.andThen(c);
		b.setLength(0);
		c2.accept("a");
		expectEqual("aa", b.toString());
	}


	@Test
	public void testToFunction() throws Exception
	{
		XConsumer<String,IOException> c = s -> {};
		expectNull(c.toXFunction().apply("x"));
	}


	@Test
	public void testUnchecked() throws Exception
	{
		XConsumer<String,IOException> c1 = s -> {};
		XConsumer<String,IOException> c2 = s -> { throw new IOException(); };
		XConsumer<String,InterruptedException> c3 = s -> { throw new InterruptedException(); };

		XConsumer.unchecked(c1).accept("a");
		expectError(() -> XConsumer.unchecked(c2).accept("a"))
			.isA(UncheckedIOException.class)
			.cause().isA(IOException.class);
		expectError(() -> XConsumer.unchecked(c3).accept("s"))
			.isA(UncheckedException.class)
			.cause().isA(InterruptedException.class);
		expectTrue(Thread.interrupted());
	}
}
