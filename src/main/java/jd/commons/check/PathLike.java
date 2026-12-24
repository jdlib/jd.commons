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
package jd.commons.check;


import java.nio.file.Path;


/**
 * PathLike is an object that provides a Path, such as jd.commons.io.FilePath.
 * A lambda {@code () -> path} works too.
 * Its main purpose is to be being implemented by jd.commons.io.FilePath,
 * so we can do the same checks on FilePath as on Path,
 * without needing to making the check package dependent on the io package.
 */
@FunctionalInterface
public interface PathLike
{
	/**
	 * @return a Path.
	 */
	public Path toNioPath();
}
