package jd.commons.io.lib;


import static deepdive.ExpectStatic.*;
import java.io.Reader;
import java.io.StringReader;
import org.junit.jupiter.api.Test;


public class OpenReaderTest
{
	@Test
	public void testWrap()
	{
		Reader reader = new StringReader("a");
		Reader open = OpenReader.wrap(reader);
		expectInstance(OpenReader.class, open);
		expectSame(open, OpenReader.wrap(open));
	}
}
