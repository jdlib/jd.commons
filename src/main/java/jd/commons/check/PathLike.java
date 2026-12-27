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
 * An object that provides a {@link Path}, such as {@code jd.commons.io.FilePath}.
 * {@link Check#path(PathLike, java.nio.file.LinkOption...)} and {@link Check#path(PathLike, String, java.nio.file.LinkOption...)}
 * accept it, so a FilePath can be checked like a Path without making the check package
 * depend on the io package. A lambda {@code () -> path} works too.
 */
@FunctionalInterface
public interface PathLike
{
	/**
	 * @return a Path, not null.
	 */
	public Path toNioPath();
}
