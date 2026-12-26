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
package jd.commons.io;


import org.junit.jupiter.api.extension.*;
import java.io.IOException;
import java.lang.reflect.*;
import java.util.UUID;


public class FilePathTempDirExtension implements BeforeAllCallback, TestInstancePostProcessor, ParameterResolver
{
	private static final ExtensionContext.Namespace NAMESPACE = ExtensionContext.Namespace
		.create(FilePathTempDirExtension.class);


	@Override
	public void beforeAll(ExtensionContext context) throws Exception
	{
		injectFields(context.getRequiredTestClass(), null, true, context);
	}


	@Override
	public void postProcessTestInstance(Object testInstance, ExtensionContext context) throws Exception
	{
		injectFields(testInstance.getClass(), testInstance, false, context);
	}


	@Override
	public boolean supportsParameter(ParameterContext paramContext, ExtensionContext extContext)
	{
		return paramContext.isAnnotated(FilePathTempDir.class) && isSupportedType(paramContext.getParameter().getType());
	}


	@Override
	public Object resolveParameter(ParameterContext paramContext, ExtensionContext extContext)
	{
		return createScopedTempDir(extContext);
	}


	private void injectFields(Class<?> clazz, Object target, boolean isStatic, ExtensionContext context)
		throws Exception
	{
		for (Class<?> current = clazz; current != null && current != Object.class; current = current.getSuperclass())
		{
			for (Field field : current.getDeclaredFields())
			{
				if (!field.isAnnotationPresent(FilePathTempDir.class))
					continue;
				if (Modifier.isStatic(field.getModifiers()) != isStatic)
					continue;

				Class<?> type = field.getType();
				if (!isSupportedType(type))
					throw new ExtensionConfigurationException("not supported " + type.getName());

				FilePath dir = createScopedTempDir(context);
				field.setAccessible(true);
				field.set(target, dir);
			}
		}
	}


	private boolean isSupportedType(Class<?> type)
	{
		return type == FilePath.class;
	}


	private FilePath.Closeable createScopedTempDir(ExtensionContext context)
	{
		String key = "tempDir-" + UUID.randomUUID();
		return context.getStore(NAMESPACE).getOrComputeIfAbsent(key, k -> {
			try
			{
				return FilePath.tempDir().createTempDir("junit5-filepath-").toCloseable();
			}
			catch (IOException e)
			{
				throw new ExtensionConfigurationException("Failed to create temp directory", e);
			}
		}, FilePath.Closeable.class);
	}
}
