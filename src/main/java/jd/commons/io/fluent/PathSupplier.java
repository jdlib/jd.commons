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
 * Copyright 2026 the original author or authors.
 */
package jd.commons.io.fluent;


import java.nio.file.Path;


/**
 * Implemented by sources and targets which read or write a file.
 * Internal: used to detect a copy of a file onto itself.
 */
interface PathSupplier
{
	/**
	 * @return the path of the file, or null if it is not known
	 */
	public Path getPath();
}
