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
import java.nio.file.CopyOption;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.function.XPredicate;
import jd.commons.util.Holder;


/**
 * FileTree represents the tree of files defined by a root file
 * and all of its descendant files.
 * <p>
 * It can be created from a {@link #of(FilePath) FilePath}, {@link #of(Path) Path} or {@link #of(File) File}.
 * <p>
 * A FileTree can be restricted to
 * <ul>
 * <li>{@link #excludeRoot() exclude} the root
 * <li>only consist of the files and directories which match a {@link #filterFiles(Predicate) file filter}
 * 		or {@link #filterDirs(Predicate) directory filter}
 * <li>{@link #excludeDirs() exclude directories}, so that it consists of files and links only
 * <li>{@link #pruneDirs(Predicate) prune directories} together with their subtrees
 * <li>{@link #followLinks() follow symbolic links} (by default links are not followed).
 * <li>only include descendants up to a certain {@link #maxDepth(int) directory depth}
 * </ul>
 * <p>
 * FileTree allows you to {@link #accept(Visitor) visit}, {@link #toList() list} or {@link #findFirst(Predicate) search}
 * the members of the tree, or apply bulk operations like {@link #delete() delete} and {@link #copy(CopyOption...) copy} to them.
 * Each member is described by an {@link Entry}: its path, its path relative to the root, its depth and its attributes.
 * Every operation sees the same members, so {@link #toList()} previews what copy and delete act on.
 * <p>
 * A FileTree is immutable: every configuration method returns a new tree, and
 * one tree can be used for several operations and from several threads.
 * <pre>{@code
 * FileTree txtFiles = FileTree.of(dir).filterFiles(e -> e.getName().endsWith(".txt"));
 * txtFiles.copy().to(target);
 * List<FilePath> list = txtFiles.excludeRoot().toList(); // txtFiles itself includes the root
 * }</pre>
 */
public class FileTree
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
		Predicate<Entry> fileFilter;
		Predicate<Entry> dirFilter;
		Predicate<Entry> pruneDirs;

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
	 * Returns a tree which follows symbolic links and Windows junctions when it is traversed,
	 * like {@link FileVisitOption#FOLLOW_LINKS}. Without it, both are leaves of the tree.
	 * @return a new tree
	 * @see #getFollowLinks()
	 */
	@CheckReturnValue
	public FileTree followLinks()
	{
		return with(s -> s.followLinks = true);
	}


	/**
	 * @return if the root is a member of this tree. By default it is.
	 * @see #excludeRoot()
	 */
	public boolean getIncludeRoot()
	{
		return spec_.includeRoot;
	}


	/**
	 * Returns a tree whose root is no member: operations act on the content of the root.
	 * If the root is a symbolic link or junction to a directory, the tree then consists of the content
	 * of that directory, reported below the root: list, copy and delete act on the content, and keep the link.
	 * Only the root link is followed this way.
	 * An error opening or reading the excluded root is still reported, like any error.
	 * @return a new tree
	 */
	@CheckReturnValue
	public FileTree excludeRoot()
	{
		return with(s -> s.includeRoot = false);
	}


	/**
	 * @return the filter for entries which are no directories, or null if it has none.
	 * @see #filterFiles(Predicate)
	 */
	public Predicate<Entry> getFileFilter()
	{
		return spec_.fileFilter;
	}


	/**
	 * Returns a tree with an additional filter for all entries which are not directories:
	 * regular files, symbolic links, junctions and other entries. Directories are not filtered.
	 * If the tree {@link #followLinks() follows links}, a link to a directory is a directory.
	 * If filterFiles is called several times, an entry must match each filter.
	 * Example:
	 * <pre>{@code
	 * FileTree.of(dir).filterFiles(e -> e.getName().endsWith(".txt"))
	 * }</pre>
	 * @param filter a filter, not null
	 * @return a new tree
	 * @see #getFileFilter()
	 */
	@CheckReturnValue
	public FileTree filterFiles(Predicate<Entry> filter)
	{
		Check.notNull(filter, "filter");
		return with(s -> s.fileFilter = and(s.fileFilter, filter));
	}


	/**
	 * @return the filter for directories, or null if it has none.
	 * @see #filterDirs(Predicate)
	 */
	public Predicate<Entry> getDirFilter()
	{
		return spec_.dirFilter;
	}


	/**
	 * Returns a tree with an additional filter for directories. All other entries, including links and junctions,
	 * are not filtered. A directory which does not match the filter is no member, but its subtree is still walked:
	 * its content can be members. To prune a whole subtree use {@link #pruneDirs(Predicate)}, to exclude all directories
	 * use {@link #excludeDirs()}. If filterDirs is called several times, a directory must match each filter.
	 * @param filter a filter, not null
	 * @return a new tree
	 * @see #getDirFilter()
	 */
	@CheckReturnValue
	public FileTree filterDirs(Predicate<Entry> filter)
	{
		Check.notNull(filter, "filter");
		return with(s -> s.dirFilter = and(s.dirFilter, filter));
	}


	private static Predicate<Entry> and(Predicate<Entry> existing, Predicate<Entry> added)
	{
		return existing != null ? existing.and(added) : added;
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
	 * <li>{@link #toList()} and {@link #accept(Visitor)} report no directories
	 * <li>{@link #copy(CopyOption...)} creates a directory in the target only when it copies a file into it
	 * <li>{@link #delete()} deletes no directories
	 * </ul>
	 * Example: copy the .txt files below src, creating only the directories which contain such files:
	 * <pre>{@code
	 * FileTree.of(src).excludeDirs().filterFiles(e -> e.getName().endsWith(".txt")).copy().to(target);
	 * }</pre>
	 * @return a new tree
	 */
	@CheckReturnValue
	public FileTree excludeDirs()
	{
		return with(s -> s.excludeDirs = true);
	}


	/**
	 * @return the predicate which decides which directories are pruned, or null if no directories are pruned.
	 * @see #pruneDirs(Predicate)
	 */
	public Predicate<Entry> getPruneDirs()
	{
		return spec_.pruneDirs;
	}


	/**
	 * Returns a tree which prunes the directories the predicate accepts, together with everything below them:
	 * they are not traversed and are no members of the tree. Copy leaves them out, delete leaves them
	 * (and the directories which contain them) in place.
	 * The predicate is tested for every directory the traversal would enter, for a directory at the depth limit,
	 * and for junctions also when the tree does not follow links, so that a pruned junction is no member either.
	 * If the tree follows links, it is also tested for a link which can't be followed because it loops or its target
	 * is missing: the entry then describes the link itself, and a pruned one causes no error.
	 * It is never tested for the root. If pruneDirs is called several times, a directory is pruned
	 * if any of the predicates accepts it.
	 * Example:
	 * <pre>{@code
	 * FileTree.of(project).pruneDirs(e -> e.getName().equals(".git")).copy().to(backup);
	 * }</pre>
	 * @param prune a predicate which returns true for directories to prune, not null
	 * @return a new tree
	 * @see #getPruneDirs()
	 */
	@CheckReturnValue
	public FileTree pruneDirs(Predicate<Entry> prune)
	{
		Check.notNull(prune, "prune");
		return with(s -> s.pruneDirs = s.pruneDirs != null ? s.pruneDirs.or(prune) : prune);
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
	 * Walks this tree depth-first and reports its members to the visitor, see {@link Visitor}.
	 * The members follow from the {@link #getFollowLinks() link handling}, {@link #getMaxDepth() max depth},
	 * {@link #getIncludeRoot() root inclusion}, {@link #getFileFilter() file} and {@link #getDirFilter() directory filters},
	 * {@link #getExcludeDirs() excluded} and {@link #getPruneDirs() pruned directories} of this tree.
	 * If the root does not exist, the tree is empty and the visitor is not called.
	 * Since Visitor has one abstract method, a lambda can visit the members:
	 * <pre>{@code
	 * tree.accept(e -> System.out.println(e.getRelativePath()));
	 * }</pre>
	 * @param visitor a visitor, not null
	 * @throws IOException if an I/O error occurs, or the visitor throws it
	 */
	public void accept(Visitor visitor) throws IOException
	{
		Check.notNull(visitor, "visitor");
		if (!isRootMissing())
			walk(visitor, null);
	}


	/**
	 * Returns the first member which the predicate accepts, in the order of {@link #accept(Visitor)}.
	 * The walk ends when it is found.
	 * @param predicate a predicate, not null
	 * @return the entry of the member, or empty if no member matches
	 * @throws IOException if an I/O error occurs before the member is found
	 */
	public Optional<Entry> findFirst(Predicate<Entry> predicate) throws IOException
	{
		Check.notNull(predicate, "predicate");
		if (isRootMissing())
			return Optional.empty();
		Holder<Entry> found = new Holder<>();
		Holder<FileTreeWalk> walk = new Holder<>();
		walk.set(new FileTreeWalk(this, entry -> {
			if (predicate.test(entry)) // stop() ends the walk before another visit
			{
				found.set(entry);
				walk.get().stop();
			}
		}));
		walk.get().run();
		return found.toOptional();
	}


	/**
	 * Returns if the root is missing: then the tree is empty, and every operation does nothing.
	 * A broken link exists as link. Unlike {@link FilePath#existsNoFollowLinks()} this is false if the
	 * root can't be read, for example when access is denied: then the operation runs and reports the error.
	 */
	boolean isRootMissing()
	{
		return root_.getEntryType() == FilePath.EntryType.NOT_FOUND;
	}


	/**
	 * Walks the tree, see {@link FileTreeWalk}.
	 * @param ignore null, or ignores the directories it accepts: they are not reported, and not walked
	 */
	void walk(Visitor visitor, XPredicate<FilePath,IOException> ignore) throws IOException
	{
		new FileTreeWalk(this, visitor).ignore(ignore).run();
	}


	/**
	 * Allows you to copy the FileTree. It returns a FileTarget object to specify the target location
	 * and then copies the tree, obeying filters, to the new location.
	 * If the root is included (the default) it is copied to {@code target/<root name>}, where the name
	 * is taken from the absolute, normalized root path (so {@code .} is named after the working directory).
	 * If the root is excluded its contents are copied into the target.
	 * {@link #pruneDirs(Predicate) Pruned directories} are not copied. If the tree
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
	 * The target itself may be reached through a link. Below the target the copy merges into existing
	 * directories, but never writes through a symbolic link or junction, which could lead outside the target:
	 * if a link or a file is where the copy needs a directory, the copy fails with a {@link FileSystemException}.
	 * A directory where the copy writes a file is never replaced, even with {@link StandardCopyOption#REPLACE_EXISTING}:
	 * the copy fails with a {@link FileSystemException} too.
	 * <p>
	 * The copy follows the same links the walk: a symbolic link which is not followed (all links unless
	 * {@link #followLinks()} is set, and broken links) is copied as link,
	 * with its target unchanged. On Windows this requires the privilege to create symbolic links.
	 * A followed link to a directory is copied as directory.
	 * A Windows junction is a leaf like a symbolic link unless the tree follows links, but the copy can't recreate it:
	 * a junction which is a member of the tree makes the copy fail with a {@link FileSystemException}. Exclude it with
	 * a {@link #filterFiles(Predicate) filter} or {@link #pruneDirs(Predicate) pruneDirs}, or follow links to copy its content.
	 * A followed link or junction which leads to a directory the walk is inside (a loop) makes the copy fail
	 * with a {@link FileSystemLoopException}, a followed junction whose target is missing with a {@link NoSuchFileException}.
	 * <p>
	 * An entry which is neither a directory, a regular file nor a link, like a device, a named pipe, a socket,
	 * or on Windows a file reparse point such as an app execution alias, makes the copy fail with a {@link FileSystemException}
	 * before it is opened: copying a named pipe would block. Exclude such entries with a filter, for example
	 * {@code filterFiles(e -> e.getType() != FilePath.EntryType.OTHER)}.
	 * <p>
	 * A file which exists in the target makes the copy fail with a {@link java.nio.file.FileAlreadyExistsException}, unless an option says otherwise:
	 * {@link StandardCopyOption#REPLACE_EXISTING} replaces it, {@link TreeCopyOption#SKIP_EXISTING} keeps it.
	 * Both apply to files, links and other entries in the target. A directory in the place of a file still makes the copy fail.
	 * <p>
	 * With {@link StandardCopyOption#COPY_ATTRIBUTES} a directory the copy creates gets the attributes of its source
	 * directory, including its last modified time after its content is copied. A directory which already exists in the target
	 * keeps its attributes. A parent which the copy creates for a directory the tree does not contain gets none from the source.
	 * <p>
	 * Files copied before any failure stay in the target.
	 * @param options the copy options. The builder keeps a copy of the array.
	 * @return the FileTarget builder
	 * @throws IllegalArgumentException if the tree {@link #followLinks() follows links} and the options contain
	 * 		{@link LinkOption#NOFOLLOW_LINKS}: the copy follows the same links as the walk, or if the options contain
	 * 		both {@link StandardCopyOption#REPLACE_EXISTING} and {@link TreeCopyOption#SKIP_EXISTING}
	 */
	@CheckReturnValue
	public FileTarget copy(CopyOption... options)
	{
		return new FileTreeCopy(this, options);
	}


	/**
	 * Recursively walks this file tree and deletes its members. Links and junctions are deleted,
	 * not their targets, except for an {@link #excludeRoot() excluded} root link: then the content of
	 * the directory it leads to is deleted and the link stays. A directory is deleted after its contents. On Windows, entries with
	 * the read-only attribute are deleted too. If the tree
	 * {@link #pruneDirs(Predicate) prunes directories}, pruned directories and the directories which contain them stay.
	 * <p>
	 * A tree with a filter can only be deleted if it {@link #excludeDirs() excludes directories},
	 * so that the delete never deletes a directory. Without that it would be unclear which directories
	 * to delete: a {@link #filterFiles(Predicate) file filter} accepts all directories,
	 * a {@link #filterDirs(Predicate) directory filter} accepts all files. Example:
	 * <pre>{@code
	 * FileTree.of(dir).excludeDirs().filterFiles(e -> e.getName().endsWith(".tmp")).delete();
	 * }</pre>
	 * The same holds for a tree with a {@link #maxDepth(int) max depth}: the directories at the depth limit
	 * are not entered, so they could not be deleted. With {@link FileTree#excludeDirs()} the delete deletes
	 * the files up to the depth itself.
	 * Delete does not support {@link #followLinks()}.
	 * <p>
	 * Delete refuses a tree whose root is a file system root, like {@code /} or {@code C:\},
	 * before it deletes anything, whatever the other settings: an excluded root, a filter or a max depth
	 * would still expose everything below it. This also holds for a root which leads to a file system root
	 * through {@code ..}, a link or a junction, unless the root is a link and included: then only the link is deleted.
	 * <p>
	 * An entry which can't be deleted, or a directory which can't be read, does not stop the delete:
	 * it goes on with the other members and keeps the directories which contain a failed entry.
	 * Then it throws the failure: a single one as is, several as {@link FileSystemException} which carries
	 * the first 64 as {@link Throwable#getSuppressed() suppressed} exceptions.
	 * <p>
	 * The delete is not safe against a concurrent change of the tree: if another process replaces a directory
	 * by a link while the delete walks the tree, the delete may follow the link and delete outside the tree.
	 * Delete only trees which no untrusted process can write to. {@link java.nio.file.SecureDirectoryStream},
	 * which would prevent this, is not available on all file systems, for example not on Windows.
	 * @return the number of deleted files and directories
	 * @throws IOException if any member could not be deleted or read
	 * @throws IllegalStateException if the tree follows links, or has a filter or a max depth but does not exclude directories,
	 * 		or if its root is a file system root
	 */
	public int delete() throws IOException
	{
		return new FileTreeDelete(this).run();
	}


	/**
	 * Returns the paths of the members of this tree as list, in the order of {@link #accept(Visitor)}.
	 * @return the list, empty if the root does not exist
	 * @throws IOException if an I/O error occurs
	 */
	public List<FilePath> toList() throws IOException
	{
		List<FilePath> list = new ArrayList<>();
		accept(entry -> list.add(entry.getPath()));
		return list;
	}


	/**
	 * Options of {@link FileTree#copy(CopyOption...)} in addition to the {@link StandardCopyOption standard ones}.
	 */
	public enum TreeCopyOption implements CopyOption
	{
		/**
		 * Keeps a file, link or other entry which exists in the target, instead of failing like a copy without options,
		 * or replacing it like {@link StandardCopyOption#REPLACE_EXISTING}. A directory in the place of a file
		 * still makes the copy fail. Contradicts REPLACE_EXISTING.
		 */
		SKIP_EXISTING
	}


	/**
	 * Describes an entry of a tree walk. The attributes are those the walk read: if the tree
	 * {@link #followLinks() follows links}, a link which leads somewhere has the attributes and the type of its target.
	 */
	public static final class Entry
	{
		private final FilePath path_;
		private final FilePath root_;
		private final int depth_;
		private final BasicFileAttributes attrs_;
		private final FilePath.EntryType type_;


		Entry(FilePath path, FilePath root, int depth, BasicFileAttributes attrs)
		{
			path_  = path;
			root_  = root;
			depth_ = depth;
			attrs_ = attrs;
			type_  = FilePath.EntryType.of(attrs);
		}


		/**
		 * @return the path. It starts with the root of the tree, also if an excluded root link was followed.
		 */
		public FilePath getPath()
		{
			return path_;
		}


		/**
		 * @return the path relative to the root of the tree. It is empty for the root, and never contains "..".
		 */
		public FilePath getRelativePath()
		{
			return root_.relativize(path_);
		}


		/**
		 * @return the name of the entry, see {@link FilePath#getName()}
		 */
		public String getName()
		{
			return path_.getName();
		}


		/**
		 * @return the depth: 0 for the root, 1 for its children, and so on
		 */
		public int getDepth()
		{
			return depth_;
		}


		/**
		 * @return if this is the root of the tree
		 */
		public boolean isRoot()
		{
			return depth_ == 0;
		}


		/**
		 * @return the type of the entry. Without {@link FileTree#followLinks()} it is the entry itself, so a link is
		 * 		{@link FilePath.EntryType#SYMBOLIC_LINK} or {@link FilePath.EntryType#JUNCTION}. With it, a link which
		 * 		leads somewhere has the type of its target, and only a broken link is a link.
		 */
		public FilePath.EntryType getType()
		{
			return type_;
		}


		/**
		 * @return if the entry is a directory of the tree: a directory, or a followed link or junction to one
		 */
		public boolean isDirectory()
		{
			return type_ == FilePath.EntryType.DIRECTORY;
		}


		/**
		 * @return the attributes the walk read
		 */
		public BasicFileAttributes getAttributes()
		{
			return attrs_;
		}


		@Override
		public String toString()
		{
			return path_.toString();
		}
	}


	/**
	 * Receives the members of a tree walk, see {@link FileTree#accept(Visitor)}.
	 * <ul>
	 * <li>{@link #visit(Entry)} is called for each member, a directory before its content.
	 * <li>{@link #exit(Entry)} is called after the content of each member directory, so visit and exit pair up
	 * 		for every entry whose {@link Entry#isDirectory()} is true. A directory at the depth limit has no content.
	 * 		A link or junction which is not followed is no directory: it gets no exit.
	 * <li>{@link #failed(FilePath, IOException)} is called for each error, also for an entry which is no member,
	 * 		like a hidden directory or an excluded root. By default it throws the error, which ends the walk.
	 * 		If it returns, the walk goes on. An error while reading a directory comes before that directory's exit.
	 * <li>{@link #pruned(Entry)} is called for each directory which {@link FileTree#pruneDirs(Predicate)} prunes.
	 * </ul>
	 * The walk is depth-first. The order of siblings is that of the file system, and is unspecified.
	 * The walk can't be steered from the visitor: which entries it reaches is decided by the tree alone,
	 * so that every operation sees the same members. To end a search early, use {@link FileTree#findFirst(Predicate)}.
	 */
	@FunctionalInterface
	public interface Visitor
	{
		/**
		 * Called for each member.
		 * @param entry the member
		 * @throws IOException if the visitor fails: it ends the walk
		 */
		void visit(Entry entry) throws IOException;


		/**
		 * Called after the content of a member directory.
		 * @param dir the directory
		 * @throws IOException if the visitor fails: it ends the walk
		 */
		default void exit(Entry dir) throws IOException
		{
		}


		/**
		 * Called for an error: a path whose attributes can't be read, a directory which can't be opened or read,
		 * or with {@link FileTree#followLinks()} a link which leads to a directory the walk is inside
		 * ({@link java.nio.file.FileSystemLoopException}). The default implementation throws the error, which ends the walk.
		 * @param path the path
		 * @param e the error
		 * @throws IOException to end the walk
		 */
		default void failed(FilePath path, IOException e) throws IOException
		{
			throw e;
		}


		/**
		 * Called for a directory which {@link FileTree#pruneDirs(Predicate)} prunes: it is no member, and its content is not walked.
		 * @param dir the directory
		 * @throws IOException if the visitor fails: it ends the walk
		 */
		default void pruned(Entry dir) throws IOException
		{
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
