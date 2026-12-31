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
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


/**
 * Deletes the members of a {@link FileTree}, see {@link FileTree#delete()}: an entry which is no directory on visit,
 * a directory on exit, after its content. It continues after an entry it can't delete or a directory it can't read,
 * keeps the directories that contain such an entry or a pruned directory, and collects the failures.
 * One instance runs one delete.
 */
final class FileTreeDelete implements FileTree.Visitor
{
	/**
	 * The most failures a delete attaches to its exception. A delete of a large tree can fail for each of its entries,
	 * for example if it has no permission: the first failures tell the cause.
	 */
	static final int MAX_FAILURES = 64;

	private final FileTree tree_;
	private final FilePath root_;
	private int count_;
	private int failureCount_;
	private final List<IOException> failures_ = new ArrayList<>();
	private final Set<FilePath> keepDirs_ = new HashSet<>(); // directories which stay: they contain an entry which stays


	FileTreeDelete(FileTree tree)
	{
		tree_ = tree;
		root_ = tree.getRoot();
	}


	/**
	 * @return the number of deleted entries
	 */
	int run() throws IOException
	{
		boolean restricted = tree_.getFileFilter() != null || tree_.getDirFilter() != null;
		if (tree_.getFollowLinks())
			throw new IllegalStateException("delete does not support followLinks()");
		if (restricted && !tree_.getExcludeDirs())
			throw new IllegalStateException("a filtered delete() needs excludeDirs(), else it is unclear which directories to delete");
		if (tree_.getMaxDepth() != Integer.MAX_VALUE && !tree_.getExcludeDirs())
			throw new IllegalStateException("a delete() with maxDepth() needs excludeDirs(), else it fails on the non-empty directories at the depth limit");

		if (tree_.isRootMissing())
			return 0;
		checkNotFileSystemRoot();

		try
		{
			tree_.walk(this, null);
		}
		catch (IOException e)
		{
			// this visitor collects every failure, and checkNotFileSystemRoot() already resolved an excluded root link:
			// only a tree which changes during the delete gets here, e.g. a root link whose target became unreadable
			throwFailures(e);
		}
		throwFailures(null);
		return count_;
	}


	/**
	 * Rejects a delete whose root is a file system root, or leads to one through "..", a link or a junction.
	 * An included root which is a link is only unlinked, so it is not resolved.
	 */
	private void checkNotFileSystemRoot() throws IOException
	{
		if (tree_.getIncludeRoot() && root_.getEntryType().isLink())
			return;
		Path real;
		try
		{
			real = root_.toNioPath().toRealPath();
		}
		catch (NoSuchFileException e)
		{
			return; // a broken link: there is nothing below it
		}
		if (real.getParent() == null)
			throw new IllegalStateException("delete refuses the file system root " + real + " (tree root " + root_ + ")");
	}


	@Override
	public void visit(FileTree.Entry entry)
	{
		// a filtered tree or one with a max depth excludes directories: a directory member is entered, and deleted on exit
		if (!entry.isDirectory())
			deleteEntry(entry.getPath());
	}


	@Override
	public void exit(FileTree.Entry dir)
	{
		if (keepDirs_.remove(dir.getPath()))
			keep(dir.getPath());
		else
			deleteEntry(dir.getPath());
	}


	@Override
	public void pruned(FileTree.Entry dir)
	{
		keep(dir.getPath());
	}


	@Override
	public void failed(FilePath path, IOException e)
	{
		fail(path, e); // a directory which can't be opened or read, or a path whose attributes can't be read
	}


	private void deleteEntry(FilePath path)
	{
		try
		{
			if (deleteEntryOrThrow(path))
				count_++;
		}
		catch (IOException e)
		{
			fail(path, e);
		}
	}


	private void fail(FilePath path, IOException e)
	{
		if (failures_.size() < MAX_FAILURES)
			failures_.add(e);
		failureCount_++;
		keepDirs_.add(path); // a directory which failed to be read stays, its exit follows
		keep(path);
	}


	/**
	 * Keeps the parent of a path which stays, so that the parent's delete does not fail as not empty.
	 */
	private void keep(FilePath path)
	{
		FilePath parent = path.getParent();
		if (parent != null)
			keepDirs_.add(parent);
	}


	/**
	 * @param e the exception which ended the walk, or null
	 * @throws IOException if the walk ended with an exception, or if any entry failed
	 */
	private void throwFailures(IOException e) throws IOException
	{
		if (e != null)
		{
			for (IOException failure : failures_)
				e.addSuppressed(failure);
			throw e;
		}
		if (failureCount_ == 1)
			throw failures_.get(0);
		if (failureCount_ > 1)
		{
			FileSystemException fse = new FileSystemException(root_.toString(), null,
				"deleted " + count_ + " paths, but failed to delete " + failureCount_ + ", the first "
				+ failures_.size() + " failures are attached as suppressed exceptions");
			for (IOException failure : failures_)
				fse.addSuppressed(failure);
			throw fse;
		}
	}


	/**
	 * Deletes an entry. On Windows an entry with the read-only attribute can't be deleted: then the attribute is
	 * cleared and the delete tried again. If that fails too, the attribute is set again.
	 * @return if the entry was deleted, false if it did not exist
	 */
	private static boolean deleteEntryOrThrow(FilePath path) throws IOException
	{
		try
		{
			return path.deleteIfExists();
		}
		catch (AccessDeniedException e)
		{
			DosFileAttributeView dos = path.attrsNoFollowLinks().view(DosFileAttributeView.class);
			if (dos == null || !dos.readAttributes().isReadOnly())
				throw e;
			dos.setReadOnly(false);
			try
			{
				return path.deleteIfExists();
			}
			catch (IOException e2)
			{
				try
				{
					dos.setReadOnly(true);
				}
				catch (IOException e3)
				{
					e2.addSuppressed(e3);
				}
				throw e2;
			}
		}
	}
}
