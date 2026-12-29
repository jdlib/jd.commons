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


/**
 * Creates elastic thread pools. Threads start on demand up to the core size.
 * Beyond that size, the pool reuses idle workers and tries to start a worker
 * for each task that would otherwise have to wait, up to the maximum.
 * Excess tasks wait in an unbounded queue unless a capacity is set on the builder.
 * <pre>{@code
 * try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(2, 8))
 * {
 *     pool.execute(task);
 * }
 * }</pre>
 * Growth is best effort. A worker can retire just as a task is queued.
 * Avoid waiting for another task in the same pool, since all workers could be waiting.
 */
public final class ElasticExecutors
{
	private ElasticExecutors()
	{
	}


	/**
	 * Creates a pool with FIFO ordering of waiting tasks.
	 */
	public static ElasticExecutorService newElasticThreadPool(int coreSize, int maximumSize)
	{
		return builder().corePoolSize(coreSize).maximumPoolSize(maximumSize).build();
	}


	/**
	 * Creates a pool with priority ordering of waiting tasks.
	 */
	public static PriorityExecutorService newPriorityThreadPool(int coreSize, int maximumSize)
	{
		return builder().corePoolSize(coreSize).maximumPoolSize(maximumSize).buildPriorityExecutor();
	}


	/**
	 * Returns a new builder for configuring one or more pools.
	 */
	public static ElasticExecutorBuilder builder()
	{
		return new ElasticExecutorBuilder();
	}
}
