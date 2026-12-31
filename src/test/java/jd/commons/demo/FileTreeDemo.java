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
package jd.commons.demo;


import java.io.IOException;
import jd.commons.io.FilePath;
import jd.commons.io.FileTree;


public class FileTreeDemo
{
	public static void run(FilePath src, FilePath target) throws IOException
	{
		FileTree txtFiles = FileTree.of(src).excludeDirs().filterFiles(e -> e.getName().endsWith(".txt"));

		// two walks, not an atomic move: a file which appears or changes in between may be deleted without being copied.
		// Use this only on input no other process changes
		txtFiles.copy().to(target);
		txtFiles.delete();
	}
}
