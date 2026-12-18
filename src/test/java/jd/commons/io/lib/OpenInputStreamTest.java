package jd.commons.io.lib;


import static deepdive.ExpectStatic.*;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import org.junit.jupiter.api.Test;


public class OpenInputStreamTest
{
	@Test
	public void testWrap()
	{
		InputStream in = new ByteArrayInputStream(new byte[0]);
		InputStream open = OpenInputStream.wrap(in);
		expectInstance(OpenInputStream.class, open);
		expectSame(open, OpenInputStream.wrap(open));
	}
}
