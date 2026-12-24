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
