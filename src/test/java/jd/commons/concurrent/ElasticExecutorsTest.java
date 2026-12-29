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


import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.MINUTES;
import static java.util.concurrent.TimeUnit.SECONDS;
import static jd.commons.concurrent.TaskPriority.*;
import static org.junit.jupiter.api.Assertions.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;


@Timeout(30)
class ElasticExecutorsTest
{
	@Test
	void builder()
	{
		ElasticExecutorBuilder builder = ElasticExecutors.builder();
		try (ElasticExecutorService first = builder.build();
			PriorityExecutorService second = builder.maximumPoolSize(6).corePoolSize(2)
				.keepAliveTime(Duration.ofSeconds(Long.MAX_VALUE)).buildPriorityExecutor())
		{
			assertFalse(first instanceof PriorityExecutorService);
			assertEquals(0, first.getCorePoolSize());
			assertEquals(Runtime.getRuntime().availableProcessors(), first.getMaximumPoolSize());
			assertEquals(Duration.ofMinutes(1), first.getKeepAliveTime());
			assertEquals(2, second.getCorePoolSize());
			assertEquals(6, second.getMaximumPoolSize());
			assertEquals(Duration.ofSeconds(Long.MAX_VALUE), second.getKeepAliveTime());
			assertFalse(first.isShutdown());
		}
		assertThrows(IllegalArgumentException.class, () -> builder.corePoolSize(-1));
		assertThrows(IllegalArgumentException.class, () -> builder.maximumPoolSize(0));
		assertThrows(IllegalArgumentException.class, () -> builder.queueCapacity(0));
		assertThrows(IllegalArgumentException.class, () -> builder.keepAliveTime(Duration.ofSeconds(-1)));
		assertThrows(IllegalArgumentException.class, () -> builder.threadFactory(null));
		assertThrows(IllegalArgumentException.class, () -> builder.keepAliveTime(null));
		assertThrows(IllegalArgumentException.class, () -> builder.corePoolSize(7).build());
		assertThrows(IllegalArgumentException.class, () -> builder.corePoolSize(2).allowCoreThreadTimeout(true)
			.keepAliveTime(Duration.ZERO).build());
	}


	@Test
	void diagnosticsShowStateAndCounts() throws Exception
	{
		ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1);
		try (pool; Gate gate = new Gate(1))
		{
			pool.execute(gate);
			gate.awaitStarted();
			pool.execute(() -> {});
			assertTrue(pool.toString().contains("Running"));
			assertTrue(pool.statistics().toString().contains("queuedTasks=1"));
			pool.shutdown();
			assertTrue(pool.toString().contains("Shutting down"));
		}
		assertTrue(pool.toString().contains("Terminated"));
		assertTrue(pool.toString().contains("completedTasks=2"));
	}


	@Test
	void growReuseAndShrink() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.builder().corePoolSize(1).maximumPoolSize(3)
			.keepAliveTime(Duration.ofMillis(200)).build())
		{
			assertEquals(0, pool.statistics().poolSize());
			Thread first = pool.submit(Thread::currentThread).get(5, SECONDS);
			eventually(() -> pool.statistics().outstandingTasks() == 0);
			assertSame(first, pool.submit(Thread::currentThread).get(5, SECONDS));
			eventually(() -> pool.statistics().outstandingTasks() == 0);
			assertEquals(1, pool.statistics().largestPoolSize());

			try (Gate gate = new Gate(3))
			{
				for (int i = 0; i < 4; i++)
					pool.execute(gate);
				gate.awaitStarted();
				ExecutorStatistics snapshot = pool.statistics();
				assertEquals(3, snapshot.poolSize());
				assertEquals(3, snapshot.activeThreads());
				assertEquals(1, snapshot.queuedTasks());
				assertEquals(4, snapshot.outstandingTasks());
				assertEquals(2, snapshot.completedTasks());
			}
			eventually(() -> pool.statistics().poolSize() == 1);
			assertEquals(6, pool.statistics().completedTasks());
			assertEquals(3, pool.statistics().largestPoolSize());
		}
	}


	@Test
	void coreTimeoutAndRestart() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.builder().maximumPoolSize(1).corePoolSize(1)
			.allowCoreThreadTimeout(true).keepAliveTime(Duration.ofMillis(10)).build())
		{
			Thread first = pool.submit(Thread::currentThread).get(5, SECONDS);
			eventually(() -> pool.statistics().poolSize() == 0);
			assertNotSame(first, pool.submit(Thread::currentThread).get(5, SECONDS));
		}
	}


	@Test
	void fifoAndClose() throws Exception
	{
		ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(0, 1);
		List<Integer> order = new ArrayList<>();
		try (pool; Gate gate = new Gate(1))
		{
			pool.execute(gate);
			gate.awaitStarted();
			for (int i = 0; i < 2000; i++)
			{
				int sequence = i;
				pool.execute(() -> order.add(sequence));
			}
			assertEquals(2000, pool.statistics().queuedTasks());
		}
		assertTrue(pool.isTerminated());
		assertEquals(0, pool.statistics().outstandingTasks());
		assertEquals(2000, order.size());
		for (int i = 0; i < order.size(); i++)
			assertEquals(i, order.get(i));
	}


	@Test
	void priorityAndStandardSubmissionPaths() throws Exception
	{
		List<String> order = new ArrayList<>();
		try (PriorityExecutorService pool = ElasticExecutors.newPriorityThreadPool(1, 1))
		{
			Future<?> high;
			Future<Integer> normal;
			Future<Integer> low;
			CompletableFuture<Void> async;
			ExecutorCompletionService<Integer> completion = new ExecutorCompletionService<>(pool);
			try (Gate gate = new Gate(1))
			{
				pool.execute(LOW, gate);
				gate.awaitStarted();
				pool.execute(LOW, () -> order.add("low1"));
				pool.execute(() -> order.add("normal1"));
				high = pool.submit(HIGH, () -> { order.add("high1"); });
				normal = completion.submit(() -> order.add("normal2"), 2);
				low = pool.submit(LOW, () -> order.add("low2"), 3);
				async = CompletableFuture.runAsync(() -> order.add("high2"), pool.withPriority(HIGH));
				pool.submit(NORMAL, () -> order.add("normal3"));
				assertEquals(7, pool.statistics().queuedTasks());
				assertTrue(order.isEmpty());
			}
			assertNull(high.get(5, SECONDS));
			assertNull(async.get(5, SECONDS));
			assertSame(normal, completion.poll(5, SECONDS));
			assertEquals(2, normal.get());
			assertEquals(3, low.get(5, SECONDS));
			assertEquals(List.of("high1", "high2", "normal1", "normal2", "normal3", "low1", "low2"), order);
			assertThrows(IllegalArgumentException.class, () -> pool.withPriority(null));
			assertThrows(IllegalArgumentException.class, () -> pool.execute(null));
			assertThrows(IllegalArgumentException.class, () -> pool.execute(null, () -> {}));
		}
	}


	@Test
	void bulkOperationsAndFailures() throws Exception
	{
		AtomicReference<Throwable> uncaught = new AtomicReference<>();
		CountDownLatch caught = new CountDownLatch(1);
		ThreadFactory factory = task -> {
			Thread t = new Thread(task, "custom-worker");
			t.setUncaughtExceptionHandler((thread, error) -> {
				uncaught.set(error);
				caught.countDown();
			});
			return t;
		};
		try (PriorityExecutorService pool = ElasticExecutors.builder().threadFactory(factory)
			.maximumPoolSize(2).buildPriorityExecutor())
		{
			List<Callable<Integer>> tasks = List.of(() -> 1, () -> 2);
			assertEquals(2, pool.invokeAll(tasks).get(1).get());
			assertTrue(List.of(1, 2).contains(pool.invokeAny(tasks)));
			assertEquals("custom-worker", pool.submit(() -> Thread.currentThread().getName()).get());
			AssertionError error = new AssertionError();
			Future<?> failed = pool.submit(HIGH, () -> { throw error; });
			assertSame(error, assertThrows(ExecutionException.class, failed::get).getCause());
			pool.execute(() -> { throw error; });
			assertTrue(caught.await(5, SECONDS));
			assertSame(error, uncaught.get());
			pool.shutdown();
			assertTrue(pool.awaitTermination(5, SECONDS));
			assertEquals(0, pool.statistics().outstandingTasks());
		}
	}


	@Test
	void invokeAnyWakesOnImmediateShutdown() throws Exception
	{
		for (boolean timed : new boolean[] {false, true})
		{
			try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1); Gate gate = new Gate(1))
			{
				pool.execute(gate);
				gate.awaitStarted();
				List<Callable<Integer>> tasks = List.of(() -> 1, () -> 2);
				FutureTask<Integer> caller = new FutureTask<>(() ->
					timed ? pool.invokeAny(tasks, 1, MINUTES) : pool.invokeAny(tasks));
				new Thread(caller).start();
				try
				{
					eventually(() -> pool.statistics().queuedTasks() == 2);
					assertEquals(2, pool.shutdownNow().size());
					ExecutionException failure = assertThrows(ExecutionException.class, () -> caller.get(5, SECONDS));
					assertInstanceOf(CancellationException.class,
						assertInstanceOf(ExecutionException.class, failure.getCause()).getCause());
					assertTrue(pool.awaitTermination(5, SECONDS));
					assertEquals(0, pool.statistics().outstandingTasks());
				}
				finally
				{
					caller.cancel(true);
				}
			}
		}
	}


	@Test
	void invokeAnyReleasesQueueOnTimeoutAndRejection() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.builder().maximumPoolSize(1).queueCapacity(1).build();
			Gate gate = new Gate(1))
		{
			pool.execute(gate);
			gate.awaitStarted();
			assertThrows(TimeoutException.class,
				() -> pool.invokeAny(List.of(() -> 1), 50, MILLISECONDS));
			assertEquals(0, pool.statistics().queuedTasks());
			assertThrows(RejectedExecutionException.class, () -> pool.invokeAny(List.of(() -> 1, () -> 2)));
			assertEquals(0, pool.statistics().queuedTasks());
			assertEquals(1, pool.statistics().outstandingTasks());
		}
	}


	@Test
	void invokeAnyReturnsFirstSuccess() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1))
		{
			Exception failure = new Exception();
			Callable<Integer> bad = () -> { throw failure; };
			assertThrows(IllegalArgumentException.class, () -> pool.invokeAny(List.of()));
			assertThrows(TimeoutException.class, () -> pool.invokeAny(List.of(bad), -1, SECONDS));
			assertSame(failure, assertThrows(ExecutionException.class,
				() -> pool.invokeAny(List.of(bad, bad))).getCause());
			assertEquals(42, pool.invokeAny(List.of(bad, () -> 42), 5, SECONDS));
		}
	}


	@Test
	void invokeAnyInterruptsRunningLoser() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(2, 2))
		{
			CountDownLatch started = new CountDownLatch(1);
			CountDownLatch interrupted = new CountDownLatch(1);
			Callable<Integer> slow = () -> {
				started.countDown();
				try
				{
					new CountDownLatch(1).await(10, SECONDS);
					return 0;
				}
				catch (InterruptedException e)
				{
					interrupted.countDown();
					throw e;
				}
			};
			Callable<Integer> fast = () -> {
				assertTrue(started.await(5, SECONDS));
				return 42;
			};
			assertEquals(42, pool.invokeAny(List.of(slow, fast)));
			assertTrue(interrupted.await(5, SECONDS));
		}
	}


	@Test
	void completionServiceOwnsWrappedFutures() throws Exception
	{
		// Record the wrapper limitation documented on ElasticExecutorService.
		try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1); Gate gate = new Gate(1))
		{
			pool.execute(gate);
			gate.awaitStarted();
			ExecutorCompletionService<Integer> service = new ExecutorCompletionService<>(pool);
			assertTrue(service.submit(() -> 1).cancel(false));
			assertEquals(1, pool.statistics().queuedTasks());
			Future<Integer> pending = service.submit(() -> 2);
			assertEquals(2, pool.shutdownNow().size());
			assertFalse(pending.isDone());
			assertTrue(pending.cancel(false));
			assertNull(service.poll());
		}
	}


	@Test
	void boundedQueueAndCancellation() throws Exception
	{
		try (PriorityExecutorService pool = ElasticExecutors.builder().corePoolSize(1)
			.maximumPoolSize(1).queueCapacity(2).buildPriorityExecutor(); Gate gate = new Gate(1))
		{
			Future<?> running = pool.submit(gate);
			gate.awaitStarted();
			assertTrue(running.cancel(false));
			assertEquals(1, pool.statistics().outstandingTasks());

			Runnable same = () -> {};
			Future<?> first = pool.submit(same);
			Future<?> second = pool.submit(same);
			assertThrows(RejectedExecutionException.class, () -> pool.submit(HIGH, same));
			assertTrue(second.cancel(true));
			assertEquals(1, pool.statistics().queuedTasks());
			assertEquals(2, pool.statistics().outstandingTasks());
			assertFalse(first.isCancelled());
			Future<Integer> replacement = pool.submit(HIGH, () -> 42);
			gate.release();
			assertEquals(42, replacement.get(5, SECONDS));
			assertNull(first.get(5, SECONDS));
			pool.shutdown();
			assertThrows(RejectedExecutionException.class, () -> pool.execute(same));
			assertTrue(pool.awaitTermination(5, SECONDS));
			assertEquals(2, pool.statistics().rejectedTasks());
			assertEquals(0, pool.statistics().outstandingTasks());
		}
	}


	@Test
	void immediateShutdownReturnsCommandsAndCancelsQueuedFutures() throws Exception
	{
		try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1); Gate gate = new Gate(1))
		{
			pool.execute(gate);
			gate.awaitStarted();
			Runnable command = () -> fail("should not run");
			pool.execute(command);
			Future<?> future = pool.submit(command);
			assertEquals(List.of(command, future), pool.shutdownNow());
			assertTrue(future.isCancelled());
			assertTrue(pool.awaitTermination(5, SECONDS));
			assertEquals(0, pool.statistics().outstandingTasks());
			assertTrue(pool.shutdownNow().isEmpty());
		}
	}


	@Test
	void drainingResubmittedFutureDoesNotCancelOriginal() throws Exception
	{
		try (ElasticExecutorService owner = ElasticExecutors.newElasticThreadPool(1, 1);
			ElasticExecutorService other = ElasticExecutors.newElasticThreadPool(1, 1);
			Gate gate = new Gate(2))
		{
			owner.execute(gate);
			other.execute(gate);
			gate.awaitStarted();
			Future<Integer> future = owner.submit(() -> 42);
			other.execute((Runnable)future);
			assertEquals(List.of(future), other.shutdownNow());
			assertFalse(future.isCancelled());
			gate.release();
			assertEquals(42, future.get(5, SECONDS));
			owner.execute((Runnable)future);
		}
	}


	@Test
	void interruptedCloseRestoresInterruptFlag() throws Exception
	{
		ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(1, 1);
		try (pool; Gate gate = new Gate(1))
		{
			pool.execute(gate);
			gate.awaitStarted();
			Thread.currentThread().interrupt();
			pool.close();
			assertTrue(Thread.interrupted());
			assertTrue(pool.isTerminated());
		}
		finally
		{
			Thread.interrupted();
		}
	}


	@Test
	void failedWorkerCreation()
	{
		AtomicInteger calls = new AtomicInteger();
		try (ElasticExecutorService pool = ElasticExecutors.builder().threadFactory(task -> {
			switch (calls.incrementAndGet())
			{
				case 1: return null;
				case 2: throw new RejectedExecutionException();
				case 3: throw new AssertionError();
				default: return new Thread(task);
			}
		}).build())
		{
			Runnable task = () -> {};
			assertThrows(RejectedExecutionException.class, () -> pool.execute(task));
			assertThrows(RejectedExecutionException.class, () -> pool.execute(task));
			assertThrows(AssertionError.class, () -> pool.execute(task));
			assertEquals(3, pool.statistics().rejectedTasks());
			assertEquals(0, pool.statistics().outstandingTasks());
			assertEquals(0, pool.statistics().queuedTasks());
			pool.execute(task);
		}
	}


	private static void eventually(BooleanSupplier condition) throws Exception
	{
		long start = System.nanoTime();
		while (!condition.getAsBoolean())
		{
			assertTrue(System.nanoTime() - start < SECONDS.toNanos(5));
			Thread.sleep(5);
		}
	}


	static final class Gate implements Runnable, AutoCloseable
	{
		private final CountDownLatch started_;
		private final CountDownLatch release_ = new CountDownLatch(1);


		Gate(int workers)
		{
			started_ = new CountDownLatch(workers);
		}


		@Override
		public void run()
		{
			started_.countDown();
			try
			{
				assertTrue(release_.await(10, SECONDS));
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
			}
		}


		void awaitStarted() throws InterruptedException
		{
			assertTrue(started_.await(5, SECONDS));
		}


		void release()
		{
			release_.countDown();
		}


		@Override
		public void close()
		{
			release();
		}
	}
}
