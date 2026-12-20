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
package jd.commons.io.fluent.handler;


import java.io.IOException;
import java.io.Writer;
import jd.commons.check.Check;
import jd.commons.io.fluent.CharTarget;
import jd.commons.util.function.XConsumer;


public class ConsumeCharsHandler extends IOHandler<CharTarget,Writer,Void,IOException>
{
	protected final XConsumer<Writer,? extends IOException> consumer_;


	public ConsumeCharsHandler(XConsumer<Writer,? extends IOException> consumer)
	{
		consumer_ = Check.notNull(consumer, "consumer");
	}


	@Override
	public IOHandler<?,?,?,?> getInner()
	{
		return null;
	}


	@Override
	public Void runSupplier(CharTarget target) throws IOException
	{
		try (Writer out = target.getWriter())
		{
			consumer_.accept(out);
		}
		return null;
	}


	@Override
	public Void runDirect(Writer writer) throws IOException
	{
		consumer_.accept(writer);
		writer.flush();
		return null;
	}
}
