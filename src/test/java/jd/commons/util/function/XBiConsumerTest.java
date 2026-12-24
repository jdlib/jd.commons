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


public class XBiConsumerTest
{
	@Test
	public void test() throws SQLException
	{
		final StringBuilder b = new StringBuilder();
		XBiConsumer<String,String,SQLException> c  = (s1,s2) -> b.append(s1).append(s2);
		c.accept("a", "b");
		expectEqual("ab", b.toString());

		XBiConsumer<String,String,SQLException> c2 = c.andThen(c);
		b.setLength(0);
		c2.accept("a", "b");
		expectEqual("abab", b.toString());
	}


	@Test
	public void testUnchecked() throws SQLException
	{
		XBiConsumer<String,String,IOException> c1 = (s1,s2) -> {};
		XBiConsumer<String,String,IOException> c2 = (s1,s2) -> { throw new IOException(); };
		XBiConsumer<String,String,InterruptedException> c3 = (s1,s2) -> { throw new InterruptedException(); };

		XBiConsumer.unchecked(c1).accept("a", "b");
		expectError(() -> XBiConsumer.unchecked(c2).accept("a", "b"))
			.isA(UncheckedIOException.class)
			.cause().isA(IOException.class);
		expectError(() -> XBiConsumer.unchecked(c3).accept("a", "b"))
			.isA(UncheckedException.class)
			.cause().isA(InterruptedException.class);
		expectTrue(Thread.interrupted());
	}
}
