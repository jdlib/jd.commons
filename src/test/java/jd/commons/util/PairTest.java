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
import java.util.Map;
import org.junit.jupiter.api.Test;


public class PairTest
{
	private static final Pair<String,Integer> A_2 = new Pair<>("a", 2);
	private static final Pair<String,Integer> NULL_NULL = new Pair<>(null, null);


	@Test
	public void test()
	{
		expectEqual("a", A_2.first());
		expectEqual(2, A_2.second());
		expectEqual(A_2.hashCode(), A_2.hashCode());
		expectEqual("<a:2>", A_2.toString());
		expectEqual("A", A_2.mapFirst(String::toUpperCase).first());
		expectEqual(3, A_2.mapSecond(n -> n + 1).second());
		expectNull(NULL_NULL.first());
		expectNull(NULL_NULL.second());
		not().expectEqual(A_2, NULL_NULL);
		expectEqual("<null:null>", NULL_NULL.toString());

		Pair<Integer,String> swap = A_2.swap();
		expectEqual(2, swap.first());
		expectEqual("a", swap.second());

		A_2.accept((f,s) -> {
			expectEqual("a", f);
			expectEqual(2, s);
		});

		expectEqual(Integer.valueOf(3), A_2.reduce((f,s) -> f.length() + s));

		expectThat(Pair.stream(A_2)).elems$("a", 2);
		expectThat(Pair.stream(NULL_NULL)).elems$(null, null);
	}


	@Test
	public void testEqual()
	{
		not().expectEqual(A_2, "a");
		not().expectEqual(A_2, new Pair<>("b", 2));
		not().expectEqual(A_2, new Pair<>("a", 3));
	}


	@Test
	public void testMapEntry()
	{
		Pair<String,Integer> p = Pair.ofEntry(Map.entry("a", 2));
		expectEqual("a", p.first());
		expectEqual(2, p.second());

		Map.Entry<String,Integer> entry = p.toEntry();
		expectEqual("a", entry.getKey());
		expectEqual(2, entry.getValue());
	}
}
