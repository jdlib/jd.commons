# Elastic thread pools

A JDK `ThreadPoolExecutor` with an unbounded queue normally stops growing at its core size. Use `jd.commons.concurrent.ElasticExecutors` when you want to reuse idle workers, grow beyond the core size under load and queue excess tasks once all workers are busy.

```java
import jd.commons.concurrent.ElasticExecutors;
import jd.commons.concurrent.ElasticExecutorService;

try (ElasticExecutorService pool = ElasticExecutors.newElasticThreadPool(2, 8))
{
    for (Runnable job : jobs)
        pool.execute(job);
}
```

Workers start on demand. With eight long-running jobs, the pool can grow to eight workers. A ninth waits for the next available worker. After a minute of inactivity the pool shrinks back to two. Waiting tasks are taken in FIFO order.

## Prioritize waiting tasks

```java
import static jd.commons.concurrent.TaskPriority.*;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import jd.commons.concurrent.ElasticExecutors;
import jd.commons.concurrent.PriorityExecutorService;

try (PriorityExecutorService pool = ElasticExecutors.builder()
    .corePoolSize(2)
    .maximumPoolSize(8)
    .keepAliveTime(Duration.ofSeconds(30))
    .queueCapacity(500)
    .buildPriorityExecutor())
{
    pool.execute(LOW, rebuildIndex);
    pool.execute(refreshCache);
    pool.submit(HIGH, loadDocument);
    CompletableFuture.runAsync(cleanup, pool.withPriority(LOW));
}
```

For the default settings use `ElasticExecutors.newPriorityThreadPool(2, 8)`. The priority views share the pool and its queue. Ordinary submissions use `NORMAL`. Each worker takes the highest priority waiting task next, breaking ties by submission sequence. Priority cannot interrupt a running task or order tasks handed directly to new workers. Continuous high priority traffic can starve lower priority tasks.

## Capacity and lifecycle

* The builder defaults to zero core threads, a maximum equal to the available processor count, a one-minute idle timeout and the JDK default thread factory. Use `allowCoreThreadTimeout(true)` to let a pool with a positive core size shrink to zero.
* Both factories use an unbounded queue. Set a positive `queueCapacity` on the builder to limit waiting work. If the pool cannot start another worker and the queue is full, submission throws `RejectedExecutionException`. Submissions after shutdown also throw.
* Growth is best effort. A worker may retire while a task is being submitted. Avoid blocking on tasks that need a worker from the same pool.
* Cancelling a queued future returned by the pool's own `submit` methods releases its queue slot. Removal scans the queue, so cancelling a large backlog can take quadratic time. A running task counts as outstanding until it exits. Use `statistics()` for an approximate snapshot of the workers, backlog and task counts.
* Closing the pool stops submissions and waits for completion. Close it from outside the pool. For a bounded wait, use `shutdown()` and `awaitTermination` explicitly. `shutdownNow()` interrupts workers, returns waiting commands and cancels queued futures from the pool's `submit`, `invokeAll` and `invokeAny` methods. If all candidates fail or are cancelled, `invokeAny` throws `ExecutionException`. Tasks that ignore interruption can continue running.

### Worker startup failures

If the thread factory throws or a thread fails to start during submission, the submitter receives the failure unless a worker or `shutdownNow()` has already claimed the task. The pool treats a null thread as a `RejectedExecutionException`.

If the task was already claimed, submission returns normally, because throwing would report a task as rejected that runs anyway or that `shutdownNow()` returns.
The pool then logs the failure to `System.Logger` named `jd.commons.concurrent.WorkerPool`: an `Error` at level `ERROR`, any other exception at
`WARNING`.

As with `ThreadPoolExecutor`, a failed worker start can leave queued tasks waiting for a later submission to start a worker. This can also happen when a replacement worker fails to start. With queued work and no workers, orderly shutdown and `close()` can wait indefinitely. Use `shutdownNow()` to drain the queue in that case.

### Wrapped futures

`ExecutorCompletionService` submits a wrapper to the pool. Cancelling the future returned by the completion service leaves that wrapper in the queue. If `shutdownNow()` drains the wrapper, the future can remain pending indefinitely and the completion service receives no notification. Keep the returned futures so you can cancel them yourself, and use timed `poll` calls when immediate shutdown is possible.
