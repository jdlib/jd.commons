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


public class XBiFunctionTest
{
	@Test
	public void test() throws SQLException
	{
		XBiFunction<String,String,String,SQLException> f  = (s1,s2) -> s1 + s2;
		expectEqual("st", f.apply("s", "t"));

		XBiFunction<String,String,String,SQLException> f2 = f.andThen(s -> s + '!');
		expectEqual("st!", f2.apply("s", "t"));
	}


	@Test
	public void testUnchecked() throws SQLException
	{
		XBiFunction<String,String,String,IOException> c1 = (s1,s2) -> s1 + s2;
		XBiFunction<String,String,String,IOException> c2 = (s1,s2) -> { throw new IOException(); };
		XBiFunction<String,String,String,InterruptedException> c3 = (s1,s2) -> { throw new InterruptedException(); };

		expectEqual("ab", XBiFunction.unchecked(c1).apply("a", "b"));
		expectError(() -> XBiFunction.unchecked(c2).apply("a", "b"))
			.isA(UncheckedIOException.class)
			.cause().isA(IOException.class);
		expectError(() -> XBiFunction.unchecked(c3).apply("a", "b"))
			.isA(UncheckedException.class)
			.cause().isA(InterruptedException.class);
		expectTrue(Thread.interrupted());
	}
}
