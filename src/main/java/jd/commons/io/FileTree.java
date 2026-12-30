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


import java.io.File;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.CopyOption;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.function.XFunction;
import jd.commons.util.Utils;


/**
 * FileTree represents the tree of files defined by a root file
 * and all of its descendant files.
 * <p>
 * It can be created from a {@link #of(FilePath) FilePath}, {@link #of(Path) Path} or {@link #of(File) File}.
 * <p>
 * A FileTree can be restricted to
 * <ul>
 * <li>{@link #includeRoot(boolean) include} or {@link #excludeRoot() exclude} the root
 * <li>only consist of the paths which match a {@link FileTree#filter(BiPredicate) filter}
 * <li>{@link #excludeDirs() exclude directories}, so that it consists of files and links only
 * <li>{@link #skipDirs(BiPredicate) skip directories} together with their subtrees
 * <li>{@link #followLinks() follow symbolic links} (by default links are not followed).
 * <li>only include descendants up to a certain {@link #maxDepth(int) directory depth}
 * </ul>
 * <p>
 * FileTree allows you to visit or list the FilePaths contained in the tree,
 * or apply bulk operations like delete, copy to the members of the tree.
 * <p>
 * A FileTree is immutable: every configuration method returns a new tree, and
 * one tree can be used for several operations and from several threads.
 * <pre>{@code
 * FileTree txtFiles = FileTree.of(dir).filterFiles((f,attrs) -> f.getName().endsWith(".txt"));
 * txtFiles.copy().to(target);
 * List<FilePath> list = txtFiles.excludeRoot().toList(); // txtFiles itself includes the root
 * }</pre>
 */
public class FileTree implements Cloneable
{
	private final FilePath root_;
	private final Spec spec_;


	/**
	 * The settings of a tree. A Spec is changed only in with(), before it is passed
	 * to the constructor. After that it is never changed, and the final field spec_
	 * makes it safely visible to other threads.
	 */
	private static final class Spec implements Cloneable
	{
		int maxDepth = Integer.MAX_VALUE;
		boolean includeRoot = true;
		boolean followLinks;
		boolean excludeDirs;
		BiPredicate<FilePath,BasicFileAttributes> filter;
		BiPredicate<FilePath,BasicFileAttributes> skipDirs;

		Spec copy()
		{
			try
			{
				return (Spec)clone();
			}
			catch (CloneNotSupportedException e)
			{
				throw new AssertionError(e);
			}
		}

		Set<FileVisitOption> visitOptions()
		{
			return followLinks ? EnumSet.of(FileVisitOption.FOLLOW_LINKS) : EnumSet.noneOf(FileVisitOption.class);
		}

	}


	/**
	 * @return the FileTree based on the given root.
	 * @param root a File, not null
	 */
	public static FileTree of(File root)
	{
		return of(FilePath.of(root));
	}


	/**
	 * @return the FileTree based on the given root.
	 * @param root a Path, not null
	 */
	public static FileTree of(Path root)
	{
		return of(FilePath.of(root));
	}


	/**
	 * @return the FileTree based on the given root.
	 * @param root a FilePath, not null
	 */
	public static FileTree of(FilePath root)
	{
		return new FileTree(root, new Spec());
	}


	/**
	 * Creates a new FileTree.
	 * @param root the root, not null
	 */
	private FileTree(FilePath root, Spec spec)
	{
		root_ = Check.notNull(root, "root");
		spec_ = spec;
	}


	//------------------------
	// accessors
	//------------------------


	/**
	 * @return the root of this tree.
	 */
	public FilePath getRoot()
	{
		return root_;
	}


	/**
	 * Max depth is the maximum number of levels of directories to visit in the tree.
	 * A value of {@code 0} means that only the starting root is included. By default the value
	 * is {@link Integer#MAX_VALUE MAX_VALUE} meaning that all levels should be visited.
	 * @return the max depth
	 * @see #maxDepth(int)
	 */
	public int getMaxDepth()
	{
		return spec_.maxDepth;
	}


	/**
	 * Returns a tree which traverses directories only up to the given depth.
	 * A directory at the depth limit is a member of the tree, but it is not entered.
	 * {@link #copy(CopyOption...)} creates it emptry, {@link #delete()} needs {@link #excludeDirs()}.
	 * @param value a depth value, must be &gt;= 0
	 * @return a new tree
	 * @see #getMaxDepth()
	 */
	@CheckReturnValue
	public FileTree maxDepth(int value)
	{
		Check.value(value, "maxDepth").greaterEq(0);
		return with(s -> s.maxDepth = value);
	}


	/**
	 * Returns if this tree follows symbolic links when it is traversed.
	 * By default links are not followed.
	 * @return true if links are followed
	 * @see #followLinks()
	 */
	public boolean getFollowLinks()
	{
		return spec_.followLinks;
	}


	/**
	 * Returns a tree which follows symbolic links when it is traversed,
	 * like {@link FileVisitOption#FOLLOW_LINKS}.
	 * @return a new tree
	 * @see #getFollowLinks()
	 */
	@CheckReturnValue
	public FileTree followLinks()
	{
		return with(s -> s.followLinks = true);
	}


	/**
	 * @return if this tree reports the root when {@link #accept(FileVisitor) visited}.
	 */
	public boolean getIncludeRoot()
	{
		return spec_.includeRoot;
	}


	/**
	 * Returns a tree which does not report the root when {@link #accept(FileVisitor) visited}.
	 * @return a new tree
	 */
	@CheckReturnValue
	public FileTree excludeRoot()
	{
		return includeRoot(false);
	}


	/**
	 * Returns a tree which reports the root or not when {@link #accept(FileVisitor) visited}.
	 * @param value true if it should be included
	 * @return a new tree
	 */
	@CheckReturnValue
	public FileTree includeRoot(boolean value)
	{
		return with(s -> s.includeRoot = value);
	}


	/**
	 * @return the filter of this FileTree or null if it has no filter.
	 */
	public BiPredicate<FilePath,BasicFileAttributes> getFilter()
	{
		return spec_.filter;
	}


	/**
	 * Returns a tree with an additional filter for all entries which are not directories:
	 * regular files, symbolic links, junctions and other entries. Directories are not filtered.
	 * @param newFilter a filter, not null
	 * @return a new tree
	 * @see #filter(BiPredicate)
	 * @see #getFilter()
	 */
	@CheckReturnValue
	public FileTree filterFiles(BiPredicate<FilePath,BasicFileAttributes> newFilter)
	{
		Check.notNull(newFilter, "filter");
		return filter((fp,attrs) -> isDirectory(attrs) || newFilter.test(fp,attrs));
	}


	/**
	 * Returns a tree with an additional filter for directories. The filter is only applied
	 * to directories, all other paths, including links and junctions, are not filtered.
	 * Note that if a directory does not match the filter, its subtree is still processed
	 * (i.e. forwarded to a visitor or contained in the result stream).
	 * To skip a whole subtree use {@link #skipDirs(BiPredicate)}, to exclude all directories
	 * use {@link #excludeDirs()}.
	 * @param newFilter a filter, not null
	 * @return a new tree
	 * @see #filter(BiPredicate)
	 * @see #getFilter()
	 */
	@CheckReturnValue
	public FileTree filterDirs(BiPredicate<FilePath,BasicFileAttributes> newFilter)
	{
		Check.notNull(newFilter, "filter");
		return filter((fp,attrs) -> !isDirectory(attrs) || newFilter.test(fp,attrs));
	}


	/**
	 * Returns a tree with an additional filter: a path is a member of the new tree if
	 * the existing filter and the new filter accept it.
	 * Note that if a directory does not match the filter, its subtree is still processed
	 * (i.e. forwarded to a visitor or contained in the result stream).
	 * To skip a whole subtree use {@link #skipDirs(BiPredicate)}.
	 * @param newFilter a filter, not null
	 * @return a new tree
	 * @see #getFilter()
	 */
	@CheckReturnValue
	public FileTree filter(BiPredicate<FilePath,BasicFileAttributes> newFilter)
	{
		Check.notNull(newFilter, "newFilter");
		return with(s -> s.filter = s.filter != null ? s.filter.and(newFilter) : newFilter);
	}


	/**
	 * @return if this tree excludes directories.
	 * @see #excludeDirs()
	 */
	public boolean getExcludeDirs()
	{
		return spec_.excludeDirs;
	}


	/**
	 * Returns a tree whose members are only the entries which are not directories:
	 * regular files, symbolic links, junctions and other entries. Directories are still traversed,
	 * but they are not members of the tree:
	 * <ul>
	 * <li>{@link #toList()} and {@link #accept(FileVisitor)} report no directories
	 * <li>{@link #copy(CopyOption...)} creates a directory in the target only when it copies a file into it
	 * <li>{@link #delete()} deletes no directories
	 * </ul>
	 * Example: copy the .txt files below src, creating only the directories which contain such files:
	 * <pre>{@code
	 * FileTree.of(src).excludeDirs().filterFiles((f,attrs) -> f.getName().endsWith(".txt")).copy().to(target);
	 * }</pre>
	 * @return a new tree
	 */
	@CheckReturnValue
	public FileTree excludeDirs()
	{
		return with(s -> s.excludeDirs = true);
	}


	/**
	 * @return the predicate which decides which directories are skipped, or null if no directories are skipped.
	 * @see #skipDirs(BiPredicate)
	 */
	public BiPredicate<FilePath,BasicFileAttributes> getSkipDirs()
	{
		return spec_.skipDirs;
	}


	/**
	 * Returns a tree which skips the directories the predicate accepts, together with everything below them:
	 * they are not traversed and are no members of the tree. Copy leaves them out, delete leaves them
	 * (and the directories which contain them) in place.
	 * The predicate is tested for every directory the traversal would enter, including junctions,
	 * but never for the root. If skipDirs is called several times, a directory is skipped
	 * if any of the predicates accepts it.
	 * Example:
	 * <pre>{@code
	 * FileTree.of(project).skipDirs((d,attrs) -> d.getName().equals(".git")).copy().to(backup);
	 * }</pre>
	 * @param skip a predicate which returns true for directories to skip, not null
	 * @return a new tree
	 * @see #getSkipDirs()
	 */
	@CheckReturnValue
	public FileTree skipDirs(BiPredicate<FilePath,BasicFileAttributes> skip)
	{
		Check.notNull(skip, "skip");
		return with(s -> s.skipDirs = s.skipDirs != null ? s.skipDirs.or(skip) : skip);
	}


	/**
	 * Returns if the attributes describe a directory: links to directories and junctions
	 * are no directories, unless the walk follows links and reports the attributes of the target.
	 */
	private static boolean isDirectory(BasicFileAttributes attrs)
	{
		return FilePath.EntryType.of(attrs) == FilePath.EntryType.DIRECTORY;
	}


	private FileTree with(Consumer<Spec> change)
	{
		Spec spec = spec_.copy();
		change.accept(spec);
		return new FileTree(root_, spec);
	}


	//------------------------
	// Operations
	//------------------------


	/**
	 * Recursively walks this file tree and invokes the visitor for each path encountered.
	 * Tree traversal is depth-first, using the {@link #getFollowLinks() link handling},
	 * {@link #getMaxDepth() max depth}, {@link #getIncludeRoot() root inclusion} and
	 * {@link #getFilter() filter settings}, {@link #getExcludeDirs() excluded} and
	 * {@link #getSkipDirs() skipped directories} of this tree to enumerate its members.
	 * @param visitor a visitor, not null
	 * @throws IOException if an I/O error occurs
	 */
	public void accept(FileVisitor<FilePath> visitor) throws IOException
	{
		Check.notNull(visitor, "visitor");
		walk(visitor, null);
	}


	/**
	 * Walks the tree. Root inclusion, filter, excluded and skipped directories are applied here.
	 * @param visitor a visitor
	 * @param outer optional outermost wrapper around the whole visitor chain: It sees every
	 * 		every visited path
	 * @throws IOException
	 */
	private void walk(FileVisitor<FilePath> visitor, UnaryOperator<FileVisitor<FilePath>> outer) throws IOException
	{
		if (!spec_.includeRoot)
			visitor = new SkipRootProxy(visitor);
		if (spec_.filter != null || spec_.excludeDirs || spec_.skipDirs != null)
			visitor = new FilterProxy(visitor);
		if (outer != null)
			visitor = outer.apply(visitor);
		Files.walkFileTree(root_.toNioPath(), spec_.visitOptions(), spec_.maxDepth, new VisitorAdapter(visitor));
	}


	/**
	 * Allows you to copy the FileTree. It returns a FileTarget object to specify the target location
	 * and then copies the tree, obeying filters, to the new location.
	 * If the root is included (the default) it is copied to {@code target/<root name>}, where the name
	 * is taken from the absolute, normalized root path (so {@code .} is named after the working directory).
	 * If the root is excluded its contents are copied into the target.
	 * {@link #skipDirs(BiPredicate) Skipped directories} are not copied. If the tree
	 * {@link #excludeDirs() excludes directories}, a directory is only created in the target
	 * when a file is copied into it. A directory at {@link #maxDepth(int) depth limit} is copied
	 * as empty directory.
	 * <p>
	 * The copy operation fails with an IllegalStateException if the root has no name,
	 * like {@code /} or {@code C:\}, and is included.
	 * It fails with an IllegalArgumentException if
	 * <ul>
	 * <li>the target equals the root or a subfolder inside the root
	 * <li>the root lies inside the target and the copy would overwrite source files,
	 * 		e.g. when copying dist/app into dist while dist/app/app exists
	 * </ul>
	 * The copy never descends into a directory it has written to, even if a link
	 * inside the tree points into the target: such a directory is skipped.
	 * <p>
	 * The copy follows the same links the walk: a symbolic link which is not followed (all links unless
	 * {@link #followLinks()} is set, and broken links) is copied as link,
	 * with its target unchanged. On Windows this requires the privilege to create symbolic links.
	 * A followed link to a directory is copied as directory. A Windows junction is entered like a directory.
	 * A junction that leads to a directory the walk is inside (a loop) makes the copy fail with {@link FileSystemLoopException},
	 * a junction whose target is missing with a {@link NoSuchFileException}.
	 * <p>
	 * Files copied before any failure stay in the target.
	 * @param options the copy options
	 * @return the FileTarget builder
	 */
	@CheckReturnValue
	public FileTarget copy(CopyOption... options)
	{
		return new FileTarget()
		{
			@Override
			public FilePath to(FilePath target) throws IOException
			{
				Check.notNull(target, "target");
				execute(target);
				return target;
			}

			private void execute(FilePath target) throws IOException
			{
				if (!root_.existsNoFollowLinks())
					return; // nothing to copy
				FilePath rootTarget = getRootTargetOrFail(target);

				// the copy will go to rootTarget (target/<rootname> or target/ if the root is excluded).
				// reject it if it is the root or inside it, comparing real paths
				if (target.isWithin(root_) || rootTarget.isWithin(root_))
					throw new IllegalArgumentException("cannot copy " + root_ + " into itself: " + rootTarget);
				// reject it if the root is inside rootTarget and the copy would overwrite source files
				checkNoOverlap(rootTarget);

				if (!target.exists())
					target.createDirectories();
				else
					Check.path(target, "target").isDir();

				CopyVisitor visitor = new CopyVisitor(target, rootTarget, options);
				walk(visitor, inner -> new JunctionLoopProxy(new SkipOutputProxy(inner, visitor.outputDirs_)));
			}

			/**
			 * The copy keeps each file's path relative to the root: root/a/b.txt goes to rootTarget/a/b.txt.
			 * If the root lies inside rootTarget, such a target can be a file of the source tree.
			 * Example: root dist/app, rootTarget dist. The source file dist/app/app/f.txt is copied
			 * to dist/app/f.txt and overwrites the source file there.
			 * This happens whenever the root contains the path from rootTarget down to the root (here: app),
			 * so the the copy is rejected in this casae only.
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
		};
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
	FilePath getRootTargetOrFail(FilePath target)
	{
		if (!spec_.includeRoot)
			return target;
		String name = root_.toAbsolutePath().normalize().getName();
		if (name.isEmpty())
			throw new IllegalStateException("root " + root_ + " has no name, use excludeRoot()");
		return target.resolve(name);
	}


	private class CopyVisitor implements FileVisitor<FilePath>
	{
		private final FilePath rootTarget_;
		private final CopyOption[] options_;
		private final CopyOption[] linkOptions_; // options_ + NOFOLLOW_LINKS: copies a link as a link
		private final boolean copyAttrs_;
		private final Set<Path> outputDirs_ = new HashSet<>();
		private final Set<FilePath> handledDirs_ = new HashSet<>(); // target dirs already created and recorded in outputDirs_

		private CopyVisitor(FilePath target, FilePath rootTarget, CopyOption[] options) throws IOException
		{
			rootTarget_ = rootTarget;
			options_	= options;
			linkOptions_= Utils.addLast(CopyOption.class, options, LinkOption.NOFOLLOW_LINKS);
			copyAttrs_	= Utils.contains(StandardCopyOption.COPY_ATTRIBUTES, options);
			outputDirs_.add(target.toNioPath().toRealPath());
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			FilePath targetDir = targetResolve(dir);
			if (copyAttrs_ && !targetDir.exists())
			{
				createDirectories(targetDir.getParent()); // missing if a filter rejected the parent
				// the tree walk entered dir, so its copy is a directory: follow a linked dir, instead of copying the link
				Files.copy(dir.toNioPath(), targetDir.toNioPath(), StandardCopyOption.COPY_ATTRIBUTES); // creates an empty dir with attrs
				recordOutput(targetDir);
			}
			else
				createDirectories(targetDir);

			return FileVisitResult.CONTINUE;
		}

		/**
		 * Creates a directory and its missing parents, and records each one as output, also if it existed:
		 * the copy writes into it. Parents are created on the side when a filter rejected their source directory.
		 */
		private void createDirectories(FilePath dir) throws IOException
		{
			if (handledDirs_.contains(dir))
				return;
			if (!dir.exists())
			{
				createDirectories(dir.getParent()); // ends at the target, which exists
				dir.createDirectory();
			}
			recordOutput(dir);
		}

		private void recordOutput(FilePath dir) throws IOException
		{
			handledDirs_.add(dir);
			outputDirs_.add(dir.toNioPath().toRealPath());
		}

		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			// the walk reports a directory at the depth limit here, without entering it: create it empty
			if (isDirectory(attrs))
			{
				preVisitDirectory(file, attrs);
				return postVisitDirectory(file, null);
			}

			FilePath targetFile = targetResolve(file);
			createDirectories(targetFile.getParent());
			// the tree walk reports link attributes only for a link it did not follow: copy it as link
			file.copy(attrs.isSymbolicLink() ? linkOptions_ : options_).to(targetFile);
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException e) throws IOException
		{
			throw e;
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			if (e != null)
				throw e;
			if (copyAttrs_) // adding children may have changed modified time
				targetResolve(dir).attributes().setLastModifiedTime(dir.attributes().lastModifiedTime());
			return FileVisitResult.CONTINUE;
		}

		private FilePath targetResolve(FilePath path)
		{
			// the walked paths start with the root, so the relative part never contains ".."
			return rootTarget_.resolve(root_.relativize(path));
		}
	}


	/**
	 * Recursively walks this file tree and deletes its members. Links and junctions are deleted,
	 * not their targets. A directory is deleted after its contents. On Windows, entries with
	 * the read-only attribute are deleted too. If the tree
	 * {@link #skipDirs(BiPredicate) skips directories}, a directory is only deleted if it is empty then:
	 * skipped directories and the directories which contain them stay.
	 * <p>
	 * A tree with a filter can only be deleted if it {@link #excludeDirs() excludes directories},
	 * so that the delete never deletes a directory. Without that it would be unclear which directories
	 * to delete: a {@link #filterFiles(BiPredicate) file filter} accepts all directories,
	 * a {@link #filterDirs(BiPredicate) directory filter} accepts all files. Example:
	 * <pre>{@code
	 * FileTree.of(dir).excludeDirs().filterFiles((f,attrs) -> f.getName().endsWith(".tmp")).delete();
	 * }</pre>
	 * The same holds for a tree with a {@link #maxDepth(int) max depth}: the directories at the depth limit
	 * are not entered, so they could not be deleted. With {@link FileTree#excludeDirs()} the delete deletes
	 * the files up to the depth itself.
	 * Delete does not support {@link #followLinks()}.
	 * @return the number of deleted files and directories
	 * @throws IOException if an I/O error occurs
	 * @throws IllegalStateException if the tree follows links, or has a filter or a max depth but does not exclude directories
	 * @see Files#walkFileTree(Path, FileVisitor)
	 */
	public int delete() throws IOException
	{
		if (spec_.followLinks)
			throw new IllegalStateException("delete does not support followLinks()");
		if (spec_.filter != null && !spec_.excludeDirs)
			throw new IllegalStateException("a filtered delete() needs excludeDirs(), else it is unclear which directories to delete");
		if (spec_.maxDepth != Integer.MAX_VALUE && !spec_.excludeDirs)
			throw new IllegalStateException("a delete() with maxDepths needs excludeDirs(), else it fails on the non-empty directories at the depth limit");

		if (!root_.existsNoFollowLinks())
			return 0;

		DeleteVisitor visitor = new DeleteVisitor();
		walk(visitor, LinksAsFileProxy::new);
		return visitor.count_;
	}


	private class DeleteVisitor implements FileVisitor<FilePath>
	{
		private int count_;

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			deleteEntry(file);
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException e) throws IOException
		{
			throw e;
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			if (e != null)
				throw e;

			// filtered trees exclude directories, so only skipped directories can keep a directory from being empty
			if (spec_.skipDirs == null || dir.children().isEmpty())
				deleteEntry(dir);
			return FileVisitResult.CONTINUE;
		}

		private void deleteEntry(FilePath path) throws IOException
		{
			boolean deleted;
			try
			{
				deleted = path.deleteIfExists();
			}
			catch (AccessDeniedException e)
			{
				DosFileAttributeView dos = path.attrsNoFollowLinks().view(DosFileAttributeView.class);
				if (dos == null || !dos.readAttributes().isReadOnly())
					throw e;
				dos.setReadOnly(false);
				try
				{
					deleted = path.deleteIfExists();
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
			if (deleted)
				count_++;
		}
	}


	/**
	 * Returns the members of this tree as list.
	 * Tree traversal is depth-first, using the {@link #getFollowLinks() link handling},
	 * {@link #getMaxDepth() max depth}, {@link #getIncludeRoot() root inclusion},
	 * {@link #getFilter() filter settings}, {@link #getExcludeDirs() excluded} and
	 * {@link #getSkipDirs() skipped directories} of this tree to enumerate its members.
	 * @return the list, empty if the root does not exist
	 * @throws IOException if an I/O error occurs
	 */
	public List<FilePath> toList() throws IOException
	{
		List<FilePath> list = new ArrayList<>();
		if (root_.existsNoFollowLinks()) // else the walk would fail. A broken link is treated as nenber
			walk(new CollectVisitor(list), null);
		return list;
	}


	private static class CollectVisitor implements FileVisitor<FilePath>
	{
		private final List<FilePath> list_;

		CollectVisitor(List<FilePath> list)
		{
			list_ = list;
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs)
		{
			list_.add(dir);
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs)
		{
			list_.add(file);
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException e) throws IOException
		{
			throw e;
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			if (e != null)
				throw e;
			return FileVisitResult.CONTINUE;
		}
	}


	// a file visitor for java.nio.file.Path translating Paths to FilePath
	// package-private for tests
	static class VisitorAdapter implements FileVisitor<Path>
	{
		private final FileVisitor<FilePath> inner_;


		public VisitorAdapter(FileVisitor<FilePath> inner)
		{
			inner_ = inner;
		}


		@Override
		public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException
		{
			return inner_.preVisitDirectory(FilePath.of(dir), attrs);
		}


		@Override
		public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException
		{
			return inner_.visitFile(FilePath.of(file), attrs);
		}


		@Override
		public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException
		{
			return inner_.visitFileFailed(FilePath.of(file), e);
		}


		@Override
		public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException
		{
			return inner_.postVisitDirectory(FilePath.of(dir), e);
		}
	}


	private static abstract class ProxyVisitor implements FileVisitor<FilePath>
	{
		protected final FileVisitor<FilePath> inner_;

		public ProxyVisitor(FileVisitor<FilePath> inner)
		{
			inner_ = inner;
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			return inner_.preVisitDirectory(dir, attrs);
		}

		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			return inner_.visitFile(file, attrs);
		}

		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException e) throws IOException
		{
			return inner_.visitFileFailed(file, e);
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			return inner_.postVisitDirectory(dir, e);
		}
	}


	// a FileVisitor which continues a path if it equals the root
	class SkipRootProxy extends ProxyVisitor
	{
		public SkipRootProxy(FileVisitor<FilePath> inner)
		{
			super(inner);
		}

		private boolean isRoot(FilePath fp)
		{
			return root_.equals(fp);
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			return isRoot(dir) ? FileVisitResult.CONTINUE : super.preVisitDirectory(dir, attrs);
		}

		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			return isRoot(file) ? FileVisitResult.TERMINATE : inner_.visitFile(file, attrs);
		}

		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException e) throws IOException
		{
			if (isRoot(file))
				throw e;
			return inner_.visitFileFailed(file, e);
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			return isRoot(dir) ? FileVisitResult.CONTINUE : inner_.postVisitDirectory(dir, e);
		}
	}


	/**
	 * A FileVisitor which forwards the members of the tree to another visitor:
	 * <ul>
	 * <li>a skipped directory is not entered: preVisitDirectory returns SKIP_SUBTREE
	 * <li>a directory which is no member (excluded directories, or rejected by the filter)
	 * 		is hidden from the inner visitor, but its subtree is still walked
	 * <li>other paths are forwarded if the filter accepts them
	 * </ul>
	 * Package-private for tests.
	 */
	class FilterProxy extends ProxyVisitor
	{
		private final Set<FilePath> hiddenDirs_ = new HashSet<>();

		public FilterProxy(FileVisitor<FilePath> inner)
		{
			super(inner);
		}

		private boolean skip(FilePath dir, BasicFileAttributes attrs)
		{
			return spec_.skipDirs != null && !root_.equals(dir) && spec_.skipDirs.test(dir, attrs);
		}

		private boolean isMember(FilePath fp, BasicFileAttributes attrs)
		{
			if (spec_.excludeDirs && isDirectory(attrs))
				return false;
			return spec_.filter == null || spec_.filter.test(fp, attrs);
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			if (skip(dir, attrs))
				return FileVisitResult.SKIP_SUBTREE;
			if (isMember(dir, attrs))
				return inner_.preVisitDirectory(dir, attrs);
			hiddenDirs_.add(dir);
			return FileVisitResult.CONTINUE; // a hidden directory is still walked
		}

		/**
		 * The walk also reports directories here: a directory at max depth, and a junction
		 * which LinksAsFileProxy reports as file.
		 */
		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			if (attrs.isDirectory() && skip(file, attrs))
				return FileVisitResult.CONTINUE;
			return isMember(file, attrs) ? inner_.visitFile(file, attrs) : FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			boolean hidden = hiddenDirs_.remove(dir);
			return hidden && (e == null) ? FileVisitResult.CONTINUE : inner_.postVisitDirectory(dir, e);
		}
	}


	/**
	 * A FileVisitor which skips the directories a copy has written to
	 * so that a link inside the source tree into the copy target cannot make the copy
	 * depend on its output.
	 * Package-private for tests, which replace the file access by a realPath function.
	 */
	static class SkipOutputProxy extends ProxyVisitor
	{
		private final Set<Path> outputDirs_;
		private final XFunction<FilePath,Path,IOException> realPath_;

		public SkipOutputProxy(FileVisitor<FilePath> inner, Set<Path> outputDirs)
		{
			this(inner, outputDirs, dir -> dir.toNioPath().toRealPath());
		}

		/**
		 * @param outputDirs the real paths of the directories the copy has written to.
		 * 		The copy adds to the set while it runs.
		 */
		SkipOutputProxy(FileVisitor<FilePath> inner, Set<Path> outputDirs, XFunction<FilePath,Path,IOException> realPath)
		{
			super(inner);
			outputDirs_ = outputDirs;
			realPath_	= realPath;
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			return outputDirs_.contains(realPath_.apply(dir)) ?
				FileVisitResult.SKIP_SUBTREE :
				inner_.preVisitDirectory(dir, attrs);
		}
	}


	/**
	 * Treats links as files: call visitFile of the inner visitor for
	 * symbolic links or junctions, and does not descend into them.
	 * Package-private for tests, which replace the file access by a function to read attributes.
	 */
	static class LinksAsFileProxy extends ProxyVisitor
	{
		private final XFunction<FilePath,BasicFileAttributes,IOException> readAttrsNoFollowLinks_;

		public LinksAsFileProxy(FileVisitor<FilePath> inner)
		{
			this(inner, file -> Files.readAttributes(file.toNioPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
		}

		LinksAsFileProxy(FileVisitor<FilePath> inner, XFunction<FilePath,BasicFileAttributes,IOException> readAttrsNoFollowLinks)
		{
			super(inner);
			readAttrsNoFollowLinks_ = readAttrsNoFollowLinks;
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			if (!FilePath.EntryType.of(attrs).isLink())
				return inner_.preVisitDirectory(dir, attrs);
			FileVisitResult result = inner_.visitFile(dir, attrs);
			return result == FileVisitResult.CONTINUE ? FileVisitResult.SKIP_SUBTREE : result;
		}

		/**
		 * The JDK tree walk opens a junction like a directory before it calls preVisitDirectory.
		 * If the junction's target is missing, opening fails and the junction is reported to
		 * visitFileFailed.
		 */
		@Override
		public FileVisitResult visitFileFailed(FilePath file, IOException e) throws IOException
		{
			BasicFileAttributes attrs = readLinkAttributes(file);
			return attrs != null ? inner_.visitFile(file, attrs) : inner_.visitFileFailed(file, e);
		}

		/**
		 * Returns the attributes if file is a link, else null.
		 */
		private BasicFileAttributes readLinkAttributes(FilePath file)
		{
			try
			{
				BasicFileAttributes attrs = readAttrsNoFollowLinks_.apply(file);
				return FilePath.EntryType.of(attrs).isLink() ? attrs : null;
			}
			catch (IOException e)
			{
				return null;
			}
		}
	}


	/**
	 * Reports a Junction which leads to a directory the tree walk is currently inside:
	 * The walk sees a junction as directory and would therefore descend endlessly.
	 * Reports a FileSystemLoopException to visitFileFailed. The junction is never
	 * entered: If visitFileFailed returns CONTINUE, the walk skips the junction (SKIP_SUBTREE),
	 * other results are passed on.
	 * Package-private for tests, which replace the file access by a realPath function.
	 */
	static class JunctionLoopProxy extends ProxyVisitor
	{
		private final Deque<Path> realDirs_ = new ArrayDeque<>();
		private final XFunction<FilePath,Path,IOException> realPath_;

		public JunctionLoopProxy(FileVisitor<FilePath> visitor)
		{
			this(visitor, dir -> dir.toNioPath().toRealPath());
		}

		JunctionLoopProxy(FileVisitor<FilePath> visitor, XFunction<FilePath,Path,IOException> realPath)
		{
			super(visitor);
			realPath_ = realPath;
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			boolean isJunction = FilePath.EntryType.of(attrs) == FilePath.EntryType.JUNCTION;
			Path real = realDirs_.isEmpty() || isJunction ?
				realPath_.apply(dir) :										// the root, or the target of a junction
				realDirs_.peek().resolve(dir.toNioPath().getFileName());	// an ordinary directory: skip file access

			if (isJunction && realDirs_.contains(real))
			{
				// don't accept CONTINUE from the inner visitor, since this would enter the junction
				FileVisitResult result = inner_.visitFileFailed(dir, new FileSystemLoopException(dir.toString()));
				return result == FileVisitResult.CONTINUE ? FileVisitResult.SKIP_SUBTREE : result;
			}

			realDirs_.push(real);
			FileVisitResult result = inner_.preVisitDirectory(dir, attrs);
			if (result == FileVisitResult.SKIP_SUBTREE || result == FileVisitResult.SKIP_SIBLINGS)
				realDirs_.pop();
			return result;
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			realDirs_.pop();
			return inner_.postVisitDirectory(dir, e);
		}
	}


	/**
	 * @return a string representation of this FileTree.
	 */
	@Override
	public String toString()
	{
		return "Tree[" + root_ + ']';
	}
}
