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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;


/**
 * Owns the JDK executor protocol. Its queue and rejection handler stay private to the library.
 */
final class WorkerPool extends ThreadPoolExecutor
{
	private final SubmissionTracker tracker_ = new SubmissionTracker();
	private final Duration keepAlive_;


	WorkerPool(int core, int maximum, Duration keepAlive, ThreadFactory factory, int capacity)
	{
		super(core, maximum, TimeUnit.NANOSECONDS.convert(keepAlive), TimeUnit.NANOSECONDS,
			new ScalingQueue(capacity), task -> {
				Thread thread = factory.newThread(task);
				if (thread == null)
					throw new RejectedExecutionException("Thread factory returned null");
				return thread;
			}, (task, pool) -> ((WorkerPool)pool).retryOrReject((WorkItem)task));
		keepAlive_ = keepAlive;
	}


	Duration keepAlive()
	{
		return keepAlive_;
	}


	ExecutorStatistics statistics()
	{
		return new ExecutorStatistics(this, tracker_);
	}


	void dispatch(TaskPriority priority, Runnable command)
	{
		WorkItem item = new WorkItem(command, priority, tracker_.nextSequence(), this);
		admit(item, getPoolSize());
	}


	// Passing the snapshot lets tests simulate the last worker retiring before admission.
	void admit(WorkItem item, int workers)
	{
		int outstanding = tracker_.register();
		try
		{
			item.tryGrowth_ = workers < getMaximumPoolSize() && outstanding > workers;
			super.execute(item);
		}
		catch (RuntimeException | Error failure)
		{
			// A factory can fail even after enqueueing, when the last worker just
			// retired. Only roll back a queued task if we still own it.
			if (item.enqueued_ && !remove(item))
			{
				// Reporting rejection could cause the caller to run the task twice.
				System.getLogger(WorkerPool.class.getName()).log(
					failure instanceof Error ? System.Logger.Level.ERROR : System.Logger.Level.WARNING,
					"Worker start failed after the command was claimed", failure);
				return;
			}
			tracker_.reject();
			throw failure;
		}
	}


	private void retryOrReject(WorkItem item)
	{
		if (item.tryGrowth_ && !isShutdown())
		{
			// A concurrent submission won the last worker. Retry once without
			// refusing offer, so the JDK still checks shutdown and worker count
			// after enqueueing. Inserting directly could strand a task forever.
			item.tryGrowth_ = false;
			super.execute(item);
			return;
		}
		// If the JDK had queued this item, it already removed it on shutdown.
		item.enqueued_ = false;
		throw new RejectedExecutionException(isShutdown() ? "Executor shut down" : "Queue full");
	}


	// A worker, a successful removal, and a shutdown drain are mutually exclusive
	// owners of an accepted item. Cancelling a running future cannot release it.
	@Override
	protected void afterExecute(Runnable command, Throwable error)
	{
		tracker_.release();
	}


	void removeCancelled(WorkItem item)
	{
		if (remove(item))
			tracker_.release();
	}


	@Override
	public List<Runnable> shutdownNow()
	{
		List<Runnable> waiting = super.shutdownNow();
		List<Runnable> commands = new ArrayList<>(waiting.size());
		for (Runnable task : waiting)
		{
			WorkItem item = (WorkItem)task;
			tracker_.release();
			commands.add(item.command_);
			item.cancelWaitingResult();
		}
		return commands;
	}
}
