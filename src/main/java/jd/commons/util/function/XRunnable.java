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


import jd.commons.check.Check;


/**
 * A functional interface like {@link Runnable} which is allowed
 * to throw a checked exception.
 */
@FunctionalInterface
public interface XRunnable<E extends Exception>
{
	/**
	 * Runs the runnable.
	 * @throws E if the operation fails
	 */
	public void run() throws E;


	/**
	 * Turns an XRunnable into an unchecked Runnable. Any exception thrown by the original runnable is converted
	 * to a RuntimeException using {@link UncheckedException#wrap(Exception)}
	 * @param runnable an XRunnable
	 * @return the unchecked runnable
	 */
	static Runnable unchecked(XRunnable<?> runnable)
	{
		Check.notNull(runnable, "runnable");
		return () -> {
			try
			{
				runnable.run();
			}
			catch (Exception e)
			{
				throw UncheckedException.wrapCaught(e);
			}
		};
	}
}
