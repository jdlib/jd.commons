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
package jd.commons.util;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import jd.commons.util.Slice.Indexes;


public class SliceTest
{
	@Test
	public void testStart()
	{
		Slice start0 = Slice.builder().build();
		expectIndexes(start0.indexes(3), 0, 1, 2);

		Slice start1 = Slice.builder().start(1).build();
		expectIndexes(start1.indexes(3), 1, 2);

		Slice startNeg = Slice.builder().start(-3).build();
		expectIndexes(startNeg.indexes(5), 2, 3, 4);
	}


	@Test
	public void testEnd()
	{
		Slice end4 = Slice.builder().end(4).build();
		expectIndexes(end4.indexes(3), 0, 1, 2);
		expectIndexes(end4.indexes(5), 0, 1, 2, 3);
	}


	@Test
	public void testStep()
	{
		Slice plus2 = Slice.builder().step(2).build();
		expectIndexes(plus2.indexes(5), 0, 2, 4);

		Slice revert = Slice.builder().step(-1).build();
		expectIndexes(revert.indexes(5), 4, 3, 2, 1, 0);

		Slice minus3 = Slice.builder().step(-3).build();
		expectIndexes(minus3.indexes(10), 9, 6, 3, 0);

		Slice zero = Slice.builder().step(0).build();
		expectIndexes(zero.indexes(10));

		Slice minValue = Slice.builder().step(Integer.MIN_VALUE).build();
		expectIndexes(minValue.indexes(3), 2);
	}


	@Test
	public void testApplyToList()
	{
		Slice slice = Slice.builder().start(1).build();
		expectEqual(List.of("b", "c"), slice.applyTo(List.of("a", "b", "c")));
	}


	@Test
	public void testApplyToArray()
	{
		Slice slice = Slice.builder().end(2).build();
		expectThat(slice.applyTo(new String[] { "a", "b", "c" })).elems("a", "b");
	}


	@Test
	public void testIndexesEmpty()
	{
		// invalid len
		expectIndexesEmpty(Slice.builder().end(2).build(), -1);

		// step > 0: start >= end
		expectIndexesEmpty(Slice.builder().start(3).end(3).build(), 12);

		// step < 0: start <= end
		expectIndexesEmpty(Slice.builder().start(3).end(3).step(-1).build(), 12);
	}


	@Test
	public void testForEachInt()
	{
		Slice.Indexes indexes = Slice.builder().start(1).step(2).build().indexes(10);
		StringBuilder s = new StringBuilder();
		indexes.forEach(n -> s.append(n));
		expectEqual("13579", s.toString());
	}


	@Test
	public void testOverflow()
	{
		Slice s = new Slice(1, null, Integer.MAX_VALUE);
		int[] indexes = s.indexes(2).get();
		expectThat(indexes).elems(1);
	}


	@Test
	public void testToString()
	{
		expectToString(":", Slice.builder());
		expectToString("1:", Slice.builder().start(1));
		expectToString("1:2", Slice.builder().start(1).end(2));
		expectToString("1:5:2", Slice.builder().start(1).end(5).step(2));
	}


	@Test
	public void testEqualsHashCode()
	{
		Slice start0 = Slice.builder().start(0).build();
		Slice end1 = Slice.builder().end(1).build();
		Slice step2 = Slice.builder().step(2).build();
		Slice step3 = Slice.builder().step(3).build();
		Slice start0End1 = Slice.builder().start(0).end(1).build();
		Slice start0Step2 = Slice.builder().start(0).step(2).build();

		expectEqual(start0, start0);
		expectEqual(end1, end1);
		expectEqual(step2, step2);

		not().expectEqual(0, start0.hashCode());

		not().expectEqual(start0, Long.valueOf(1));
		not().expectEqual(start0, end1);
		not().expectEqual(start0, step2);
		not().expectEqual(start0, start0End1);
		not().expectEqual(start0, start0Step2);
		not().expectEqual(end1, step2);
		not().expectEqual(step2, step3);
	}


	private static void expectIndexes(Slice.Indexes indexes, int... expected)
	{
		expectThat(indexes.get()).equal(expected);
	}


	private static void expectToString(String expected, Slice.Builder builder)
	{
		expectEqual(expected, builder.build().toString());
	}


	private static void expectIndexesEmpty(Slice slice, int len)
	{
		expectSame(Indexes.EMPTY, slice.indexes(len));
	}
}
