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
package jd.commons.io;


import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


/**
 * A FileVisitor for proxy tests: logs every call as "pre x", "file x", "failed x Exception" or "post x",
 * with "/" as separator, and returns CONTINUE unless a result was scripted for preVisitDirectory, visitFile
 * or visitFileFailed.
 */
final class RecordingVisitor implements FileVisitor<FilePath>
{
	final List<String> log = new ArrayList<>();
	private final Map<String,FileVisitResult> preVisitResults_ = new HashMap<>();
	private final Map<String,FileVisitResult> visitFileResults_ = new HashMap<>();
	private final Map<String,FileVisitResult> visitFileFailedResults_ = new HashMap<>();


	/**
	 * Scripts the result of preVisitDirectory for a directory.
	 * @return this
	 */
	RecordingVisitor onPreVisit(String dir, FileVisitResult result)
	{
		preVisitResults_.put(dir, result);
		return this;
	}


	/**
	 * Scripts the result of visitFile for a path.
	 * @return this
	 */
	RecordingVisitor onVisitFile(String file, FileVisitResult result)
	{
		visitFileResults_.put(file, result);
		return this;
	}


	/**
	 * Scripts the result of visitFileFailed for a path.
	 * @return this
	 */
	RecordingVisitor onVisitFileFailed(String file, FileVisitResult result)
	{
		visitFileFailedResults_.put(file, result);
		return this;
	}


	@Override
	public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs)
	{
		log.add("pre " + name(dir));
		return preVisitResults_.getOrDefault(name(dir), FileVisitResult.CONTINUE);
	}


	@Override
	public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs)
	{
		log.add("file " + name(file));
		return visitFileResults_.getOrDefault(name(file), FileVisitResult.CONTINUE);
	}


	@Override
	public FileVisitResult visitFileFailed(FilePath file, IOException e)
	{
		log.add("failed " + name(file) + " " + e.getClass().getSimpleName());
		return visitFileFailedResults_.getOrDefault(name(file), FileVisitResult.CONTINUE);
	}


	@Override
	public FileVisitResult postVisitDirectory(FilePath dir, IOException e)
	{
		log.add("post " + name(dir) + (e != null ? " " + e.getClass().getSimpleName() : ""));
		return FileVisitResult.CONTINUE;
	}


	static String name(FilePath p)
	{
		return p.toString().replace('\\', '/');
	}
}
