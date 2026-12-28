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


import static jd.commons.io.fluent.FluentIO.Bytes;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.check.PathLike;
import jd.commons.io.fluent.ByteSource;


/**
 * ProcessRunner runs an external program, waits for it to end and returns its exit code
 * and output. It takes care of the pitfalls of {@link ProcessBuilder}:
 * <ul>
 * <li>stdout and stderr are read concurrently, so the program can't block on a full pipe
 * <li>stdin is closed right after start (or fed from another thread), so the program can't wait for input forever
 * <li>an optional {@link #timeout(Duration) timeout} ends the program
 * <li>if the calling thread is interrupted, the program is ended and the interrupt flag is kept
 * <li>an optional {@link #maxOutput(long) limit} protects against unexpectedly large output
 * </ul>
 * Example:
 * <pre>{@code
 * String status = ProcessRunner.of("git", "status", "--short").dir(repo).timeout(Duration.ofSeconds(30))
 *     .run().checkExit().stdout().asUtf8().read().all();
 * }</pre>
 * A ProcessRunner is immutable: every setter returns a new object, and one runner can be run
 * repeatedly and from several threads.
 * <p>
 * Output is collected in memory. For large output, use {@link #maxOutput(long)} or {@link #inheritOutput()}.
 * The charset of the output depends on the program; on Windows console programs often use
 * the OEM code page instead of UTF-8.
 * <p>
 * Descendants: {@link #run()} waits until the program has ended <em>and</em> its stdout and stderr
 * are closed. A descendant of the program (for example a daemon it starts) inherits these
 * pipes and can keep them open after the program has ended. Use a timeout for programs that may do that.
 * When the program is destroyed (timeout, interrupt, output limit), its descendants are destroyed too.
 * But descendants that are still running after the program itself has ended can only be found
 * on Windows: on Linux and macOS they are re-parented and left running.
 * <p>
 * Exception messages name only the program (the file name of the first command element),
 * not its arguments or output, since these may contain secrets or personal data.
 */
public class ProcessRunner
{
	private static final byte[] EMPTY = new byte[0];
	private static final Duration GRACE = Duration.ofSeconds(1);
	private final List<String> command_;
	private final File dir_;
	private final Map<String,String> env_;
	private final Duration timeout_;
	private final byte[] input_;
	private final boolean mergeStderr_;
	private final boolean inheritOutput_;
	private final long maxOutput_;


	/**
	 * Creates a ProcessRunner for a command.
	 * @param command the program and its arguments, not empty, no null elements
	 * @return the runner
	 */
	public static ProcessRunner of(String... command)
	{
		Check.notNull(command, "command");
		return of(Arrays.asList(command));
	}


	/**
	 * Creates a ProcessRunner for a command.
	 * @param command the program and its arguments, not empty, no null elements
	 * @return the runner
	 */
	public static ProcessRunner of(List<String> command)
	{
		Check.elems(command, "command").notEmpty().noneNull();
		return new ProcessRunner(List.copyOf(command), null, Collections.emptyMap(), null, null, false, false, Long.MAX_VALUE);
	}


	private ProcessRunner(List<String> command, File dir, Map<String,String> env, Duration timeout,
		byte[] input, boolean mergeStderr, boolean inheritOutput, long maxOutput)
	{
		command_ 		= command;
		dir_			= dir;
		env_			= env;
		timeout_		= timeout;
		input_			= input;
		mergeStderr_	= mergeStderr;
		inheritOutput_	= inheritOutput;
		maxOutput_		= maxOutput;
	}


	/**
	 * Returns a runner which runs the program in the given working directory.
	 * By default the program runs in the working directory of the current process.
	 * @param dir the directory, not null
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner dir(File dir)
	{
		Check.file(dir, "dir").isDir();
		return new ProcessRunner(command_, dir, env_, timeout_, input_, mergeStderr_, inheritOutput_, maxOutput_);
	}


	/**
	 * Returns a runner which runs the program in the given working directory.
	 * By default the program runs in the working directory of the current process.
	 * @param dir the directory, not null
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner dir(Path dir)
	{
		return dir(Check.notNull(dir, "dir").toFile());
	}


	/**
	 * Returns a runner which runs the program in the given working directory.
	 * By default the program runs in the working directory of the current process.
	 * @param dir the directory, not null
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner dir(PathLike dir)
	{
		Check.notNull(dir, "dir");
		return dir(dir.toNioPath());
	}


	/**
	 * Returns a runner which sets an environment variable for the program.
	 * The program inherits the environment of the current process, modified by all env calls.
	 * @param name the variable name, not null
	 * @param value the value, or null to remove the variable
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner env(String name, String value)
	{
		Check.notNull(name, "name");
		Map<String,String> env = env_ != null ? new LinkedHashMap<>(env_) : new LinkedHashMap<>();
		env.put(name, value);
		return new ProcessRunner(command_, dir_, Collections.unmodifiableMap(env), timeout_, input_, mergeStderr_, inheritOutput_, maxOutput_);
	}


	/**
	 * Returns a runner with a timeout. If the program has not ended and closed its output
	 * when the timeout expires, the program and its descendants are destroyed
	 * and {@link #run()} throws a {@link TimeoutException}, which contains the output read so far.
	 * By default there is no timeout. Timeouts longer than about 70 years are treated as 70 years.
	 * @param timeout the timeout, positive
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner timeout(Duration timeout)
	{
		Check.notNull(timeout, "timeout");
		Check.isFalse(timeout.isNegative() || timeout.isZero(), "timeout <= 0");
		return new ProcessRunner(command_, dir_, env_, timeout, input_, mergeStderr_, inheritOutput_, maxOutput_);
	}


	/**
	 * Returns a runner which feeds the given bytes to the stdin of the program.
	 * By default stdin is closed right after start, so the program reads end-of-file.
	 * @param input the input, not null
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner input(byte[] input)
	{
		Check.notNull(input, "input");
		return new ProcessRunner(command_, dir_, env_, timeout_, input.clone(), mergeStderr_, inheritOutput_, maxOutput_);
	}


	/**
	 * Returns a runner which feeds the content of the source to the stdin of the program.
	 * The source is read completely when this method is called.
	 * @param input the input, not null
	 * @return a new runner
	 * @throws IOException if the source can't be read
	 */
	@CheckReturnValue
	public ProcessRunner input(ByteSource input) throws IOException
	{
		Check.notNull(input, "input");
		return input(input.read().all());
	}


	/**
	 * Returns a runner which merges stderr into stdout, so that {@link Result#stdout()} contains both
	 * and {@link Result#stderr()} is empty.
	 * @return a new runner
	 * @see ProcessBuilder#redirectErrorStream(boolean)
	 */
	@CheckReturnValue
	public ProcessRunner mergeStderr()
	{
		return new ProcessRunner(command_, dir_, env_, timeout_, input_, true, inheritOutput_, maxOutput_);
	}


	/**
	 * Returns a runner whose program writes to the stdout and stderr of the current process.
	 * {@link Result#stdout()} and {@link Result#stderr()} are then empty, and {@link #maxOutput(long)}
	 * does not apply. stdin is handled as without this option: it is closed or receives the
	 * {@link #input(byte[]) input}.
	 * @return a new runner
	 * @see Redirect#INHERIT
	 */
	@CheckReturnValue
	public ProcessRunner inheritOutput()
	{
		return new ProcessRunner(command_, dir_, env_, timeout_, input_, mergeStderr_, true, maxOutput_);
	}


	/**
	 * Returns a runner which limits the output that is collected. If the program writes more
	 * than the given number of bytes to stdout or to stderr, the program and its descendants are
	 * destroyed and {@link #run()} throws an IOException. By default there is no limit.
	 * @param bytes the limit per stream, positive
	 * @return a new runner
	 */
	@CheckReturnValue
	public ProcessRunner maxOutput(long bytes)
	{
		Check.value(bytes, "bytes").greater(0L);
		return new ProcessRunner(command_, dir_, env_, timeout_, input_, mergeStderr_, inheritOutput_, bytes);
	}


	/**
	 * Runs the program and waits until it has ended and closed its output.
	 * A non-zero exit code is not an error here: use {@link Result#checkExit()} for that.
	 * @return the result
	 * @throws TimeoutException if the timeout expired. The program and its descendants are destroyed.
	 * @throws InterruptedIOException if the calling thread was interrupted. Its interrupt flag
	 * 		is set again, and the program and its descendants are destroyed.
	 * @throws IOException if the program can't be started, its output can't be read or
	 * 		exceeds {@link #maxOutput(long)}
	 */
	public Result run() throws IOException
	{
		Deadline deadline = timeout_ != null ? Deadline.after(timeout_) : Deadline.NONE;
		Process process = start();
		Runnable destroy = () -> destroyTree(process);
		boolean ok = false;
		try
		{
			Drain out = inheritOutput_ ? null : new Drain(process.getInputStream(), "stdout of " + program(), maxOutput_, destroy);
			Drain err = inheritOutput_ || mergeStderr_ ? null : new Drain(process.getErrorStream(), "stderr of " + program(), maxOutput_, destroy);
			feedInput(process);

			if (!waitFor(process, deadline) || !Drain.join(out, deadline) || !Drain.join(err, deadline))
			{
				destroy.run();
				// give the drains a moment to read what the program wrote last
				Deadline grace = Deadline.after(GRACE);
				Drain.join(out, grace);
				Drain.join(err, grace);
				throw new TimeoutException(program() + " timed out after " + timeout_, Drain.snapshot(out), Drain.snapshot(err));
			}

			Result result = new Result(program(), process.exitValue(), Drain.result(out), Drain.result(err));
			ok = true;
			return result;
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new InterruptedIOException(program() + " interrupted");
		}
		finally
		{
			if (!ok)
				destroy.run();
		}
	}


	private Process start() throws IOException
	{
		ProcessBuilder pb = new ProcessBuilder(command_);
		if (dir_ != null)
			pb.directory(dir_);
		if (!env_.isEmpty())
		{
			Map<String,String> env = pb.environment();
			env_.forEach((name, value) -> {
				if (value == null)
					env.remove(name);
				else
					env.put(name, value);
			});
		}
		pb.redirectErrorStream(mergeStderr_);
		if (inheritOutput_)
		{
			pb.redirectOutput(Redirect.INHERIT);
			if (!mergeStderr_)
				pb.redirectError(Redirect.INHERIT);
		}
		return pb.start();
	}


	private void feedInput(Process process) throws IOException
	{
		OutputStream stdin = process.getOutputStream();
		if (input_ == null || input_.length == 0)
			stdin.close();
		else
		{
			// write in another thread: the program may write output before it has read all input
			startDaemon("stdin", () -> {
				try (stdin)
				{
					stdin.write(input_);
				}
				catch (IOException e)
				{
					// the program ended or closed stdin before reading all input: that is its decision
				}
			});
		}
	}


	private static boolean waitFor(Process process, Deadline deadline) throws InterruptedException
	{
		if (deadline == Deadline.NONE)
		{
			process.waitFor();
			return true;
		}
		else
			return process.waitFor(deadline.remaining(), TimeUnit.NANOSECONDS);
	}


	private static void destroyTree(Process process)
	{
		// collect the descendants first: once the parent is gone they can't be found anymore
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
	}


	private String program()
	{
		String p = command_.get(0);
		int slash = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'));
		return p.substring(slash + 1);
	}


	private static Thread startDaemon(String name, Runnable runnable)
	{
		Thread thread = new Thread(runnable, "ProcessRunner-" + name);
		thread.setDaemon(true);
		thread.start();
		return thread;
	}


	@Override
	public String toString()
	{
		return "ProcessRunner[" + program() + ", " + (command_.size() - 1) + " args]";
	}


	/**
	 * A point in time given by System.nanoTime(), or none.
	 */
	static final class Deadline
	{
		static final Deadline NONE = new Deadline(0L);


		static Deadline after(Duration timeout)
		{
			long nanos;
			try
			{
				nanos = Math.min(timeout.toNanos(), MAX_NANOS);
			}
			catch (ArithmeticException e)
			{
				nanos = MAX_NANOS;
			}
			return new Deadline(System.nanoTime() + nanos);
		}


		private Deadline(long end)
		{
			end_ = end;
		}


		long remaining()
		{
			// nanoTime values may overflow: only compare differences
			return Math.max(0L, end_ - System.nanoTime());
		}


		// keeps differences of nanoTime values far away from overflow
		private static final long MAX_NANOS = Long.MAX_VALUE / 4;
		private final long end_;
	}


	/**
	 * Reads a stream to its end in a daemon thread.
	 */
	static class Drain
	{
		private final Thread thread_;
		private final String name_;
		private final ByteArrayOutputStream buffer_ = new ByteArrayOutputStream();
		private volatile Throwable error_;

		/**
		 * @param in the stream
		 * @param name describes the stream in exception messages
		 * @param limit the maximum number of bytes to collect
		 * @param onFailure called in the drain thread if reading fails or exceeds the limit
		 */
		Drain(InputStream in, String name, long limit, Runnable onFailure)
		{
			thread_ = startDaemon(name, () -> {
				try (in)
				{
					byte[] chunk = new byte[8192];
					long total = 0;
					int n;
					while ((n = in.read(chunk)) != -1)
					{
						total += n;
						if (total > limit)
							throw new IOException(name + " exceeds the limit of " + limit + " bytes");
						buffer_.write(chunk, 0, n);
					}
				}
				catch (Throwable t)
				{
					// also OutOfMemoryError: never return truncated output as if it were complete
					error_ = t;
					onFailure.run();
				}
			});
			name_ = name;
		}

		/**
		 * Waits until the stream is read to its end.
		 * @return false if the deadline expired
		 */
		static boolean join(Drain drain, Deadline deadline) throws InterruptedException
		{
			if (drain == null)
				return true;
			if (deadline == Deadline.NONE)
				drain.thread_.join();
			else
				TimeUnit.NANOSECONDS.timedJoin(drain.thread_, deadline.remaining());
			return !drain.thread_.isAlive();
		}

		/**
		 * Returns the bytes read so far. Can be called while the drain is still reading.
		 */
		static byte[] snapshot(Drain drain)
		{
			// ByteArrayOutputStream is synchronized
			return drain != null ? drain.buffer_.toByteArray() : EMPTY;
		}

		/**
		 * Returns all bytes, or throws the error that stopped the drain. Call after join returned true.
		 */
		static byte[] result(Drain drain) throws IOException
		{
			if (drain == null)
				return EMPTY;
			Throwable error = drain.error_;
			if (error == null)
				return drain.buffer_.toByteArray();
			else if (error instanceof IOException)
				throw (IOException)error;
			else if (error instanceof Error)
				throw (Error)error;
			else
				throw new IOException(drain.name_ + " could not be read", error);
		}
	}

	/**
	 * The result of a program run.
	 */
	public static class Result
	{
		private Result(String program, int exitCode, byte[] stdout, byte[] stderr)
		{
			program_	= program;
			exitCode_	= exitCode;
			stdout_		= stdout;
			stderr_		= stderr;
		}


		/**
		 * @return the exit code of the program.
		 */
		public int exitCode()
		{
			return exitCode_;
		}


		/**
		 * Returns the output of the program, e.g. {@code result.stdout().asUtf8().read().all()}.
		 * @return a ByteSource for the output, which can be read repeatedly
		 */
		public ByteSource stdout()
		{
			return Bytes.from(stdout_);
		}


		/**
		 * Returns the error output of the program, e.g. {@code result.stderr().asUtf8().read().lines().toList()}.
		 * @return a ByteSource for the error output, which can be read repeatedly
		 */
		public ByteSource stderr()
		{
			return Bytes.from(stderr_);
		}


		/**
		 * Checks that the exit code is 0.
		 * @return this
		 * @throws ExitException if the exit code is not 0
		 */
		public Result checkExit() throws ExitException
		{
			return checkExit(0);
		}


		/**
		 * Checks that the exit code is one of the given values.
		 * @param allowed the allowed exit codes, not empty
		 * @return this
		 * @throws ExitException if the exit code is not allowed
		 */
		public Result checkExit(int... allowed) throws ExitException
		{
			Check.notEmpty(allowed, "allowed");
			for (int code : allowed)
			{
				if (code == exitCode_)
					return this;
			}
			throw new ExitException(this);
		}


		@Override
		public String toString()
		{
			return program_ + " exited with " + exitCode_;
		}


		private final String program_;
		private final int exitCode_;
		private final byte[] stdout_;
		private final byte[] stderr_;
	}


	/**
	 * Thrown by {@link Result#checkExit()} if the exit code is not allowed.
	 * The output of the program is available from {@link #getResult()}.
	 */
	public static class ExitException extends IOException
	{
		private static final long serialVersionUID = 1L;


		private ExitException(Result result)
		{
			super(result.toString());
			result_ = result;
		}


		/**
		 * @return the result of the run.
		 */
		public Result getResult()
		{
			return result_;
		}


		private final transient Result result_;
	}


	/**
	 * Thrown by {@link ProcessRunner#run()} if the timeout expired.
	 * It contains the output the program wrote until it was destroyed, which often
	 * shows why it hung. It is an InterruptedIOException, but the interrupt flag of the
	 * calling thread is not set: an interrupt throws a plain InterruptedIOException instead.
	 */
	public static class TimeoutException extends InterruptedIOException
	{
		private static final long serialVersionUID = 1L;


		private TimeoutException(String message, byte[] stdout, byte[] stderr)
		{
			super(message);
			stdout_ = stdout;
			stderr_ = stderr;
		}


		/**
		 * @return the output written until the program was destroyed.
		 */
		public ByteSource getStdout()
		{
			return Bytes.from(stdout_);
		}


		/**
		 * @return the error output written until the program was destroyed.
		 */
		public ByteSource getStderr()
		{
			return Bytes.from(stderr_);
		}


		private final byte[] stdout_;
		private final byte[] stderr_;
	}
}
