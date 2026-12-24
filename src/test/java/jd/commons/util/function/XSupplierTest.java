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
import org.junit.jupiter.api.Test;


public class XSupplierTest
{
	@Test
	public void testUnchecked() throws Exception
	{
		XSupplier<String,IOException> p1 = () -> "a";
		XSupplier<String,IOException> p2 = () -> { throw new IOException(); };
		XSupplier<String,InterruptedException> p3 = () -> { throw new InterruptedException(); };

		expectEqual("a", XSupplier.unchecked(p1).get());
		expectError(() -> XSupplier.unchecked(p2).get())
			.isA(UncheckedIOException.class)
			.cause().isA(IOException.class);
		expectError(() -> XSupplier.unchecked(p3).get())
			.isA(UncheckedException.class)
			.cause().isA(InterruptedException.class);
		expectTrue(Thread.interrupted());
	}
}
