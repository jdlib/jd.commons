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


import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;


/**
 * One identity per submission, even when the same command is submitted twice.
 * ThreadPoolExecutor relies on remove(command) to roll back a concurrent shutdown.
 */
final class WorkItem implements Runnable, Comparable<WorkItem>
{
	final Runnable command_;
	private final Result<?> result_;
	private final TaskPriority priority_;
	private final long sequence_;

	// Only the submitting thread accesses these, including during the synchronous rejection handler.
	boolean tryGrowth_;
	boolean enqueued_;


	WorkItem(Runnable command, TaskPriority priority, long sequence, WorkerPool pool)
	{
		command_ = command;
		priority_ = priority;
		sequence_ = sequence;

		// A caller can pass a future back to execute, even on a different pool.
		// Only its original submission owns cancellation of that future.
		Result<?> result = command instanceof Result<?> ? (Result<?>)command : null;
		result_ = result != null && result.onCancel(() -> pool.removeCancelled(this)) ? result : null;
	}


	void cancelWaitingResult()
	{
		if (result_ != null)
			result_.cancel(false);
	}


	@Override
	public int compareTo(WorkItem other)
	{
		int order = priority_.compareTo(other.priority_);
		return order != 0 ? order : Long.compare(sequence_, other.sequence_);
	}


	@Override
	public void run()
	{
		command_.run();
	}


	// invokeAny must queue the result itself so cancellation during shutdown also signals completion.
	static <T> Result<T> completing(Callable<T> task, Queue<Future<T>> completed)
	{
		return new Result<>(task)
		{
			@Override
			protected void done()
			{
				super.done();
				completed.add(this);
			}
		};
	}


	// Only futures created by this executor have a removal hook. Raw execute commands
	// retain their usual exception and shutdownNow semantics.
	static class Result<T> extends FutureTask<T>
	{
		private Runnable remove_;


		Result(Callable<T> task)
		{
			super(task);
		}


		Result(Runnable task, T result)
		{
			super(task, result);
		}


		synchronized boolean onCancel(Runnable remove)
		{
			if (remove_ != null || isDone())
				return false;
			remove_ = remove;
			return true;
		}


		@Override
		protected void done()
		{
			Runnable remove;
			synchronized (this)
			{
				remove = remove_;
				remove_ = null; // a retained result must not retain the pool
			}
			if (remove != null && isCancelled())
				remove.run();
		}
	}
}
