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
import java.nio.file.CopyOption;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jd.commons.check.Check;
import jd.commons.util.Utils;


/**
 * Copies a {@link FileTree}, see {@link FileTree#copy(CopyOption...)}. It checks the options when it is created,
 * and the target in {@link #to(FilePath)}, before it copies anything. It can copy to several targets.
 */
final class FileTreeCopy implements FileTarget
{
	private final FileTree tree_;
	private final FilePath root_;
	private final CopyOption[] options_; // for Files.copy: without SKIP_EXISTING, which it does not know
	private final boolean skipExisting_;


	FileTreeCopy(FileTree tree, CopyOption... options)
	{
		Check.notNull(options, "options");
		tree_ = tree;
		root_ = tree.getRoot();
		skipExisting_ = Utils.contains(FileTree.TreeCopyOption.SKIP_EXISTING, options);
		options_ = Arrays.stream(options).filter(o -> o != FileTree.TreeCopyOption.SKIP_EXISTING).toArray(CopyOption[]::new);
		if (tree.getFollowLinks() && Utils.contains(LinkOption.NOFOLLOW_LINKS, options_))
			throw new IllegalArgumentException("the copy option NOFOLLOW_LINKS contradicts followLinks()");
		if (skipExisting_ && Utils.contains(StandardCopyOption.REPLACE_EXISTING, options_))
			throw new IllegalArgumentException("the copy options SKIP_EXISTING and REPLACE_EXISTING contradict each other");
	}


	@Override
	public FilePath to(FilePath target) throws IOException
	{
		Check.notNull(target, "target");
		if (tree_.isRootMissing())
			return target; // nothing to copy
		FilePath rootTarget = getRootTargetOrFail(tree_, target);

		// a broken link or other special entry as root may have no real path. It is a single entry, which the copy
		// copies as link or rejects: it can't overlap the target
		if ((root_.getEntryType() != FilePath.EntryType.OTHER) && (root_.getTargetType() != FilePath.TargetType.NOT_FOUND))
		{
			// the copy will go to rootTarget (target/<rootname> or target/ if the root is excluded).
			// reject it if it is the root or inside it, comparing real paths
			if (target.isWithin(root_) || rootTarget.isWithin(root_))
				throw new IllegalArgumentException("cannot copy " + root_ + " into itself: " + rootTarget);
			// reject it if the root is inside rootTarget and the copy would overwrite source files
			checkNoOverlap(rootTarget);
		}

		if (!target.exists())
			target.createDirectories();
		else
			Check.path(target, "target").isDir();

		// without followLinks the walk enters only real directories below the root, and the target is not inside the root:
		// the walk can't reach the output, which needs no tracking then
		boolean followLinks = tree_.getFollowLinks();
		CopyVisitor visitor = new CopyVisitor(target, rootTarget, followLinks);
		// with followLinks a link can lead the walk into the output: compare real paths, which costs a file access per directory
		tree_.walk(visitor, followLinks ? dir -> visitor.outputDirs_.contains(dir.toNioPath().toRealPath()) : null);
		return target;
	}


	/**
	 * The copy keeps each file's path relative to the root: root/a/b.txt goes to rootTarget/a/b.txt.
	 * If the root lies inside rootTarget, such a target can be a file of the source tree.
	 * Example: root dist/app, rootTarget dist. The source file dist/app/app/f.txt is copied
	 * to dist/app/f.txt and overwrites the source file there.
	 * This happens whenever the root contains the path from rootTarget down to the root (here: app),
	 * so the copy is rejected in this case only.
	 */
	private void checkNoOverlap(FilePath rootTarget) throws IOException
	{
		if (!rootTarget.exists() || !root_.isWithin(rootTarget))
			return;
		Path rootReal = root_.toNioPath().toRealPath();
		Path down = rootTarget.toNioPath().toRealPath().relativize(rootReal);
		Path overlap = rootReal.resolve(down);
		if (Files.exists(overlap, LinkOption.NOFOLLOW_LINKS))
			throw new IllegalArgumentException("cannot copy " + root_ + " to " + rootTarget + ": it would overwrite " + overlap);
	}


	/**
	 * Given a user supplied target for a copy, return a root FilePath where the copy is put:
	 * <ul>
	 * <li>{@code target/<root-name>} if the root is included, else the target
	 * <li>the name is taken from the absolute normalized root, so it is also defined
	 * 		for relative roots and roots containing "." or ".."
	 * </ul>
	 * Accesses no files, package-private for tests.
	 * @throws IllegalStateException if the root has no name and is included
	 */
	static FilePath getRootTargetOrFail(FileTree tree, FilePath target)
	{
		if (!tree.getIncludeRoot())
			return target;
		FilePath root = tree.getRoot();
		String name = root.toAbsolutePath().normalize().getName();
		if (name.isEmpty())
			throw new IllegalStateException("root " + root + " has no name, use excludeRoot()");
		return target.resolve(name);
	}


	/**
	 * Copies the members of one copy to its target.
	 */
	private class CopyVisitor implements FileTree.Visitor
	{
		private final FilePath rootTarget_;
		private final CopyOption[] linkOptions_; // options_ + NOFOLLOW_LINKS: copies a link as a link
		private final boolean copyAttrs_;
		private final boolean replaceExisting_;
		private final Set<FilePath> handledDirs_ = new HashSet<>(); // target dirs already checked or created
		private final Set<FilePath> createdDirs_ = new HashSet<>(); // target dirs created by the copy: they held nothing before
		// only if the walk follows links, which can lead it into the output, else null
		private final Map<FilePath,Path> outputReal_; // the real path of each handled dir
		private final Set<Path> outputDirs_;		  // the same real paths, as set for the walk's ignore check

		/**
		 * @param trackOutput if the real paths of the output directories are needed
		 */
		private CopyVisitor(FilePath target, FilePath rootTarget, boolean trackOutput) throws IOException
		{
			outputReal_ = trackOutput ? new HashMap<>() : null;
			outputDirs_ = trackOutput ? new HashSet<>() : null;
			rootTarget_ = rootTarget;
			linkOptions_= Utils.addLast(CopyOption.class, options_, LinkOption.NOFOLLOW_LINKS);
			copyAttrs_	= Utils.contains(StandardCopyOption.COPY_ATTRIBUTES, options_);
			replaceExisting_ = Utils.contains(StandardCopyOption.REPLACE_EXISTING, options_);
			// the target is an existing directory, possibly reached through a link: the copy writes into it
			recordOutput(target, false);
		}

		@Override
		public void visit(FileTree.Entry entry) throws IOException
		{
			if (entry.isDirectory())
				copyDirectory(entry); // also a directory at the depth limit, which the copy creates empty
			else
				copyFile(entry);
		}

		private void copyDirectory(FileTree.Entry entry) throws IOException
		{
			FilePath targetDir = targetResolve(entry);
			if (copyAttrs_ && (targetDir.getEntryType() == FilePath.EntryType.NOT_FOUND))
			{
				createDirectories(targetDir.getParent()); // missing if a filter rejected the parent
				// the copy of a directory is a directory: follow a linked dir, instead of copying the link
				Files.copy(entry.getPath().toNioPath(), targetDir.toNioPath(), StandardCopyOption.COPY_ATTRIBUTES); // creates an empty dir with attrs
				recordOutput(targetDir, true);
			}
			else
				createDirectories(targetDir);
		}

		private void copyFile(FileTree.Entry entry) throws IOException
		{
			FilePath file = entry.getPath();
			FilePath.EntryType type = entry.getType();
			if (type == FilePath.EntryType.JUNCTION)
				throw new FileSystemException(file.toString(), null, "the copy can't recreate a junction: exclude it, or follow links to copy its content");
			if (type == FilePath.EntryType.OTHER) // copying a named pipe would block until another process writes to it
				throw new FileSystemException(file.toString(), null, "the copy can't copy a device, named pipe, socket or other special entry: exclude it");

			FilePath targetFile = targetResolve(entry);
			createDirectories(targetFile.getParent());
			// a directory the copy created held nothing before: no entry can be in the way of the file
			if ((replaceExisting_ || skipExisting_) && !createdDirs_.contains(targetFile.getParent()))
			{
				FilePath.EntryType existing = targetFile.getEntryType();
				// REPLACE_EXISTING would replace an empty directory by the file, SKIP_EXISTING would hide the conflict
				if (existing == FilePath.EntryType.DIRECTORY)
					throw new FileSystemException(targetFile.toString(), null, "the copy target contains a directory where a file is copied");
				if (skipExisting_ && (existing != FilePath.EntryType.NOT_FOUND))
					return;
			}
			// the walk reports a link as link only if it did not follow it: copy it as link
			file.copy(type == FilePath.EntryType.SYMBOLIC_LINK ? linkOptions_ : options_).to(targetFile);
		}

		@Override
		public void exit(FileTree.Entry dir) throws IOException
		{
			// adding children changed the modified time of a directory the copy created. An existing directory keeps its time:
			// it is merged into, not a copy of the source directory
			FilePath targetDir = targetResolve(dir);
			if (copyAttrs_ && createdDirs_.contains(targetDir))
				targetDir.attributes().setLastModifiedTime(dir.getPath().attributes().lastModifiedTime());
		}

		/**
		 * Creates a directory and its missing parents, and records each one as output, also if it existed:
		 * the copy writes into it. Parents are created on the side when a filter rejected their source directory.
		 * Every directory from the target down is checked before it is used: an existing entry below the target
		 * must be a directory, the copy does not write through a link or a junction, which could lead outside
		 * the target, and fails if a file is in the way.
		 */
		private void createDirectories(FilePath dir) throws IOException
		{
			if (handledDirs_.contains(dir))
				return;
			createDirectories(dir.getParent()); // ends at the target, which is handled
			FilePath.EntryType type = dir.getEntryType();
			if (type == FilePath.EntryType.NOT_FOUND)
				dir.createDirectory();
			else if (type != FilePath.EntryType.DIRECTORY)
				throw new FileSystemException(dir.toString(), null, notDirectoryReason(type));
			recordOutput(dir, type == FilePath.EntryType.NOT_FOUND);
		}

		private String notDirectoryReason(FilePath.EntryType type)
		{
			if (type.isLink())
				return "the copy target contains a link where a directory is needed, the copy does not write through links";
			else if (type == FilePath.EntryType.UNKNOWN)
				return "cannot read the type of the copy target";
			else
				return "the copy target contains a file where a directory is needed";
		}

		/**
		 * Records a directory the copy writes to. If the output is tracked, its real path is needed:
		 * the real path of a directory the copy created is its parent's real path plus the name it was created with,
		 * which needs no file access. An existing directory is resolved: on a file system which ignores case
		 * but whose paths compare with case, like macOS, its name may differ in case from the name in the copy,
		 * and the walk would not ignore it as output.
		 * @param created if the copy created dir
		 */
		private void recordOutput(FilePath dir, boolean created) throws IOException
		{
			handledDirs_.add(dir);
			if (created)
				createdDirs_.add(dir);
			if (outputReal_ == null)
				return;
			Path parentReal = created ? outputReal_.get(dir.getParent()) : null;
			Path real = parentReal != null ? parentReal.resolve(dir.toNioPath().getFileName()) : dir.toNioPath().toRealPath();
			outputReal_.put(dir, real);
			outputDirs_.add(real);
		}

		private FilePath targetResolve(FileTree.Entry entry)
		{
			// relative to the root, so it never contains ".."
			return rootTarget_.resolve(entry.getRelativePath());
		}
	}
}
