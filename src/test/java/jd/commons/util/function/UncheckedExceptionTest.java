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
package jd.commons.util.function;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;


public class UncheckedExceptionTest
{
	@Test
	public void testCreate()
	{
		IllegalArgumentException e1 = new IllegalArgumentException();
		RuntimeException ue1 = UncheckedException.wrap(e1);
		expectSame(e1, ue1);
		expectNull(UncheckedException.checkedCause(ue1));

		IOException e2 = new IOException();
		RuntimeException ue2 = UncheckedException.wrap(e2);
		expectThat(ue2).isA(UncheckedIOException.class).cause().same(e2);
		expectSame(e2, UncheckedException.checkedCause(ue2));

		SQLException e3 = new SQLException();
		RuntimeException ue3 = UncheckedException.wrap(e3);
		expectThat(ue3).isA(UncheckedException.class).cause().same(e3);
		expectSame(e3, UncheckedException.checkedCause(ue3));
	}


	@Test
	public void testRethrow()
	{
		IllegalArgumentException iae = new IllegalArgumentException();
		IOException ioe = new IOException();
		SQLException se = new SQLException();
		UncheckedIOException uioe = (UncheckedIOException)UncheckedException.wrap(ioe);
		UncheckedException ue = (UncheckedException)UncheckedException.wrap(se);

		expectError(() -> UncheckedException.rethrow(iae, IOException.class)).same(iae);
		expectError(() -> UncheckedException.rethrow(ioe, IOException.class)).same(ioe);
		expectError(() -> UncheckedException.rethrow(uioe,IOException.class)).same(ioe);
		expectError(() -> UncheckedException.rethrow(ue,  IOException.class)).same(ue);
	}
}
