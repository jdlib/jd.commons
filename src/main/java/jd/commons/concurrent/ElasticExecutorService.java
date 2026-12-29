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
import java.util.concurrent.ExecutorService;


/**
 * An executor with a variable number of workers and a queue for excess work.
 * Submissions after shutdown or when both the workers and queue are at capacity
 * throw {@link java.util.concurrent.RejectedExecutionException}.
 * Cancelling a queued future returned by this executor's {@code submit} methods
 * removes it from the queue. A running task counts as outstanding until it exits,
 * even if its future has been cancelled.
 * <p>
 * {@link #shutdownNow()} returns the waiting commands and cancels queued futures
 * from this executor's {@code submit}, {@code invokeAll} and {@code invokeAny}
 * methods. An {@code invokeAny} call whose tasks all fail or are cancelled
 * throws {@link java.util.concurrent.ExecutionException}.
 * <p>
 * These guarantees do not extend to futures wrapped by other executors or
 * adapters. For example, {@link java.util.concurrent.ExecutorCompletionService}
 * queues a wrapper. Cancelling its future leaves the wrapper queued, and draining
 * the wrapper leaves the future pending without a completion notification.
 */
public interface ElasticExecutorService extends ExecutorService, AutoCloseable
{
	/**
	 * Returns the number of threads normally retained when idle.
	 */
	int getCorePoolSize();

	/**
	 * Returns the upper limit on workers.
	 */
	int getMaximumPoolSize();

	/**
	 * Returns the idle timeout for workers eligible to retire.
	 */
	Duration getKeepAliveTime();

	/**
	 * Returns an approximate snapshot for monitoring.
	 */
	ExecutorStatistics statistics();

	/**
	 * Shuts down and waits for termination. If interrupted, requests immediate
	 * shutdown, continues waiting and restores the interrupt flag before returning.
	 * Do not call this from a task running in this pool.
	 */
	@Override
	void close();
}
