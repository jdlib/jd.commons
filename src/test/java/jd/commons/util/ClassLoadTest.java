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
import org.junit.jupiter.api.Test;


public class ClassLoadTest
{
	@Test
	public void testGet() throws Exception
	{
		Class<?> c = getClass();
		expectSame(c, ClassLoad.forName(c.getName()).get());

		expectError(() -> ClassLoad.forName("x").get())
			.isA(ClassNotFoundException.class);

		expectSame(String[].class, ClassLoad.forName("[Ljava.lang.String;").get());
	}


	@Test
	public void testGetOrNull() throws Exception
	{
		expectSame(String.class, ClassLoad.forName(String.class.getName()).getOrNull());
		expectNull(ClassLoad.forName("x").getOrNull());

		String unloadable = getClass().getName() + "$Unloadable";
		expectError(() -> ClassLoad.forName(unloadable).getOrNull())
			.isA(ExceptionInInitializerError.class)
			.message("Unloadable");
	}


	@SuppressWarnings("unused")
	private static class Unloadable
	{
		static
		{
			if (true)
				throw new ExceptionInInitializerError("Unloadable");
		}
	}


	@Test
	public void testGetOrThrow() throws Exception
	{
		expectSame(String.class, ClassLoad.forName(String.class.getName()).getOrThrow(IllegalStateException::new));
		expectError(() -> ClassLoad.forName("x").getOrThrow(IllegalStateException::new))
			.isA(IllegalStateException.class)
			.cause().isA(ClassNotFoundException.class);

		expectError(() -> ClassLoad.forName("java.lang.String").using(new LinkageErrorLoader())
			.getOrThrow(IllegalStateException::new))
			.isA(NoClassDefFoundError.class);

		expectError(() -> ClassLoad.forName("x")
			.getOrThrow(e -> null)) // converter returns null
			.isA(IllegalStateException.class)
			.cause().isA(ClassNotFoundException.class);

	}


	@Test
	public void testLoadBy() throws Exception
	{
		Class<?> c = getClass();
		expectSame(c, ClassLoad.forName(c.getName()).using(c.getClassLoader()).get());
	}


	@Test
	public void testDerivedFrom() throws Exception
	{
		Class<? extends CharSequence> csc = ClassLoad.forName(String.class.getName())
			.derivedFrom(CharSequence.class).get();
		expectSame(String.class, csc);

		expectError(() -> ClassLoad.forName(String.class.getName())
			.derivedFrom(getClass()).get())
			.isA(IllegalArgumentException.class)
			.message("java.lang.String is not derived from " + getClass().getName());
	}


	@Test
	public void testRunStaticInitializers() throws Exception
	{
		expectThat(ClassLoad.forName(getClass().getName() + "$Dangerous").runStaticInitializers(false).get())
			.name().endsWith("Dangerous");
	}


	@SuppressWarnings("unused")
	private static class Dangerous
	{
		static
		{
			System.out.println(System.getProperty("does-not-exist").length());
		}
	}


	@Test
	public void testUsing() throws Exception
	{
		ClassLoader ctxtloader = Thread.currentThread().getContextClassLoader();
		Thread.currentThread().setContextClassLoader(new MyClassLoader());
		try
		{
			expectSame(String.class, ClassLoad.forName("java.lang.String").get());
		}
		finally
		{
			Thread.currentThread().setContextClassLoader(ctxtloader);
		}
	}


	private static class MyClassLoader extends ClassLoader
	{
		private MyClassLoader()
		{
			super(ClassLoad.class.getClassLoader());
		}
	}

	private static class LinkageErrorLoader extends ClassLoader
	{
		private LinkageErrorLoader()
		{
			super(ClassLoad.class.getClassLoader());
		}

		@Override
		protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
		{
			throw new NoClassDefFoundError(name);
		}
	}
}
