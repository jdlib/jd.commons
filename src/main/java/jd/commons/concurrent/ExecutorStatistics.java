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
 * Immutable monitoring snapshot. Values are sampled independently and may reflect different instants during
 * concurrent submissions and completions.
 */
public final class ExecutorStatistics
{
	private final int poolSize_;
	private final int activeThreads_;
	private final int largestPoolSize_;
	private final int queuedTasks_;
	private final int outstandingTasks_;
	private final long completedTasks_;
	private final long rejectedTasks_;


	ExecutorStatistics(WorkerPool pool, SubmissionTracker tracker)
	{
		poolSize_ = pool.getPoolSize();
		activeThreads_ = pool.getActiveCount();
		largestPoolSize_ = pool.getLargestPoolSize();
		queuedTasks_ = pool.getQueue().size();
		outstandingTasks_ = tracker.outstanding();
		completedTasks_ = pool.getCompletedTaskCount();
		rejectedTasks_ = tracker.rejected();
	}


	/**
	 * @return the current worker count.
	 */
	public int poolSize()
	{
		return poolSize_;
	}


	/**
	 * @return the number of workers executing tasks.
	 */
	public int activeThreads()
	{
		return activeThreads_;
	}


	/**
	 * @return the highest worker count reached so far.
	 */
	public int largestPoolSize()
	{
		return largestPoolSize_;
	}


	/**
	 * @return the number of tasks waiting in the queue.
	 */
	public int queuedTasks()
	{
		return queuedTasks_;
	}


	/**
	 * @return the number of tasks being submitted, queued or executing.
	 */
	public int outstandingTasks()
	{
		return outstandingTasks_;
	}


	/**
	 * @return the number of tasks finished by workers, including failures.
	 */
	public long completedTasks()
	{
		return completedTasks_;
	}


	/**
	 * @return the number of failed submissions, including failures to start a worker.
	 */
	public long rejectedTasks()
	{
		return rejectedTasks_;
	}


	@Override
	public String toString()
	{
		return "poolSize=" + poolSize_ + ", activeThreads=" + activeThreads_ + ", largestPoolSize=" + largestPoolSize_
			+ ", queuedTasks=" + queuedTasks_ + ", outstandingTasks=" + outstandingTasks_ + ", completedTasks="
			+ completedTasks_ + ", rejectedTasks=" + rejectedTasks_;
	}
}
