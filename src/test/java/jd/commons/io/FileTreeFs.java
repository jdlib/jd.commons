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


import static jd.commons.io.fluent.FluentIO.*;
import java.io.File;
import java.io.IOException;


class FileTreeFs
{
	public final FilePath root;
	public final FilePath root_atxt;
	public final FilePath root_sub;
	public final FilePath root_sub_btxt;


	public FileTreeFs(File root) throws IOException
	{
		this(FilePath.of(root));
	}


	public FileTreeFs(FilePath root) throws IOException
	{
		this.root = root;

		root_atxt = root.resolve("a.txt");
		Chars.fromString("abc").write().asUtf8().to(root_atxt);

		root_sub = root.resolve("sub");
		root_sub.createDirectory();

		root_sub_btxt = root_sub.resolve("b.txt");
		Chars.fromString("1234567890").write().asUtf8().to(root_sub_btxt);
	}
}
