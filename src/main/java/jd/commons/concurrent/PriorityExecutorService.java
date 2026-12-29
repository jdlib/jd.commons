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
package jd.commons.concurrent;


import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;


/**
 * An elastic pool that takes waiting tasks in priority order, breaking ties by
 * submission sequence. Priority never preempts running tasks. A task handed
 * directly to a new worker bypasses the queue. Concurrent workers can start or
 * finish tasks in a different order. Sustained high priority traffic can starve
 * lower priority tasks. Ordinary submissions use {@link TaskPriority#NORMAL}.
 */
public interface PriorityExecutorService extends ElasticExecutorService
{
	/**
	 * Executes a task at the given priority.
	 */
	void execute(TaskPriority priority, Runnable task);


	/**
	 * Submits a task whose future returns null on success.
	 */
	Future<?> submit(TaskPriority priority, Runnable task);


	/**
	 * Submits a task whose future returns the given result on success.
	 */
	<T> Future<T> submit(TaskPriority priority, Runnable task, T result);


	/**
	 * Submits a computation at the given priority.
	 */
	<T> Future<T> submit(TaskPriority priority, Callable<T> task);


	/**
	 * Returns an executor that submits to this same pool at the given priority.
	 */
	Executor withPriority(TaskPriority priority);
}
