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
package jd.commons.process;


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import jd.commons.io.FilePath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;


// the tests mostly wait for child processes: run them concurrently
@Execution(ExecutionMode.CONCURRENT)
public class ProcessRunnerTest
{
	private static ProcessRunner child(String... args)
	{
		List<String> cmd = new ArrayList<>(List.of(ProcessRunnerChild.java(), "-cp", System.getProperty("java.class.path"),
			ProcessRunnerChild.class.getName()));
		cmd.addAll(List.of(args));
		return ProcessRunner.of(cmd).timeout(Duration.ofSeconds(60));
	}


	private static ProcessRunner.TimeoutException expectTimeout(ProcessRunner runner) throws IOException
	{
		try
		{
			runner.run();
		}
		catch (ProcessRunner.TimeoutException e)
		{
			return e;
		}
		fail("no timeout");
		return null;
	}


	private static long secondsSince(long start)
	{
		return Duration.ofNanos(System.nanoTime() - start).getSeconds();
	}


	@Test
	public void testOutputAndExitCode() throws Exception
	{
		// a huge timeout must not overflow
		ProcessRunner.Result r = child("hello", "3").timeout(Duration.ofSeconds(Long.MAX_VALUE)).run();
		expectEqual(3, r.exitCode());
		expectEqual("out", r.stdout().asUtf8().read().all());
		expectEqual("err", r.stderr().asUtf8().read().all());
		// repeatable
		expectEqual("out", r.stdout().asUtf8().read().all());

		expectError(() -> r.checkExit())
			.isA(ProcessRunner.ExitException.class)
			.message("java exited with 3");
		try
		{
			r.checkExit();
		}
		catch (ProcessRunner.ExitException e)
		{
			expectSame(r, e.getResult());
		}
		expectSame(r, r.checkExit(0, 3));
	}


	@Test
	public void testInput() throws Exception
	{
		byte[] input = new byte[300_000];
		for (int i = 0; i < input.length; i++)
			input[i] = (byte)i;
		expectThat(child("echo").input(input).run().checkExit().stdout().read().all()).equal(input);
		// without input stdin is closed: see testInheritOutput
	}


	@Test
	public void testBigOutputOnBothStreams() throws Exception
	{
		ProcessRunner.Result r = child("big", "2048").run().checkExit();
		expectEqual(2048 * 1024, r.stdout().read().all().length);
		expectEqual(2048 * 1024, r.stderr().read().all().length);
	}


	@Test
	public void testEnvAndDir() throws Exception
	{
		FilePath dir = FilePath.tempDir();
		List<String> info = child("info", "JD_TEST", "JD_TEST_REMOVED")
			.env("JD_TEST", "v")
			.env("JD_TEST_REMOVED", "v")
			.env("JD_TEST_REMOVED", null)
			.dir(dir)
			.run().checkExit().stdout().asUtf8().read().lines().toList();
		expectEqual(dir.toRealPath().toString(), FilePath.of(info.get(0)).toRealPath().toString());
		expectEqual("v", info.get(1));
		expectEqual("null", info.get(2));
	}


	@Test
	public void testTimeout() throws Exception
	{
		// the child prints "started" and sleeps. The output written before the timeout is kept,
		// but the child JVM must start first: retry with a longer timeout if the machine was slower
		for (long millis = 200; ; millis *= 4)
		{
			Duration timeout = Duration.ofMillis(millis);
			long start = System.nanoTime();
			ProcessRunner.TimeoutException e = expectTimeout(child("printsleep", "30000").timeout(timeout));
			expectEqual("java timed out after " + timeout, e.getMessage());
			expectFalse(Thread.currentThread().isInterrupted());
			expectTrue(secondsSince(start) < 15 + millis / 1000);

			String out = e.getStdout().asUtf8().read().all();
			if (!out.isEmpty() || millis > 10_000)
			{
				expectEqual("started", out);
				expectEqual(0, e.getStderr().read().all().length);
				return;
			}
		}
	}


	@Test
	public void testGrandchildHoldsOutput() throws Exception
	{
		// the child prints the pid of the grandchild and ends at once, but the grandchild keeps stdout open.
		// Two JMS must start before the pid is printed: retry with a longer timeout if the machine was slower
		for (long millis = 200; ; millis *= 4)
		{
			long start = System.nanoTime();
			ProcessRunner.TimeoutException e = expectTimeout(child("spawn", "30000").timeout(Duration.ofMillis(millis)));
			expectTrue(secondsSince(start) < 15 + millis/1000);

			String pid = e.getStdout().asUtf8().read().all();
			if (pid.isEmpty() && millis < 10_000)
				continue;

			Optional<ProcessHandle> grandchild = ProcessHandle.of(Long.parseLong(pid));
			try
			{
				if (System.getProperty("os.name").startsWith("Windows"))
				{
					// on Windows the grandchild is found and destroyed
					if (grandchild.isPresent())
						grandchild.get().onExit().get(10, TimeUnit.SECONDS);
					expectFalse(grandchild.map(ProcessHandle::isAlive).orElse(false));
				}
				// on Linux and macOS the grandchild is re-parented and left running, as documented
			}
			finally
			{
				grandchild.ifPresent(ProcessHandle::destroyForcibly);
			}
			return;
		}
	}


	@Test
	public void testInterrupt() throws Exception
	{
		AtomicReference<Throwable> error = new AtomicReference<>();
		AtomicReference<Boolean> flag = new AtomicReference<>();
		Thread t = new Thread(() -> {
			try
			{
				child("sleep", "30000").run();
			}
			catch (Throwable e)
			{
				error.set(e);
				flag.set(Thread.currentThread().isInterrupted());
			}
		});
		t.start();
		t.interrupt();
		t.join(15_000);
		expectFalse(t.isAlive());
		expectThat(error.get()).isA(InterruptedIOException.class);
		expectFalse(error.get() instanceof ProcessRunner.TimeoutException);
		expectEqual("java interrupted", error.get().getMessage());
		expectTrue(flag.get());
	}


	@Test
	public void testInheritOutput() throws Exception
	{
		// the child prints "ok" to the stdout of this process, not into the result.
		// stdin is still fed or closed: the child exits with 0 only if it reads "abc"
		ProcessRunner.Result r = child("expect", "abc").inheritOutput().input("abc".getBytes(UTF_8)).run();
		expectEqual(0, r.exitCode());
		expectEqual(0, r.stdout().read().all().length);

		// without input stdin is closed: the child reads EOF instead of waiting
		expectEqual(1, child("expect", "abc").inheritOutput().run().exitCode());
	}


	@Test
	public void testMergeStderrAndMaxOutput() throws Exception
	{
		// merged output exactly at the limit
		ProcessRunner.Result r = child("hello", "0").mergeStderr().maxOutput(6).run().checkExit();
		String out = r.stdout().asUtf8().read().all();
		expectTrue(out.equals("outerr") || out.equals("errout"));
		expectEqual(0, r.stderr().read().all().length);

		expectError(() -> child("hello", "0").mergeStderr().maxOutput(5).run())
			.isA(IOException.class)
			.message("stdout of java exceeds the limit of 5 bytes");

		long start = System.nanoTime();
		expectError(() -> child("big", "100000").mergeStderr().maxOutput(1 << 20).run())
			.isA(IOException.class)
			.message("stdout of java exceeds the limit of 1048576 bytes");
		expectTrue(secondsSince(start) < 15);

		expectError(() -> ProcessRunner.of("a").maxOutput(0)).isA(IllegalArgumentException.class);
	}


	@Test
	public void testDrainFailure() throws Exception
	{
		AtomicInteger failures = new AtomicInteger();

		// an Error must not lead to truncated output
		ProcessRunner.Drain oom = new ProcessRunner.Drain(failingStream(new OutOfMemoryError("test")), "stdout of x", Long.MAX_VALUE, failures::incrementAndGet);
		expectTrue(ProcessRunner.Drain.join(oom, ProcessRunner.Deadline.NONE));
		try
		{
			ProcessRunner.Drain.result(oom);
			fail("no error");
		}
		catch (OutOfMemoryError e)
		{
			expectEqual("test", e.getMessage());
		}

		ProcessRunner.Drain rt = new ProcessRunner.Drain(failingStream(new IllegalStateException("test")), "stdout of x", Long.MAX_VALUE, failures::incrementAndGet);
		expectTrue(ProcessRunner.Drain.join(rt, ProcessRunner.Deadline.NONE));
		expectError(() -> ProcessRunner.Drain.result(rt))
			.isA(IOException.class)
			.message("stdout of x could not be read")
			.cause().isA(IllegalStateException.class);

		// onFailure destroys the program
		expectEqual(2, failures.get());
	}


	private static InputStream failingStream(Throwable error)
	{
		return new InputStream()
		{
			@Override
			public int read()
			{
				if (error instanceof Error)
					throw (Error)error;
				throw (RuntimeException)error;
			}
		};
	}


	@Test
	public void testArgs()
	{
		expectError(() -> ProcessRunner.of()).isA(IllegalArgumentException.class);
		expectError(() -> ProcessRunner.of("a", null)).isA(IllegalArgumentException.class);
		expectError(() -> ProcessRunner.of("a").timeout(Duration.ZERO)).isA(IllegalArgumentException.class);
		expectEqual("ProcessRunner[git, 1 args]", ProcessRunner.of("/usr/bin/git", "status").toString());
	}
}
