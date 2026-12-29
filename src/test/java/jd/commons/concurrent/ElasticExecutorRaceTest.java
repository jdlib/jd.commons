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


import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.logging.Filter;
import java.util.logging.Logger;
import jd.commons.concurrent.ElasticExecutorsTest.Gate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;


@Timeout(30)
class ElasticExecutorRaceTest
{
	@Test
	void workerStartFailsAfterQueueing() throws Exception
	{
		for (boolean claimed : new boolean[] {false, true})
		{
			RejectedExecutionException failure = new RejectedExecutionException("Simulated worker start failure");
			AtomicInteger calls = new AtomicInteger();
			try (Gate factory = new Gate(1))
			{
				WorkerPool pool = new WorkerPool(0, 2, Duration.ZERO, task -> {
					if (calls.incrementAndGet() == 1)
					{
						factory.run();
						if (claimed)
							throw failure;
						return null;
					}
					return new Thread(task);
				}, 1);
				Logger logger = Logger.getLogger(WorkerPool.class.getName());
				Filter previous = logger.getFilter();
				logger.setFilter(record -> record.getThrown() != failure && (previous == null || previous.isLoggable(record)));
				try
				{
					CountDownLatch ran = new CountDownLatch(1);
					WorkItem item = new WorkItem(ran::countDown, TaskPriority.NORMAL, 0, pool);
					FutureTask<Void> submitter = start(() -> pool.admit(item, 1));
					factory.awaitStarted();
					assertEquals(1, pool.statistics().queuedTasks());
					if (claimed)
					{
						pool.dispatch(TaskPriority.NORMAL, () -> {});
						assertTrue(ran.await(5, SECONDS));
					}
					factory.release();
					if (claimed)
						submitter.get(5, SECONDS);
					else
						assertInstanceOf(RejectedExecutionException.class,
							assertThrows(ExecutionException.class, () -> submitter.get(5, SECONDS)).getCause());
					pool.shutdown();
					assertTrue(pool.awaitTermination(5, SECONDS));
					assertEquals(claimed ? 0 : 1, pool.statistics().rejectedTasks());
					assertEquals(claimed ? 2 : 0, pool.statistics().completedTasks());
					assertEquals(0, pool.statistics().outstandingTasks());
				}
				finally
				{
					logger.setFilter(previous);
					factory.release();
					pool.shutdownNow();
				}
			}
		}
	}


	@Test
	void lastWorkerReservedByAnotherSubmission() throws Exception
	{
		try (Gate factory = new Gate(1);
			ElasticExecutorService pool = pauseSecondWorker(factory);
			Gate first = new Gate(1))
		{
			pool.execute(first);
			first.awaitStarted();
			// The JDK has reserved worker two but getPoolSize still reports one.
			FutureTask<Void> producer = start(() -> pool.execute(() -> {}));
			try
			{
				factory.awaitStarted();
				Future<Integer> queued = pool.submit(() -> 42);
				assertEquals(1, pool.statistics().queuedTasks());
				assertEquals(3, pool.statistics().outstandingTasks());
				assertThrows(RejectedExecutionException.class, () -> pool.execute(() -> {}));
				factory.release();
				producer.get(5, SECONDS);
				assertEquals(42, queued.get(5, SECONDS));
				first.release();
				pool.shutdown();
				assertTrue(pool.awaitTermination(5, SECONDS));
				assertEquals(0, pool.statistics().outstandingTasks());
				assertEquals(1, pool.statistics().rejectedTasks());
			}
			finally
			{
				factory.release();
			}
		}
	}


	@Test
	void shutdownDuringGrowth() throws Exception
	{
		for (boolean immediate : new boolean[] {false, true})
		{
			try (Gate factory = new Gate(1);
				ElasticExecutorService pool = pauseSecondWorker(factory);
				Gate first = new Gate(1))
			{
				pool.execute(first);
				first.awaitStarted();
				FutureTask<Void> producer = start(() -> pool.execute(() -> fail("must be rejected")));
				try
				{
					factory.awaitStarted();
					Future<Integer> waiting = pool.submit(() -> 123);
					if (immediate)
						assertEquals(List.of(waiting), pool.shutdownNow());
					else
						pool.shutdown();
					factory.release();
					first.release();
					assertInstanceOf(RejectedExecutionException.class,
						assertThrows(ExecutionException.class, () -> producer.get(5, SECONDS)).getCause());
					assertTrue(pool.awaitTermination(5, SECONDS));
					if (immediate)
						assertTrue(waiting.isCancelled());
					else
						assertEquals(123, waiting.get(5, SECONDS));
					assertEquals(0, pool.statistics().queuedTasks());
					assertEquals(0, pool.statistics().outstandingTasks());
					assertEquals(1, pool.statistics().rejectedTasks());
				}
				finally
				{
					factory.release();
				}
			}
		}
	}


	private static ElasticExecutorService pauseSecondWorker(Gate gate)
	{
		AtomicInteger calls = new AtomicInteger();
		ThreadFactory factory = task -> {
			if (calls.incrementAndGet() == 2)
				gate.run();
			return new Thread(task);
		};
		return ElasticExecutors.builder().corePoolSize(1).maximumPoolSize(2)
			.queueCapacity(1).threadFactory(factory).build();
	}


	@Test
	void concurrentSubmissionsExecuteEachTaskOnce() throws Exception
	{
		int producers = 12;
		int count = 500;
		AtomicIntegerArray runs = new AtomicIntegerArray(count * producers);
		try (PriorityExecutorService pool = ElasticExecutors.newPriorityThreadPool(2, 8))
		{
			List<FutureTask<Void>> threads = new ArrayList<>();
			try (Gate go = new Gate(producers))
			{
				for (int i = 0; i < producers; i++)
				{
					int offset = i * count;
					threads.add(start(() -> {
						go.run();
						for (int j = 0; j < count; j++)
						{
							int id = offset + j;
							pool.execute(TaskPriority.values()[id % 3], () -> runs.incrementAndGet(id));
						}
					}));
				}
				go.awaitStarted();
			}
			for (Future<?> thread : threads)
				thread.get(10, SECONDS);
			pool.shutdown();
			assertTrue(pool.awaitTermination(10, SECONDS));
			for (int i = 0; i < runs.length(); i++)
				assertEquals(1, runs.get(i));
			assertTrue(pool.statistics().largestPoolSize() <= 8);
			assertEquals(0, pool.statistics().outstandingTasks());
			assertEquals(0, pool.statistics().rejectedTasks());
			assertEquals(runs.length(), pool.statistics().completedTasks());
		}
	}


	@Test
	void orderlyShutdownCompletesEveryAcceptedFuture() throws Exception
	{
		for (int round = 0; round < 20; round++)
		{
			try (PriorityExecutorService pool = ElasticExecutors.newPriorityThreadPool(0, 3))
			{
				List<FutureTask<Void>> producers = new ArrayList<>();
				List<List<Future<Integer>>> accepted = new ArrayList<>();
				CountDownLatch ready = new CountDownLatch(4);
				for (int i = 0; i < 4; i++)
				{
					List<Future<Integer>> results = new ArrayList<>();
					accepted.add(results);
					producers.add(start(() -> {
						results.add(pool.submit(() -> 0));
						ready.countDown();
						for (int j = 1; j <= 100; j++)
						{
							int id = j;
							try
							{
								results.add(pool.submit(() -> id));
							}
							catch (RejectedExecutionException e)
							{
								assertTrue(pool.isShutdown());
								return;
							}
						}
					}));
				}
				assertTrue(ready.await(5, SECONDS));
				pool.shutdown();
				for (Future<?> producer : producers)
					producer.get(5, SECONDS);
				assertTrue(pool.awaitTermination(5, SECONDS));
				for (List<Future<Integer>> results : accepted)
					for (int i = 0; i < results.size(); i++)
						assertEquals(i, results.get(i).get(0, SECONDS));
				assertEquals(0, pool.statistics().queuedTasks());
				assertEquals(0, pool.statistics().outstandingTasks());
			}
		}
	}


	@Test
	void racingCancellationAndDrain() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1);
			Gate first = new Gate(1))
		{
			pool.execute(first);
			first.awaitStarted();
			List<Future<?>> futures = new ArrayList<>();
			for (int i = 0; i < 500; i++)
				futures.add(pool.submit(() -> fail("queued task ran")));
			CountDownLatch started = new CountDownLatch(1);
			FutureTask<Void> canceller = start(() -> {
				started.countDown();
				futures.forEach(f -> f.cancel(false));
			});
			assertTrue(started.await(5, SECONDS));
			pool.shutdownNow();
			canceller.get(5, SECONDS);
			assertTrue(pool.awaitTermination(5, SECONDS));
			assertTrue(futures.stream().allMatch(Future::isCancelled));
			assertEquals(0, pool.statistics().outstandingTasks());
		}
	}


	private static FutureTask<Void> start(Runnable task)
	{
		FutureTask<Void> result = new FutureTask<>(task, null);
		new Thread(result).start();
		return result;
	}
}
