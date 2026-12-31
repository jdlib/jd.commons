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
import java.util.ArrayList;
import java.util.List;


/**
 * A FileTree.Visitor for tests: logs every call as "visit x", "exit x", "failed x Exception" or "pruned x",
 * with "/" as separator. Names are relative to the given root ("." for the root itself), or the full paths.
 */
final class RecordingVisitor implements FileTree.Visitor
{
	final List<String> log = new ArrayList<>();
	private final FilePath root_;


	RecordingVisitor()
	{
		this(null);
	}


	/**
	 * @param root if not null, paths are logged relative to it
	 */
	RecordingVisitor(FilePath root)
	{
		root_ = root;
	}


	@Override
	public void visit(FileTree.Entry entry)
	{
		log.add("visit " + label(entry.getPath()));
	}


	@Override
	public void exit(FileTree.Entry dir)
	{
		log.add("exit " + label(dir.getPath()));
	}


	@Override
	public void failed(FilePath path, IOException e)
	{
		log.add("failed " + label(path) + " " + e.getClass().getSimpleName());
	}


	@Override
	public void pruned(FileTree.Entry dir)
	{
		log.add("pruned " + label(dir.getPath()));
	}


	private String label(FilePath p)
	{
		if (root_ == null)
			return name(p);
		String rel = name(root_.relativize(p));
		return rel.isEmpty() ? "." : rel;
	}


	static String name(FilePath p)
	{
		return p.toString().replace('\\', '/');
	}
}
