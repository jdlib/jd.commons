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
import java.io.UncheckedIOException;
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
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.function.UncheckedException;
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
 * <li>{@link #setIncludeRoot(boolean) include} or {@link #setExcludeRoot() exclude} the root
 * <li>only consist of the paths which match a {@link FileTree#addFilter(BiPredicate) filter}
 * <li>include traversal {@link #setOptions(FileVisitOption...) FileVisitOption options}, i.e.
 * 		whether to follow symbolic links (by default links are not followed).
 * <li>only include descendants up to a certain {@link #setMaxDepth(int) directory depth}
 * </ul>
 * <p>
 * FileTree allows you to visit or stream the FilePaths contained in the tree,
 * or apply bulk operations like delete, copy to the members of the tree.
 */
public class FileTree implements Cloneable
{
	private final FilePath root_;
	private int maxDepth_ = Integer.MAX_VALUE;
	private boolean includeRoot_ = true;
	private BiPredicate<FilePath,BasicFileAttributes> filter_;
	private Set<FileVisitOption> options_ = Set.of();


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
		return new FileTree(root);
	}


	/**
	 * Creates a new FileTree.
	 * @param root the root, not null
	 */
	protected FileTree(FilePath root)
	{
		root_ = Check.notNull(root, "root");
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
	 * @see #setMaxDepth(int)
	 */
	public int getMaxDepth()
	{
		return maxDepth_;
	}


	/**
	 * Sets the maximum depth of directories to traverse.
	 * @param value a depth value, must be &gt;= 0
	 * @return this
	 * @see #getMaxDepth()
	 */
	public FileTree setMaxDepth(int value)
	{
		Check.value(value, "maxDepth").greaterEq(0);
		maxDepth_ = value;
		return this;
	}


	/**
	 * Returns the FileVisitOptions of this tree.
	 * By default they are empty.
	 * The options control how the tree is traversed:
	 * If the options do not contain the {@link FileVisitOption#FOLLOW_LINKS FOLLOW_LINKS} option
	 * then symbolic links are not followed.
	 * @return the options
	 * @see #setOptions(FileVisitOption...)
	 */
	public Set<FileVisitOption> getOptions()
	{
		return options_;
	}


	/**
	 * Sets the FileVisitOptions of this tree.
	 * @param options the options, not null
	 * @return this
	 * @see #getOptions()
	 */
	public FileTree setOptions(FileVisitOption... options)
	{
		Set<FileVisitOption> set = Set.of(Check.notNull(options, "options"));
		return setOptions(set);
	}


	/**
	 * Sets the FileVisitOptions of this tree.
	 * @param options the options, not null
	 * @return this
	 * @see #getOptions()
	 */
	public FileTree setOptions(Set<FileVisitOption> options)
	{
		options_ = Check.notNull(options, "options");
		return this;
	}


	/**
	 * Sets the options of this FileTree to {@link FileVisitOption#FOLLOW_LINKS}.
	 * @return this
	 * @see #setOptions(FileVisitOption...)
	 */
	public FileTree setFollowLinks()
	{
		return setOptions(FileVisitOption.FOLLOW_LINKS);
	}


	/**
	 * @return if this tree reports the root when {@link #accept(FileVisitor) visited} or {@link #apply(XFunction) streamed}.
	 */
	public boolean getIncludeRoot()
	{
		return includeRoot_;
	}


	/**
	 * Sets that the root is not reported when {@link #accept(FileVisitor) visited} or {@link #apply(XFunction) streamed}.
	 * @return this
	 */
	public FileTree setExcludeRoot()
	{
		return setIncludeRoot(false);
	}


	/**
	 * Sets that the root is reported when {@link #accept(FileVisitor) visited} or {@link #apply(XFunction) streamed}.
	 * @param value true if it should be included
	 * @return this
	 */
	public FileTree setIncludeRoot(boolean value)
	{
		includeRoot_ = value;
		return this;
	}


	/**
	 * @return the filter set on this FileTree or null if no filter is set.
	 */
	public BiPredicate<FilePath,BasicFileAttributes> getFilter()
	{
		return filter_;
	}


	/**
	 * Adds a new filter for regular files to this FileTree.
	 * The filter is only applied  to regular files, all other paths, especially directories, are not filtered.
	 * @param newFilter a filter, not null
	 * @return this
	 * @see #addFilter(BiPredicate)
	 * @see #getFilter()
	 */
	public FileTree addFileFilter(BiPredicate<FilePath,BasicFileAttributes> newFilter)
	{
		Check.notNull(newFilter, "filter");
		return addFilter((fp,attrs) -> !attrs.isRegularFile() || newFilter.test(fp,attrs));
	}


	/**
	 * Adds a new filter for directories to this FileTree. The filter is only applied
	 * to directories, all other paths are not filtered.
	 * Note that if a directory does not match the filter, its subtree is still processed
	 * (i.e. forwarded to a visitor or contained in the result stream).
	 * To skip a whole subtree you need to use a {@link #accept(FileVisitor) visitor} instead
	 * and implement {@link FileVisitor#preVisitDirectory(Object, BasicFileAttributes)} accordingly.
	 * @param newFilter a filter, not null
	 * @return this
	 * @see #addFilter(BiPredicate)
	 * @see #getFilter()
	 */
	public FileTree addDirFilter(BiPredicate<FilePath,BasicFileAttributes> newFilter)
	{
		Check.notNull(newFilter, "filter");
		return addFilter((fp,attrs) -> !attrs.isDirectory() || newFilter.test(fp,attrs));
	}


	/**
	 * Adds a new filter to the existing filter of this tree.
	 * Note that if a directory does not match the filter, its subtree is still processed
	 * (i.e. forwarded to a visitor or contained in the result stream).
	 * To skip a whole subtree you need to use a {@link #accept(FileVisitor) visitor} instead
	 * and implement {@link FileVisitor#preVisitDirectory(Object, BasicFileAttributes)} accordingly.
	 * @param newFilter a filter, not null
	 * @return this
	 * @see #getFilter()
	 */
	public FileTree addFilter(BiPredicate<FilePath,BasicFileAttributes> newFilter)
	{
		Check.notNull(newFilter, "newFilter");
		filter_  = filter_ != null ? filter_.and(newFilter) : newFilter;
		return this;
	}


	/**
	 * Clears the filter of this tree.
	 * @return this
	 */
	public FileTree clearFilter()
	{
		filter_ = null;
		return this;
	}


	//------------------------
	// Operations
	//------------------------


	/**
	 * Recursively walks this file tree and invokes the visitor for each path encountered.
	 * Tree traversal is depth-first, using the {@link #getOptions() options},
	 * {@link #getMaxDepth() max depth}, {@link #getIncludeRoot() root inclusion} and
	 * {@link #getFilter() filter settings} of this tree to enumerate its members.
	 * @param visitor a visitor, not null
	 * @throws IOException if an I/O error occurs
	 */
	public void accept(FileVisitor<FilePath> visitor) throws IOException
	{
		Check.notNull(visitor, "visitor");
		walk(visitor, null);
	}


	/**
	 * Walks the tree. Root inclusion and filter are applied here.
	 * @param visitor a visitor
	 * @param outer optional outermost wrapper around the whole visitor chain: It sees every
	 * 		every visited path
	 * @throws IOException
	 */
	private void walk(FileVisitor<FilePath> visitor, UnaryOperator<FileVisitor<FilePath>> outer) throws IOException
	{
		if (!includeRoot_)
			visitor = new SkipRootProxy(visitor);
		if (filter_ != null)
			visitor = new FilterProxy(visitor);
		if (outer != null)
			visitor = outer.apply(visitor);
		Files.walkFileTree(root_.toNioPath(), options_, maxDepth_, new VisitorAdapter(visitor));
	}


	/**
	 * Allows you to copy the FileTree. It returns a FileTarget object to specify the target location
	 * and then copies the tree, obeying filters, to the new location.
	 * If the root is included (the default) it is copied to {@code target/<root name>}, where the name
	 * is taken from the absolute, normalized root path (so {@code .} is named after the working directory).
	 * If the root is excluded its contents are copied into the target.
	 * <p>
	 * The copy operation fails with an IllegalStateException if the root has no name,
	 * like {@code /} or {@code C:\} and is be included.
	 * </ul>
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
	 * {@link FileVisitOption#FOLLOW_LINKS} is set, and broken links) is copied as link,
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
		if (!includeRoot_)
			return target;
		String name = root_.toAbsolutePath().normalize().getName();
		if (name.isEmpty())
			throw new IllegalStateException("root " + root_ + " has no name, use setExcludeRoot()");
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
				Files.setLastModifiedTime(targetResolve(dir).toNioPath(), Files.getLastModifiedTime(dir.toNioPath()));
			return FileVisitResult.CONTINUE;
		}

		private FilePath targetResolve(FilePath path)
		{
			// the walked paths start with root_, so the relative part never contains ".."
			return rootTarget_.resolve(root_.relativize(path));
		}
	}


	/**
	 * Recursively walks this file tree and deletes the files included in this tree.
	 * Delete does not support FileVisitOption.FOLLOW_LINKS, if it is set an IllegalStateException is thrown.
	 * @return the number of deleted files and directories
	 * @throws IOException if an I/O error occurs
	 * @throws IllegalStateException if FOLLOW_LINKS is set.
	 * @see Files#walkFileTree(Path, FileVisitor)
	 */
	public int delete() throws IOException
	{
		if (options_.contains(FileVisitOption.FOLLOW_LINKS))
			throw new IllegalStateException("delete does not support FileVisitOption.FOLLOW_LINKS");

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
			if (file.deleteIfExists())
				count_++;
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

			if (filter_ == null || dir.children().isEmpty())
			{
				if (dir.deleteIfExists())
					count_++;
			}
			return FileVisitResult.CONTINUE;
		}
	}


	/**
	 * Passes a Stream of the members of this tree, to a function and returns its result.
	 * The stream is closed when the function returns.
	 * Tree traversal is depth-first, using the {@link #getOptions() options},
	 * {@link #getMaxDepth() max depth}, {@link #getIncludeRoot() root inclusion} and
	 * {@link #getFilter() filter settings} of this tree to enumerate its members.
	 * @throws IOException if an I/O error occurs
	 * @return the stream
	 */
	public <T> T apply(XFunction<Stream<FilePath>,T,IOException> fn) throws IOException
	{
		Check.notNull(fn, "fn");

		// return early for a non-existent root, Files.walk would fail
		Path rootPath = root_.toNioPath();
		if (!Files.exists(rootPath))
			return fn.apply(Stream.empty());

		try (Stream<Path> walk = Files.walk(rootPath, maxDepth_, options_.toArray(FileVisitOption[]::new)))
		{
			Stream<FilePath> stream = walk.map(FilePath::of);
			if (!includeRoot_)
				stream = stream.filter(fp -> !root_.equals(fp));
			if (filter_ != null)
				stream = stream.filter(buildStreamFilter());
			return fn.apply(stream);
		}
		catch (UncheckedIOException e)
		{
			throw e.getCause();
		}
	}


	private Predicate<FilePath> buildStreamFilter()
	{
		boolean followLinks = options_.contains(FileVisitOption.FOLLOW_LINKS);
		return followLinks ?
			path -> filter_.test(path, readAttributesFollowLinks(path)) :
			path -> filter_.test(path, readAttributesNoFollowLinks(path));
	}


	private static BasicFileAttributes readAttributesFollowLinks(FilePath path)
	{
		try
		{
			return Files.readAttributes(path.toNioPath(), BasicFileAttributes.class);
		}
		catch (IOException e)
		{
			// fallback
			return readAttributesNoFollowLinks(path);
		}
	}


	private static BasicFileAttributes readAttributesNoFollowLinks(FilePath path)
	{
		try
		{
			return Files.readAttributes(path.toNioPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
		}
		catch (IOException e)
		{
			throw UncheckedException.wrap(e);
		}
	}


	/**
	 * @return the members of this tree as list.
	 * @throws IOException if an I/O error occurs
	 */
	public List<FilePath> toList() throws IOException
	{
		return apply(stream -> stream.collect(Collectors.toList()));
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


	// a FileVisitor which forwards to another visitor for all paths which match a filter
	// package-private for tests
	class FilterProxy extends ProxyVisitor
	{
		private final Set<FilePath> filteredDirectories_ = new HashSet<>();

		public FilterProxy(FileVisitor<FilePath> inner)
		{
			super(inner);
		}

		private boolean filter(FilePath fp,  BasicFileAttributes attrs) throws IOException
		{
			return filter_.test(fp, attrs);
		}

		@Override
		public FileVisitResult preVisitDirectory(FilePath dir, BasicFileAttributes attrs) throws IOException
		{
			if (filter(dir, attrs))
				return inner_.preVisitDirectory(dir, attrs);
			else
			{
				filteredDirectories_.add(dir);
				return FileVisitResult.CONTINUE; // filter does not skip subtrees
			}
		}

		@Override
		public FileVisitResult visitFile(FilePath file, BasicFileAttributes attrs) throws IOException
		{
			return filter(file, attrs) ? inner_.visitFile(file, attrs) : FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult postVisitDirectory(FilePath dir, IOException e) throws IOException
		{
			boolean filtered = filteredDirectories_.remove(dir);
			return filtered && (e == null) ? FileVisitResult.CONTINUE : inner_.postVisitDirectory(dir, e);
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
	 * @return a clone of this FileTree.
	 */
	@Override
	public FileTree clone()
	{
		try
		{
			return (FileTree)super.clone();
		}
		catch (CloneNotSupportedException e)
		{
			throw new InternalError(e);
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
