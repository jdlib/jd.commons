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
import java.sql.SQLException;
import org.junit.jupiter.api.Test;


public class XPredicateTest
{
	@Test
	public void test() throws SQLException
	{
		XPredicate<String,SQLException> pTrue  = s -> true;
		XPredicate<String,SQLException> pFalse = s -> false;

		expectTrue(pTrue.and(pTrue).test("x"));
		expectFalse(pTrue.and(pFalse).test("x"));
		expectFalse(pFalse.and(pTrue).test("x"));
		expectTrue(pTrue.or(pFalse).test("x"));
		expectTrue(pFalse.or(pTrue).test("x"));
		expectFalse(pFalse.or(pFalse).test("x"));
		expectFalse(pTrue.negate().test("x"));
		expectTrue(pFalse.negate().test("x"));
	}


	@Test
	public void testUnchecked() throws SQLException
	{
		XPredicate<String,SQLException> p1 = s -> s.length() > 0;
		XPredicate<String,SQLException> p2 = s -> { throw new SQLException(); };
		XPredicate<String,InterruptedException> p3 = s -> { throw new InterruptedException(); };

		expectTrue(XPredicate.unchecked(p1).test("s"));
		expectError(() -> XPredicate.unchecked(p2).test("s"))
			.isA(UncheckedException.class)
			.cause().isA(SQLException.class);
		expectError(() -> XPredicate.unchecked(p3).test("s"))
			.isA(UncheckedException.class)
			.cause().isA(InterruptedException.class);
		expectTrue(Thread.interrupted());
	}


	@Test
	public void testTRUEFALSE() throws Exception
	{
		XPredicate<String,Exception> f = XPredicate.FALSE();
		XPredicate<String,Exception> t = XPredicate.TRUE();

		expectFalse(f.test("x"));
		expectSame(t, f.negate());
		expectSame(t, f.or(t));
		expectSame(f, f.and(t));

		expectTrue(t.test("x"));
		expectSame(f, t.negate());
		expectSame(t, t.or(t));
		expectSame(f, t.and(f));
	}
}
