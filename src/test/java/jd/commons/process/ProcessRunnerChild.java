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


import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;


/**
 * The child program started by ProcessRunnerTest.
 */
public class ProcessRunnerChild
{
	public static void main(String[] args) throws Exception
	{
		switch (args[0])
		{
			case "hello":
				System.out.print("out");
				System.err.print("err");
				System.exit(Integer.parseInt(args[1]));
				break;
			case "echo":
				System.in.transferTo(System.out);
				break;
			case "expect":
				// exit with 0 only if stdin contains exactly args[1]
				String in = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
				boolean ok = in.equals(args[1]);
				System.out.print(ok ? "ok" : "mismatch");
				System.out.flush();
				System.exit(ok ? 0 : 1);
				break;
			case "printsleep":
				System.out.print("started");
				System.out.flush();
				Thread.sleep(Long.parseLong(args[1]));
				break;
			case "big":
				// write to both streams, more than any pipe buffer
				byte[] chunk = new byte[1024];
				for (int i = 0; i < Integer.parseInt(args[1]); i++)
				{
					System.out.write(chunk);
					System.err.write(chunk);
				}
				System.out.flush();
				System.err.flush();
				break;
			case "sleep":
				Thread.sleep(Long.parseLong(args[1]));
				break;
			case "info":
				// the working directory, then the environment variables named by the other args, one per line
				System.out.println(new File("").getAbsolutePath());
				for (int i = 1; i < args.length; i++)
					System.out.println(System.getenv(args[i]));
				break;
			case "spawn":
				// start a grandchild which inherits stdout and sleeps, print its pid, then end
				Process grandchild = new ProcessBuilder(List.of(java(), "-cp", System.getProperty("java.class.path"),
					ProcessRunnerChild.class.getName(), "sleep", args[1]))
					.inheritIO().start();
				System.out.write(String.valueOf(grandchild.pid()).getBytes(StandardCharsets.US_ASCII));
				System.out.flush();
				break;
			default:
				throw new IllegalArgumentException(args[0]);
		}
	}


	public static String java()
	{
		return System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
	}
}
