package jd.commons.util;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.util.Map;
import org.junit.jupiter.api.Test;


public class PairTest
{
	private static final Pair<String,Integer> A_2 = Pair.of("a", 2);


	@Test
	public void test()
	{
		expectEqual("a", A_2.first());
		expectEqual(2, A_2.second());
		expectEqual(A_2.hashCode(), A_2.hashCode());
		expectEqual("<a:2>", A_2.toString());
		expectEqual("A", A_2.mapFirst(String::toUpperCase).first());
		expectEqual(3, A_2.mapSecond(n -> n + 1).second());

		Pair<Integer,String> swap = A_2.swap();
		expectEqual(2, swap.first());
		expectEqual("a", swap.second());

		A_2.accept((f,s) -> {
			expectEqual("a", f);
			expectEqual(2, s);
		});

		expectEqual(Integer.valueOf(3), A_2.reduce((f,s) -> f.length() + s));

		expectThat(Pair.stream(A_2)).elems$("a", 2);
	}


	@Test
	public void testEqual()
	{
		expectEqual(A_2, A_2.copy());
		not().expectEqual(A_2, "a");
		not().expectEqual(A_2, Pair.of("b", 2));
		not().expectEqual(A_2, Pair.of("a", 3));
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
