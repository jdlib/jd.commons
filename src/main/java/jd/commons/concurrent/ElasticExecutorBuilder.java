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


import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import jd.commons.check.Check;


/**
 * Mutable builder obtained from {@link ElasticExecutors#builder()}. Each build creates
 * an independent pool. Configure from a single thread. Defaults are zero core threads,
 * one worker per available processor at maximum, a one minute idle timeout, an
 * unbounded queue and the JDK default thread factory.
 */
public final class ElasticExecutorBuilder
{
	private int coreSize_;
	private int maximumSize_ = Runtime.getRuntime().availableProcessors();
	private Duration keepAlive_ = Duration.ofMinutes(1);
	private int capacity_ = Integer.MAX_VALUE;
	private ThreadFactory factory_;
	private boolean coreTimeout_;


	ElasticExecutorBuilder()
	{
	}


	/**
	 * Sets the number of core workers, at least zero.
	 * @return this
	 */
	public ElasticExecutorBuilder corePoolSize(int size)
	{
		coreSize_ = Check.value(size, "corePoolSize").greaterEq(0).get();
		return this;
	}


	/**
	 * Sets the maximum number of workers, at least one and at least the core size.
	 * @return this
	 */
	public ElasticExecutorBuilder maximumPoolSize(int size)
	{
		maximumSize_ = Check.value(size, "maximumPoolSize").greater(0).get();
		return this;
	}


	/**
	 * Sets the idle timeout. Zero permits immediate retirement of excess workers.
	 * @return this
	 */
	public ElasticExecutorBuilder keepAliveTime(Duration duration)
	{
		Check.isTrue(!Check.notNull(duration, "duration").isNegative(), "duration >= 0");
		keepAlive_ = duration;
		return this;
	}


	/**
	 * Limits the number of waiting tasks to a positive capacity.
	 * @return this
	 */
	public ElasticExecutorBuilder queueCapacity(int capacity)
	{
		capacity_ = Check.value(capacity, "capacity").greater(0).get();
		return this;
	}


	/**
	 * Sets the factory for new workers. It must supply a fresh, unstarted thread on each call.
	 * Returning null causes a {@link java.util.concurrent.RejectedExecutionException}.
	 * If worker creation or startup fails during submission, the caller receives the failure
	 * unless a worker or {@code shutdownNow()} has already claimed the task.
	 * As with {@link java.util.concurrent.ThreadPoolExecutor}, other queued tasks may
	 * wait for a later submission to start a worker. If no worker remains, orderly
	 * shutdown can wait indefinitely for those tasks.
	 * @return this
	 */
	public ElasticExecutorBuilder threadFactory(ThreadFactory factory)
	{
		factory_ = Check.notNull(factory, "factory");
		return this;
	}


	/**
	 * Allows even core workers to retire after the idle timeout, which must then be positive.
	 * @return this
	 */
	public ElasticExecutorBuilder allowCoreThreadTimeout(boolean allow)
	{
		coreTimeout_ = allow;
		return this;
	}


	/**
	 * Creates a pool with FIFO ordering of waiting tasks.
	 */
	public ElasticExecutorService build()
	{
		return new DefaultElasticExecutor(createPool());
	}


	/**
	 * Creates a pool with priority ordering of waiting tasks.
	 * @return this
	 */
	public PriorityExecutorService buildPriorityExecutor()
	{
		return new DefaultElasticExecutor.Priority(createPool());
	}


	private WorkerPool createPool()
	{
		Check.isTrue(coreSize_ <= maximumSize_, "corePoolSize <= maximumPoolSize");
		Check.isTrue(!coreTimeout_ || !keepAlive_.isZero(), "positive keepAliveTime for core timeout");
		ThreadFactory factory = factory_ != null ? factory_ : Executors.defaultThreadFactory();
		WorkerPool pool = new WorkerPool(coreSize_, maximumSize_, keepAlive_, factory, capacity_);
		pool.allowCoreThreadTimeOut(coreTimeout_);
		return pool;
	}
}
