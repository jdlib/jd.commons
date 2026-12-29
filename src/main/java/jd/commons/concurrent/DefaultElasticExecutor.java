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
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RunnableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import jd.commons.check.Check;


/**
 * Keeps the queue, rejection handler and mutable worker configuration out of the public API.
 */
class DefaultElasticExecutor extends AbstractExecutorService implements ElasticExecutorService
{
	private final WorkerPool workers_;


	DefaultElasticExecutor(WorkerPool workers)
	{
		workers_ = workers;
	}


	@Override
	public int getCorePoolSize()
	{
		return workers_.getCorePoolSize();
	}


	@Override
	public int getMaximumPoolSize()
	{
		return workers_.getMaximumPoolSize();
	}


	@Override
	public Duration getKeepAliveTime()
	{
		return workers_.keepAlive();
	}


	@Override
	public ExecutorStatistics statistics()
	{
		return workers_.statistics();
	}


	@Override
	public void execute(Runnable command)
	{
		dispatch(TaskPriority.NORMAL, command);
	}


	final void dispatch(TaskPriority priority, Runnable task)
	{
		workers_.dispatch(Check.notNull(priority, "priority"), Check.notNull(task, "task"));
	}


	@Override
	protected <T> RunnableFuture<T> newTaskFor(Callable<T> task)
	{
		return new WorkItem.Result<>(task);
	}


	@Override
	protected <T> RunnableFuture<T> newTaskFor(Runnable task, T result)
	{
		return new WorkItem.Result<>(task, result);
	}


	@Override
	public <T> T invokeAny(Collection<? extends Callable<T>> tasks) throws InterruptedException, ExecutionException
	{
		try
		{
			return firstSuccess(tasks, -1);
		}
		catch (TimeoutException impossible)
		{
			throw new AssertionError(impossible);
		}
	}


	@Override
	public <T> T invokeAny(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit)
		throws InterruptedException, ExecutionException, TimeoutException
	{
		return firstSuccess(tasks, Math.max(0, unit.toNanos(timeout)));
	}


	private <T> T firstSuccess(Collection<? extends Callable<T>> tasks, long timeoutNanos)
		throws InterruptedException, ExecutionException, TimeoutException
	{
		long start = System.nanoTime();
		Iterator<? extends Callable<T>> remaining = tasks.iterator();
		if (!remaining.hasNext())
			throw new IllegalArgumentException("Empty task collection");

		BlockingQueue<Future<T>> completed = new LinkedBlockingQueue<>();
		List<Future<T>> submitted = new ArrayList<>();
		int pending = 0;
		try
		{
			for (;;)
			{
				Future<T> next = completed.poll();
				if (next == null)
				{
					long left = timeoutNanos - (System.nanoTime() - start);
					if (timeoutNanos >= 0 && left <= 0)
						throw new TimeoutException();
					if (remaining.hasNext())
					{
						WorkItem.Result<T> result = WorkItem.completing(remaining.next(), completed);
						submitted.add(result);
						execute(result);
						pending++;
						continue;
					}
					next = timeoutNanos < 0 ? completed.take() : completed.poll(left, TimeUnit.NANOSECONDS);
					if (next == null)
						throw new TimeoutException();
				}
				pending--;
				try
				{
					return next.get();
				}
				catch (CancellationException | ExecutionException e)
				{
					if (pending == 0 && !remaining.hasNext())
						throw e instanceof ExecutionException ? (ExecutionException)e : new ExecutionException(e);
				}
			}
		}
		finally
		{
			for (Future<T> task : submitted)
				task.cancel(true);
		}
	}


	@Override
	public void shutdown()
	{
		workers_.shutdown();
	}


	@Override
	public List<Runnable> shutdownNow()
	{
		return workers_.shutdownNow();
	}


	@Override
	public boolean isShutdown()
	{
		return workers_.isShutdown();
	}


	@Override
	public boolean isTerminated()
	{
		return workers_.isTerminated();
	}


	@Override
	public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException
	{
		return workers_.awaitTermination(timeout, unit);
	}


	@Override
	public String toString()
	{
		String state = isTerminated() ? "Terminated" : isShutdown() ? "Shutting down" : "Running";
		return getClass().getSimpleName() + "[" + state + ", " + statistics() + "]";
	}


	@Override
	public void close()
	{
		shutdown();
		boolean interrupted = false;
		while (!isTerminated())
		{
			try
			{
				awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
			}
			catch (InterruptedException e)
			{
				if (!interrupted)
				{
					interrupted = true;
					shutdownNow();
				}
			}
		}
		if (interrupted)
			Thread.currentThread().interrupt();
	}


	static final class Priority extends DefaultElasticExecutor implements PriorityExecutorService
	{
		Priority(WorkerPool workers)
		{
			super(workers);
		}


		@Override
		public void execute(TaskPriority priority, Runnable task)
		{
			dispatch(priority, task);
		}


		@Override
		public Executor withPriority(TaskPriority priority)
		{
			Check.notNull(priority, "priority");
			return task -> execute(priority, task);
		}


		@Override
		public Future<?> submit(TaskPriority priority, Runnable task)
		{
			return submit(priority, task, null);
		}


		@Override
		public <T> Future<T> submit(TaskPriority priority, Runnable task, T result)
		{
			RunnableFuture<T> future = newTaskFor(task, result);
			execute(priority, future);
			return future;
		}


		@Override
		public <T> Future<T> submit(TaskPriority priority, Callable<T> task)
		{
			RunnableFuture<T> future = newTaskFor(task);
			execute(priority, future);
			return future;
		}
	}
}
