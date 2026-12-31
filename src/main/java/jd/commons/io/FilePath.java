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


import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.Charset;
import java.nio.file.AccessMode;
import java.nio.file.CopyOption;
import java.nio.file.DirectoryStream;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.FileOwnerAttributeView;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.spi.FileSystemProvider;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import com.google.errorprone.annotations.CheckReturnValue;
import jd.commons.check.Check;
import jd.commons.check.PathLike;
import jd.commons.function.UncheckedException;
import jd.commons.function.XConsumer;
import jd.commons.function.XFunction;
import jd.commons.io.fluent.AsCharset;
import jd.commons.io.fluent.ByteReadData;
import jd.commons.io.fluent.ByteSource;
import jd.commons.io.fluent.ByteTarget;
import jd.commons.io.fluent.ByteWriteData;
import jd.commons.io.fluent.CharReadData;
import jd.commons.io.fluent.CharWriteData;
import jd.commons.io.fluent.ErrorFunction;
import jd.commons.io.fluent.FluentIO;


/**
 * Represents a file in a file system as a system dependent path.
 * <p>
 * Technically {@code FilePath} wraps a {@link java.nio.file.Path} and provides
 * a user friendly interface for {@code Path} operations, especially
 * it exposes static Path methods in {@code java.nio.file.Files} as instance methods.
 * <p>
 * Java 1.0 introduced the {@code File} class to model files in
 * a local file system.<br>
 * In order to generalize to other file systems (e.g. archives, JRT) and add missing features
 * like file attributes, Java 1.7 introduced {@code Path} as a replacement for {@code File}.
 * {@code Path} designers decided to provide a lot of functionality as static
 * methods in the new {@code java.nio.file.Files} class which makes using the {@code Path}
 * hard and non-intuitive.
 * <p>
 * {@code FilePath} tries to provide the best of both worlds:
 * <ul>
 * <li>ease of use of the {@code java.io.File} class
 * <li>features of {@code java.nio.file.Path} class provided as instance methods
 * <li>using builders and fluent APIs to keep an easy-to-use interface
 * </ul>
 */
public class FilePath implements Comparable<FilePath>, PathLike
{
	/**
	 * The type of what a path leads to: For a link its final target, for any other path
	 * the path itself. Links are followed, so a target type never tells whether the
	 * path is a link. Use {@link EntryType} for that.
	 * @see FilePath#getTargetType()
	 */
	public enum TargetType
	{
		/**
		 * A directory, or a symbolic link or Windows junction whose final
		 * target is a directory.
		 */
		DIRECTORY,

		/**
		 * A regular file, or a symbolic link whose final target is a regular file.
		 * A hard link to a regular file is a regular file.
		 */
		REGULAR_FILE,

		/**
		 * The path exists but is neither a directory, nor a regular file,
		 * for example a device, a named pipe or a socket.
		 */
		OTHER,

		/**
		 * The path does not exist, or it is a link whose target does not exist (a dangling link).
		 * Use {@link FilePath#getEntryType()} to tell the two apart.
		 */
		NOT_FOUND,

		/**
		 * The type couldn't be determined (access denied, I/O error, etc)
		 */
		UNKNOWN;


		static TargetType of(BasicFileAttributes attrs)
		{
			if (attrs.isRegularFile())
				return TargetType.REGULAR_FILE;
			else if (attrs.isDirectory())
				return TargetType.DIRECTORY;
			else
				return TargetType.OTHER;
		}
	}


	/**
	 * The type of a path itself: links are not followed, so a symbolic link or
	 * a Windows junction is reported as a link, whether its target exists or not.
	 * Use {@link TargetType} for the type of what a path leads to.
	 * @see FilePath#getEntryType()
	 */
	public enum EntryType
	{
		/**
		 * A directory. Never a link: A link to a directory is {@link #SYMBOLIC_LINK}
		 * or {@link #JUNCTION}.
		 */
		DIRECTORY,

		/**
		 * A regular file. Never a symbolic link, but a hard link to a regular file
		 * is a regular file.
		 */
		REGULAR_FILE,

		/**
		 * A symbolic link, whether its target exists or not.
		 * {@link FilePath#resolveSymbolicLink()} returns its target.
		 */
		SYMBOLIC_LINK,

		/**
		 * A Windows directory junction or volume mount point, whether its target exists or not.
		 * A junction is not a symbolic link ({@link Files#readSymbolicLink(Path)} fails).
		 */
		JUNCTION,

		/**
		 * The path exists but is neither a directory, a regular file nor a symbolic link,
		 * for example a device, a named pipe or a socket. On Windows this includes a file
		 * reparse point that is not a symbolic link, such as an app execution alias.
		 */
		OTHER,

		/**
		 * The path does not exist. Not applicable to dangling links which are either
		 * {@link #SYMBOLIC_LINK} or {@link #JUNCTION}.
		 */
		NOT_FOUND,

		/**
		 * The type couldn't be determined (access denied, I/O error, etc)
		 */
		UNKNOWN;

		/**
		 * Returns if this type is a link: {@link #SYMBOLIC_LINK} or {@link #JUNCTION}.
		 * @return if this type is SYMBOLIC_LINK or JUNCTION.
		 */
		public boolean isLink()
		{
			return this == SYMBOLIC_LINK || this == JUNCTION;
		}


		static EntryType of(BasicFileAttributes attrs)
		{
			if (attrs.isSymbolicLink())
				return SYMBOLIC_LINK;
			else if (attrs.isRegularFile())
				return REGULAR_FILE;
			else if (attrs.isDirectory())
			{
				// the JDK reports Windows Junctions as directory + other
				return attrs.isOther() ? JUNCTION : DIRECTORY;
			}
			else
				return OTHER;
		}
	}


	/**
	 * The path wrapped by this FilePath.
	 */
	private final Path path_;


	/**
	 * @return a FilePath object for the given Path.
	 * @param path a Path, not null
	 */
	public static FilePath of(Path path)
	{
		return new FilePath(path);
	}


	/**
	 * @return a FilePath object for the given File.
	 * @param file a File, not null
	 * @see File#toPath()
	 */
	public static FilePath of(File file)
	{
		return of(Check.notNull(file, "file").toPath());
	}


	/**
	 * @return a FilePath object for the given URI.
	 * @param uri a URI, not null
	 * @see Path#of(URI)
	 */
	public static FilePath of(URI uri)
	{
		return of(Path.of(Check.notNull(uri, "uri")));
	}


	/**
	 * @return a {@code FilePath} by converting a path string, or a sequence of
	 * strings that when joined form a path string.
	 * @param first the path string or initial part of the path string
	 * @param more additional strings to be joined to form the path string
	 * @see Path#of(String, String...)
	 */
	public static FilePath of(String first, String... more)
	{
		return of(Path.of(first, more));
	}


	/**
	 * Returns the FilePath for the working directory of the JVM:
	 * the directory against which relative paths are resolved.
	 * It is fixed when the JVM starts. Setting the system property {@code user.dir} does not change it.
	 * @return the absolute FilePath of the working directory.
	 */
	public static FilePath workingDir()
	{
		return of("").toAbsolutePath();
	}


	/**
	 * Returns the home directory of the user running the JVM, as given by the system property
	 * {@code user.home}. Not to be confused with the {@link #workingDir() working directory}
	 * @return the FilePath of the home directory
	 */
	public static FilePath homeDir()
	{
		return of(System.getProperty("user.home"));
	}


	/**
	 * @return the FilePath for the system temp directory.
	 */
	public static FilePath tempDir()
	{
		return of(System.getProperty("java.io.tmpdir"));
	}


	private static FilePath ofNullable(Path path)
	{
		return path != null ? new FilePath(path) : null;
	}


	/**
	 * Creates a FilePath object for the given path.
	 * @param path a Path, not null
	 */
	public FilePath(Path path)
	{
		path_ = Check.notNull(path, "path");
	}


	/**
	 * @return a builder object to access the attributes of this path.
	 * @param options indicating how symbolic links are handled.
	 * 		By default, if you don't provide any options then symbolic links are followed
	 * 		and the attributes of the final target of the link are returned.
	 * 		If the option {@link LinkOption#NOFOLLOW_LINKS NOFOLLOW_LINKS} is present
	 * 		then symbolic links are not followed.
	 * @see #attrsNoFollowLinks()
	 */
	@CheckReturnValue
	public Attributes attributes(LinkOption... options)
	{
		return new Attributes(options);
	}


	/**
	 * @return a builder object to access the attributes of this path.
	 * Symbolic links are not followed.
	 * @see #attributes(LinkOption...)
	 */
	@CheckReturnValue
	public Attributes attrsNoFollowLinks()
	{
		return attributes(LinkOption.NOFOLLOW_LINKS);
	}


	/**
	 * Provides access to attributes of this FilePath.
	 * @see FilePath#attributes(LinkOption...)
	 * @see FilePath#attrsNoFollowLinks()
	 */
	public class Attributes
	{
		private final LinkOption[] options_;


		/**
		 * Creates a new Attributes object.
		 * @param options the link options
		 */
		protected Attributes(LinkOption... options)
		{
			options_ = options;
		}


		/**
		 * @return the BasicFileAttributes of the FilePath.
		 * @throws IOException if an I/O error occurs
		 */
		public BasicFileAttributes basic() throws IOException
		{
			return type(BasicFileAttributes.class);
		}


		/**
		 * @return the value of an attribute.
		 * @param attribute the attribute name.
		 * 		Consult {@link Files#getAttribute(Path, String, LinkOption...)}
		 * 		to learn about the possible values for this parameter.
		 * @throws IOException if an I/O error occurs
		 */
		public Object get(String attribute) throws IOException
		{
			return Files.getAttribute(path_, attribute, options_);
		}


		/**
		 * @return a map of attribute names and their values.
		 * @param attributes the attributes to read.
		 * 		Please consult {@link Files#readAttributes(Path, String, LinkOption...)}
		 * 		to learn about the possible values for this parameter.
		 * @throws IOException if an I/O error occurs
		 * @see Files#readAttributes(Path, String, LinkOption...)
		 */
		public Map<String,Object> map(String attributes) throws IOException
		{
			return Files.readAttributes(path_, attributes, options_);
		}


		/**
		 * @return the last modified time of this path.
		 * @throws IOException if an I/O error occurs
		 * @see Files#getLastModifiedTime(Path, LinkOption...)
		 */
		public FileTime lastModifiedTime() throws IOException
		{
			return Files.getLastModifiedTime(path_, options_);
		}


		/**
		 * Sets the last modified time of this path. Unlike {@link Files#setLastModifiedTime(Path, FileTime)}
		 * it obeys the link options: {@link FilePath#attrsNoFollowLinks()} sets the time of a link itself
		 * if the file system supports that.
		 * @param time time, not null
		 * @return this
		 * @throws IOException if an I/O error occurs
		 * @see BasicFileAttributeView#setTimes(FileTime, FileTime, FileTime)
		 */
		public Attributes setLastModifiedTime(FileTime time) throws IOException
		{
			Check.notNull(time, "time");
			view(BasicFileAttributeView.class).setTimes(time, null, null);
			return this;
		}


		/**
		 * @return the {@link FileOwnerAttributeView} of the Path.
		 */
		public FileOwnerAttributeView ownerView()
		{
			return view(FileOwnerAttributeView.class);
		}


		/**
		 * @return the {@link PosixFileAttributes} of this path.
		 * @throws IOException if an I/O error occurs
		 */
		public PosixFileAttributes posix() throws IOException
		{
			return type(PosixFileAttributes.class);
		}


		/**
		 * Sets the value of an attribute.
		 * @param attribute the attribute
		 * @param value the value
		 * @return this
		 * @throws IOException if an I/O error occurs
		 * @see Files#setAttribute(Path, String, Object, LinkOption...)
		 */
		public Attributes set(String attribute, Object value) throws IOException
		{
			Files.setAttribute(path_, attribute, value, options_);
			return this;
		}


		/**
		 * @return an object providing specific attributes of this path.
		 * @param attrClass a class derived from BasicFileAttributes
		 * @param<A> the type of attrClass
		 * @throws IOException if an I/O error occurs
		 * @see Files#readAttributes(Path, String, LinkOption...)
		 */
		public <A extends BasicFileAttributes> A type(Class<A> attrClass) throws IOException
		{
			return Files.readAttributes(path_, attrClass, options_);
		}


		/**
		 * @return an object providing a specific attribute view of this path.
		 * @param viewClass a class derived from FileAttributeView
		 * @param<V> the type of viewClass
		 * @see Files#getFileAttributeView(Path, Class, LinkOption...)
		 */
		public <V extends FileAttributeView> V view(Class<V> viewClass)
		{
			return Files.getFileAttributeView(path_, viewClass, options_);
		}
	}


	/**
	 * @return an Ancestors object which provides access to the ancestors of this path.
	 */
	@CheckReturnValue
	public Ancestors ancestors()
	{
		return new Ancestors(null, false, false);
	}


	/**
	 * Represents the ancestors of this path, optionally including this path,
	 * or filtered by a Predicate. The order of the ancestors is starting from nearest to root but can be reversed.
	 * Ancestors is immutable and all methods which change the filter, order or whether to include this path
	 * return a new Ancestors object.
	 */
	public class Ancestors implements Iterable<FilePath>
	{
		private final Predicate<FilePath> filter_;
		private final boolean includeSelf_;
		private final boolean rootToNearest_;


		private Ancestors(Predicate<FilePath> filter, boolean includeSelf, boolean rootToNearest)
		{
			filter_ 		= filter;
			includeSelf_ 	= includeSelf;
			rootToNearest_ = rootToNearest;
		}


		/**
		 * @return an Ancestors object which also includes the start path itself.
		 */
		@CheckReturnValue
		public Ancestors orSelf()
		{
			return includeSelf_ ? this : new Ancestors(filter_, true, rootToNearest_);
		}


		/**
		 * @return an Ancestors object which orders the ancestors starting from root to nearest.
		 */
		@CheckReturnValue
		public Ancestors rootToNearest()
		{
			return rootToNearest_ ? this : new Ancestors(filter_, includeSelf_, true);
		}


		/**
		 * Restricts to ancestors which match the filter.
		 * @param filter the filter. If the filter is null, the filter is reset.
		 * 		If there is already a filter defined it is added to the existing filter
		 * @return an Ancestors object based on this object with the given filter applied.
		 */
		@CheckReturnValue
		public Ancestors filter(Predicate<FilePath> filter)
		{
			Predicate<FilePath> newFilter = filter == null ?
				null :
				filter_ != null ? filter_.and(filter) : filter;
			return filter_ == newFilter ? this : new Ancestors(newFilter, includeSelf_, rootToNearest_);
		}


		/**
		 * @return an Optional containing the first matching ancestor or null.
		 */
		public Optional<FilePath> first()
		{
			return Optional.ofNullable(firstOrNull());
		}


		/**
		 * @return the first matching ancestor or null.
		 */
		public FilePath firstOrNull()
		{
			Iterator<FilePath> it = iterator();
			return it.hasNext() ? it.next() : null;
		}


		/**
		 * @return the number of matching ancestors.
		 */
		public int size()
		{
			int size = 0;
			FilePath path = getNearest();
			while (path != null)
			{
				if (filter_ == null || filter_.test(path))
					size++;
				path = path.getParent();
			}
			return size;
		}


		/**
		 * @return an iterator over the matched ancestors.
		 */
		@Override public Iterator<FilePath> iterator()
		{
			return rootToNearest_ ?
				buildListFromRoot().iterator() :
				new AncestorsToRootIt(filter_, getNearest());
		}


		/**
		 * @return the matched ancestors as List.
		 */
		public List<FilePath> toList()
		{
			if (rootToNearest_)
				return buildListFromRoot();
			else
			{
				List<FilePath> list = new ArrayList<>();
				forEach(list::add);
				return list;
			}
		}


		/**
		 * @return the matched ancestor names as List.
		 * Does not include the root path if it does not have a name (e.g. "/" on Unix).
		 */
		public List<String> toNameList()
		{
			return toList().stream().map(FilePath::getName).filter(name -> !"".equals(name)).collect(Collectors.toList());
		}


		/**
		 * @return the matched ancestors as List.
		 */
		private List<FilePath> buildListFromRoot()
		{
			List<FilePath> list = new ArrayList<>();
			buildListFromRoot(list, getNearest());
			return list;
		}


		private void buildListFromRoot(List<FilePath> ancestors, FilePath path)
		{
			if (path != null)
			{
				buildListFromRoot(ancestors, path.getParent());
				if (filter_ == null || filter_.test(path))
					ancestors.add(path);
			}
		}


		private FilePath getNearest()
		{
			return includeSelf_ ? FilePath.this : getParent();
		}
	}


	private static class AncestorsToRootIt implements Iterator<FilePath>
	{
		private final Predicate<FilePath> filter_;
		private FilePath next_;


		public AncestorsToRootIt(Predicate<FilePath> filter, FilePath start)
		{
			filter_ = filter; // must be set before calling setNext
			setNext(start);
		}


		private void setNext(FilePath candidate)
		{
			while (candidate != null && !match(candidate))
				candidate = candidate.getParent();
			next_ = candidate;
		}


		private boolean match(FilePath path)
		{
			return filter_ == null || filter_.test(path);
		}


		@Override public boolean hasNext()
		{
			return next_ != null;
		}


		@Override public FilePath next()
		{
			if (next_ == null)
				throw new NoSuchElementException();
			FilePath current = next_;
			setNext(next_.getParent());
			return current;
		}
	}



	/**
	 * @return a Children object which represents the children of this path.
	 */
	@CheckReturnValue
	public Children children()
	{
		return new Children(null, null);
	}


	/**
	 * Represents the children of this path, optionally filtered by a glob pattern and/or a filter.
	 * A regular file has no children: all terminal operations behave as for an empty directory.
	 * A non-existing path throws NoSuchFileException on a terminal operation.
	 * Children is immutable and all methods which change the filter or the glob pattern
	 * will return a new Children object.
	 */
	public class Children
	{
		private final String glob_;
		private final Predicate<FilePath> filter_;


		private Children(String glob, Predicate<FilePath> filter)
		{
			glob_   = glob;
			filter_ = filter;
		}


		/**
		 * Restricts to the children which match the glob pattern.
		 * Any previous glob pattern is overridden.
		 * To learn more about glob patterns consult {@link Files#newDirectoryStream(Path, String)}.
		 * @param pattern the pattern
		 * @return a Children object based on this object with the given glob pattern applied.
		 */
		@CheckReturnValue
		public Children glob(String pattern)
		{
			return !Objects.equals(glob_, pattern) ? new Children(pattern, filter_) : this;
		}


		/**
		 * Restricts to children which match the filter.
		 * @param filter the filter. If the filter is null, the filter is reset.
		 * 		If there is already a filter defined it is added to the existing filter
		 * @return a Children object based on this object with the given filter applied.
		 */
		@CheckReturnValue
		public Children filter(Predicate<FilePath> filter)
		{
			Predicate<FilePath> newFilter = filter == null ?
				null :
				filter_ != null ? filter_.and(filter) : filter;
			return filter_ == newFilter ? this : new Children(glob_, newFilter);
		}


		/**
		 * @return if the children list is empty.
		 * @throws IOException if an I/O error occurs
		 */
		public boolean isEmpty() throws IOException
		{
			return apply(Stream::findAny).isEmpty();
		}


		/**
		 * @return the number of children.
		 * @throws IOException if an I/O error occurs
		 */
		public long size() throws IOException
		{
			return apply(Stream::count);
		}


		/**
		 * Deletes the children. This operation applies {@link FilePath#deleteIfExists()}
		 * to all children matching the glob pattern and filter of this Children instance.
		 * This is not a recursive delete and can fail, e.g.
		 * if a child is a non-empty directory. For recursive deletes use {@link FileTree#delete()}
		 * @return the number of deleted children
		 * @throws IOException if an I/O error occurs
		 * @see FileTree#delete
		 */
		public int delete() throws IOException
		{
			int[] count = new int[1];
			forEach(fp -> {
				if (fp.deleteIfExists())
					count[0]++;
			});
			return count[0];
		}


		/**
		 * @return the children as List.
		 * @throws IOException if an I/O error occurs
		 */
		public List<FilePath> toList() throws IOException
		{
			return apply(s -> s.collect(Collectors.toList()));
		}


		/**
		 * Invokes the consumer for every child path.
		 * @param consumer a Consumer
		 * @throws IOException if an I/O error occurs
		 */
		public void forEach(XConsumer<FilePath,IOException> consumer) throws IOException
		{
			Check.notNull(consumer, "consumer");
			try
			{
				Consumer<FilePath> unchecked = XConsumer.unchecked(consumer);
				apply(stream -> { stream.forEach(unchecked); return null; });
			}
			catch (Exception e)
			{
				UncheckedException.rethrow(e, IOException.class);
			}
		}


		/**
		 * Passes a Stream of child paths to a Function and returns the result.
		 * @param fn a function
		 * @return the result
		 * @throws IOException if an I/O error occurs
		 * @param<T> the result type
		 */
		public <T> T apply(XFunction<Stream<FilePath>,T,IOException> fn) throws IOException
		{
			Check.notNull(fn, "fn");
			if (isRegularFile())
				return fn.apply(Stream.empty());

			try (DirectoryStream<Path> dirs = open())
			{
				Stream<FilePath> stream = StreamSupport.stream(dirs.spliterator(), false).map(FilePath::of);
				if (filter_ != null)
					stream = stream.filter(filter_);
				return fn.apply(stream);
			}
		}


		private DirectoryStream<Path> open() throws IOException
		{
			return glob_ != null ?
				Files.newDirectoryStream(path_, glob_) :
					Files.newDirectoryStream(path_);
		}
	}


	/**
	 * Initiates a copy operation of this FilePath.
	 * @param options specifying how the copy should be done
	 * @return a builder to choose the target of where to copy this FilePath. If the target equals this filepath
	 * 		the copy action is skipped.
	 * @see Files#copy(Path, Path, CopyOption...)
	 */
	@CheckReturnValue
	public FileTarget.Sibling copy(CopyOption... options)
	{
		return new SiblingFilePathTarget()
		{
			@Override
			protected void execute(FilePath target) throws IOException
			{
				if (!path_.equals(target.path_))
					Files.copy(path_, target.path_, options);
			}
		};
	}


	/**
	 * Creates a new and empty file, failing if the file already exists.
	 * @param attrs an optional list of file attributes to set atomically when
	 * 		creating the file
	 * @return this
	 * @throws IOException if an I/O error occurs or the file already exists
	 * @see Files#createFile(Path, FileAttribute...)
	 */
	public FilePath createFile(FileAttribute<?>... attrs) throws IOException
	{
		Files.createFile(path_, attrs);
		return this;
	}


	/**
	 * Creates a new directory.
	 * @param attrs an optional list of file attributes to set atomically when
	 * 		creating the directory
	 * @return this
	 * @throws IOException if an I/O error occurs or the parent directory does not exist
	 * @see Files#createDirectory(Path, FileAttribute...)
	 */
	public FilePath createDirectory(FileAttribute<?>... attrs) throws IOException
	{
		Files.createDirectory(path_, attrs);
		return this;
	}


	/**
	 * Creates a directory by creating all nonexistent parent directories first.
	 * @param attrs an optional list of file attributes to set atomically when
	 * 		creating the directory
	 * @return this
	 * @throws IOException if an I/O error occurs or the path does not exist
	 * @see Files#createDirectories(Path, FileAttribute...)
	 */
	public FilePath createDirectories(FileAttribute<?>... attrs) throws IOException
	{
		Files.createDirectories(path_, attrs);
		return this;
	}


	/**
	 * Creates a hard link to the given target path.
	 * @param target the target path, not null
	 * @return this
	 * @throws IOException if an I/O error occurs
	 * @see Files#createLink(Path, Path)
	 */
	@CheckReturnValue
	public FilePath createHardLinkTo(FilePath target) throws IOException
	{
		Check.notNull(target, "target");
		Files.createLink(path_, target.path_);
		return this;
	}


	/**
	 * Creates a symbolic link to the given target path.
	 * @param target the target path, not null
	 * @param attrs attributes for the symbolic link
	 * @return this
	 * @throws IOException if an I/O error occurs
	 * @see Files#createSymbolicLink(Path, Path, FileAttribute...)
	 */
	@CheckReturnValue
	public FilePath createSymbolicLinkTo(FilePath target, FileAttribute<?>... attrs) throws IOException
	{
		Check.notNull(target, "target");
		Files.createSymbolicLink(path_, target.path_, attrs);
		return this;
	}


	/**
	 * Creates a new directory in the directory represented by this FilePath, using the given prefix to generate its name.
	 * @param prefix the prefix string to be used in generating the directory's name; may be {@code null}
	 * @param attrs an optional list of file attributes to set atomically when creating the directory
	 * @throws IOException if an I/O error occurs
	 * @return the path for the new temp directory
	 */
	public FilePath createTempDir(String prefix, FileAttribute<?>... attrs) throws IOException
	{
		return FilePath.of(Files.createTempDirectory(path_, prefix, attrs));
	}


	/**
	 * Creates a new empty file in the directory represented by this FilePath, using the given prefix and suffix to generate its name.
	 * @param prefix the prefix string to be used in generating the file's name; may be {@code null}
	 * @param suffix the suffix string to be used in generating the file's name; may be {@code null}, in which case "{@code .tmp}" is used
	 * @param attrs an optional list of file attributes to set atomically when creating the directory
	 * @throws IOException if an I/O error occurs
	 * @return the path for the new temp file
	 */
	public FilePath createTempFile(String prefix, String suffix, FileAttribute<?>... attrs) throws IOException
	{
		return FilePath.of(Files.createTempFile(path_, prefix, suffix, attrs));
	}


	/**
	 * Deletes this path.
	 * @throws IOException if an I/O error occurs or the path does not exist
	 */
	public void delete() throws IOException
	{
		Files.delete(path_);
	}


	/**
	 * Deletes this path if it exists.
	 * @return did the file exist and was deleted?
	 * @throws IOException if an I/O error occurs
	 * @see Files#deleteIfExists(Path)
	 * @see FileTree#delete()
	 */
	public boolean deleteIfExists() throws IOException
	{
		return Files.deleteIfExists(path_);
	}


	/**
	 * Recursively walks this file tree and deletes the files included in this tree.
	 * On Windows, entries with the read-only attribute are deleted too.
	 * An entry which can't be deleted does not stop the delete, see {@link FileTree#delete()}.
	 * @return the number of deleted files and directories
	 * @throws IOException if any entry could not be deleted or read
	 */
	public int deleteRecursively() throws IOException
	{
		return FileTree.of(this).delete();
	}


	/**
	 * @return if this path ends with the given path
	 * @param other a path
	 * @see Path#endsWith(Path)
	 */
	public boolean endsWith(FilePath other)
	{
		Check.notNull(other, "other");
		return path_.endsWith(other.path_);
	}


	/**
	 * @return if this path ends with the given path
	 * @param other a path
	 * @see Path#endsWith(String)
	 */
	public boolean endsWith(String other)
	{
		return path_.endsWith(other);
	}


	/**
	 * Returns if this path exists. Links are followed.
	 * To test the path itself without following links, use
	 * {@code getEntryType() == EntryType.NOT_FOUND}.
	 * @return true if this path exists
	 * @see Files#isDirectory(Path, LinkOption...)
	 */
	public boolean exists()
	{
		return Files.exists(path_);
	}


	/**
	 * @return whether the path exists, without following symbolic links
	 * @see Files#exists(Path, LinkOption...)
	 */
	public boolean existsNoFollowLinks()
	{
		return Files.exists(path_, LinkOption.NOFOLLOW_LINKS);
	}


	/**
	 * Returns the name of the file or directory denoted by this path as a
	 * {@code FileName} object. If you want to get the name as a String, use {@link #getName()}.
	 * @return the FileName object
	 * @see Path#getFileName()
	 * @see #getName()
	 */
	public FileName getFileName()
	{
		return new FileName(getName());
	}


	/**
	 * @return the FileStore of this path.
	 * @throws IOException if an I/O error occurs
	 * @see Files#getFileStore(Path)
	 */
	public FileStore getFileStore() throws IOException
	{
		return Files.getFileStore(path_);
	}


	/**
	 * @return the file system that created this object.
	 * @see Path#getFileSystem()
	 */
	public FileSystem getFileSystem()
	{
		return path_.getFileSystem();
	}


	/**
	 * Returns the name of the file or directory denoted by this path as a String.
	 * If you want to get the name as a FileName object, use {@link #getFileName()}.
	 * @return the name
	 * @see Path#getFileName()
	 * @see #getFileName()
	 */
	public String getName()
	{
		Path name = path_.getFileName();
		return name != null ? name.toString() : "";
	}


	/**
	 * @return a path representing the path's parent or null if this path does not have a parent.
	 * 		Different invocations of this method will return different objects, all representing the same parent path.
	 * @see Path#getParent()
	 */
	public FilePath getParent()
	{
		return ofNullable(path_.getParent());
	}


	/**
	 * @return a path representing the root component of this path,
	 *		or {@code null} if this path does not have a root component.
	 * @see Path#getRoot()
	 */
	public FilePath getRoot()
	{
		return ofNullable(path_.getRoot());
	}


	/**
	 * Returns the type of what this path leads to. Links are followed: A link
	 * reports the type of its final target, and a dangling link reports {@link TargetType#NOT_FOUND}.
	 * To see links themselves, use {@link #getEntryType()}.
	 * <p>
	 * This method doesn't throw an exception. If the attributes can't be read, it returns
	 * {@link TargetType#UNKNOWN}.
	 * @return the type, not null
	 * @see Files#readAttributes(Path, Class, LinkOption...)
	 */
	public TargetType getTargetType()
	{
		BasicFileAttributes attrs;
		try
		{
			attrs = Files.readAttributes(path_, BasicFileAttributes.class);
		}
		catch (NoSuchFileException e)
		{
			return TargetType.NOT_FOUND;
		}
		catch (IOException e)
		{
			return TargetType.UNKNOWN;
		}
		return TargetType.of(attrs);
	}


	/**
	 * Returns the type of this path itself. Links are not followed: a symbolic link
	 * is reported as {@link EntryType#SYMBOLIC_LINK} and a Windows junction as
	 * {@link EntryType#JUNCTION}, whether its target exists or not. To detect both
	 * kinds of links use {@code getEntryType().isLink()}.
	 * For the type of what the path leads to, use {@link #getTargetType()}.
	 * <p>
	 * This method doesn't throw an exception. If the attributes can't be read, it returns
	 * {@link EntryType#UNKNOWN}.
	 * @return the type, not null
	 * @see Files#readAttributes(Path, Class, LinkOption...)
	 */
	public EntryType getEntryType()
	{
		BasicFileAttributes attrs;
		try
		{
			attrs = Files.readAttributes(path_, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
		}
		catch (NoSuchFileException e)
		{
			return EntryType.NOT_FOUND;
		}
		catch (IOException e)
		{
			return EntryType.UNKNOWN;
		}
		return EntryType.of(attrs);
	}


	/**
	 * @return if this path has all the given access modes.
	 * @param modes the access modes
	 * @see FileSystemProvider#checkAccess(Path, AccessMode...)
	 */
	public boolean isAccessible(AccessMode... modes)
	{
		try
		{
			path_.getFileSystem().provider().checkAccess(path_, modes);
			return true;
		}
		catch (IOException e)
		{
			return false;
		}
	}


	/**
	 * @return whether or not this path is absolute.
	 * @see Path#isAbsolute
	 */
	public boolean isAbsolute()
	{
		return path_.isAbsolute();
	}


	/**
	 * Returns if this path is a directory. Links are followed.
	 * Same as {@code getTargetType() == TargetType.DIRECTORY}.
	 * Returns false if the path does not exist, is not a directory, or its type
	 * can't be determined (for example access denied). This method does not
	 * throw an exception. To test the path itself without following links, use
	 * {@code getEntryType() == EntryType.DIRECTORY}.
	 * @return true if this path is a directory.
	 * @see Files#isDirectory(Path, LinkOption...)
	 */
	public boolean isDirectory()
	{
		// might be more efficient than getTargetType() == TargetType.DIRECTORY
		return Files.isDirectory(path_);
	}


	/**
	 * @return if this path is executable.
	 * @see Files#isExecutable(Path)
	 * @see #isAccessible(AccessMode...)
	 */
	public boolean isExecutable()
	{
		return Files.isExecutable(path_);
	}


	/**
	 * @return if this file is hidden.
	 * @see Files#isHidden(Path)
	 * @throws IOException if an I/O error occurs
	 */
	public boolean isHidden() throws IOException
	{
		return Files.isHidden(path_);
	}


	/**
	 * @return if this path is readable.
	 * @see Files#isReadable(Path)
	 * @see #isAccessible(AccessMode...)
	 */
	public boolean isReadable()
	{
		return Files.isReadable(path_);
	}


	/**
	 * Returns if this path is a regular file. Links are followed.
	 * Same as {@code getTargetType() == TargetType.REGULAR_FILE}.
	 * Returns false if the path does not exist, is not a regular file, or its type
	 * can't be determined (for example access denied). This method does not
	 * throw an exception. To test the path itself without following links, use
	 * {@code getEntryType() == EntryType.REGULAR_FILE}.
	 */
	public boolean isRegularFile()
	{
		return Files.isRegularFile(path_);
	}


	/**
	 * @return if this path is the same as the other path.
	 * @param other another path, not null
	 * @throws IOException if an I/O error occurs
	 * @see Files#isSameFile(Path, Path)
	 */
	public boolean isSameFile(FilePath other) throws IOException
	{
		Check.notNull(other, "other");
		return Files.isSameFile(path_, other.path_);
	}


	/**
	 * @return if this path is a symbolic link. A Windows junction is not a symbolic link:
	 * Use {@code getEntryType().isLink()} to detect both.
	 * @see Files#isSymbolicLink(Path)
	 */
	public boolean isSymbolicLink()
	{
		return Files.isSymbolicLink(path_);
	}


	/**
	 * Tests whether this path is the given path or lies below it,
	 * comparing real paths. Unlike {@link #startsWith(FilePath)}, which compares
	 * names only, this resolves links, junctions, {@code ..}, relative paths
	 * and Windows 8.3 short names.
	 * This path may not exist yet: its nearest ancestor is resolved and
	 * the rest is appended to it. The result is a snapshot. Links created later
	 * can't be seen, so this is not a security guarantee on its own.
	 * @param other an existing path, usually a directory, not null
	 * @return true if this path is other or lies below it
	 * @throws IOException if a real path can't be determined
	 */
	public boolean isWithin(FilePath other) throws IOException
	{
		Check.notNull(other, "other");
		Path otherReal = other.path_.toRealPath(); // fails if other does not exist
		return realPathLenient(path_).startsWith(otherReal);
	}

	/**
	 * Returns the real path of a path that may not exist yet, such as the target of a copy.
	 * (In that case {@link Path#toRealPath(LinkOption...)} would throw {@link NoSuchFileException}).
	 * Therefore the method looks for the nearest existing ancestor, takes its real path
	 * and appends the rest of the path to it.
	 * <p>
	 * Gotchas:
	 * <ul>
	 * <li>A relative path is resolved against the working directory, not against the tree root.
	 * <li>Only the existing part is canonical. toRealPath resolves links and junctions,
	 * 		expands Windows 8.3 short names and returns the case stored on disk.
	 * 		The appended rest keeps the caller's spelling and case and its {@code ..} elements
	 * 		are only removed lexically by {@link Path#normalize()}.
	 * 		That is acceptable since not yet existing parts can't be links.
	 * <li>Files.exists() follows links. A broken link in the path counts as missing,
	 * 		the method climbs past it, and the link name is appended unresolved.
	 * 		Writing through that link later can therefore end up somewhere else.
	 * <li>If no accessor exists at all (e.g. an unmounted drive), the result is only the
	 * 		lexically normalized absolute path.
	 * <li>The result is a snapshot. The file system can change between this call and subsequent
	 * 		operations.
	 * </ul>
	 * @param path a path, not null, possibly not existing
	 * @return the absolute path, canonical up to the nearest existing ancestor.
	 */
	private Path realPathLenient(Path path) throws IOException
	{
		Path abs = path.toAbsolutePath();
		Path existing = abs;
		while (existing != null && !Files.exists(existing))
			existing = existing.getParent();
		return existing == null ?
			abs.normalize() :
			existing.toRealPath().resolve(existing.relativize(abs)).normalize();
	}



	/**
	 * @return if this path is writable.
	 * @see Files#isWritable(Path)
	 * @see #isAccessible(AccessMode...)
	 */
	public boolean isWritable()
	{
		return Files.isWritable(path_);
	}


	/**
	 * @return a FileTarget object to specify the target of a move operation.
	 * @param options options for the move operation
	 * @see Files#move(Path, Path, CopyOption...)
	 */
	@CheckReturnValue
	public FileTarget.Sibling move(CopyOption... options)
	{
		return new SiblingFilePathTarget()
		{
			@Override
			protected void execute(FilePath target) throws IOException
			{
				Files.move(path_, target.path_, options);
			}
		};
	}


	/**
	 * @return a Builder to open a binary stream or channel to this file.
	 */
	@CheckReturnValue
	public PathOpen open()
	{
		return new PathOpen();
	}


	/**
	 * A builder to open a binary stream or channel to this file.
	 */
	public class PathOpen implements AsCharset<CharOpen>
	{
		private OpenOption[] options_;


		private PathOpen(OpenOption... options)
		{
			options_ = options;
		}

		/**
		 * @return a builder to open a character stream to this FilePath, encoded or decoded
		 * by the given Charset.
		 * @param charset a charset, not null
		 */
		@CheckReturnValue
		@Override
		public CharOpen as(Charset charset)
		{
			return new CharOpen(charset, options_);
		}


		/**
		 * Opens or creates a file, returning a seekable byte channel to access the file.
		 * @param attrs an optional list of file attributes to set atomically when creating the file
		 * @return the channel
		 * @throws IOException if an I/O error occurs
		 * @see Files#newByteChannel(Path, Set, FileAttribute...)
		 */
		public SeekableByteChannel channel(FileAttribute<?>... attrs) throws IOException
		{
			return Files.newByteChannel(path_, Set.of(options_), attrs);
		}


		/**
		 * @return an InputStream to read from this FilePath.
		 * @throws IOException if an I/O error occurs
		 */
		public InputStream inputStream() throws IOException
		{
			return Files.newInputStream(path_, options_);
		}


		/**
		 * @return an OutputStream to write to this FilePath.
		 * @throws IOException if an I/O error occurs
		 */
		public OutputStream outputStream() throws IOException
		{
			return Files.newOutputStream(path_, options_);
		}


		/**
		 * Configures this builder to append to an existing file. If the file does not exist, it will be created.
		 * Calls {@link #options(OpenOption...)} with {@link StandardOpenOption#CREATE} and {@link StandardOpenOption#APPEND}.
		 * @return a new PathOpen builder with the given options
		 */
		@CheckReturnValue
		public PathOpen append()
		{
			// if the file does not exist and CREATE is not passed the open operation would fail later
			// with NoSuchFileException in Files.newOutputStream(path, options...) whereas
			// FileInputStream(file, true) always creates a missing file silently
			return options(StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		}

		/**
		 * Specifies options how to open this file.
		 * @param options the options, none null
		 * @return a new PathOpen builder with the given options
		 */
		@CheckReturnValue
		public PathOpen options(OpenOption... options)
		{
			Check.elems(options, "options").noneNull();
			return new PathOpen(options);
		}
	}


	/**
	 * A builder to open a character stream to this FilePath.
	 */
	public class CharOpen
	{
		private final Charset charset_;
		private final OpenOption[] options_;


		private CharOpen(Charset charset, OpenOption[] options)
		{
			charset_ = Check.notNull(charset, "charset");
			options_ = options;
		}


		/**
		 * @return a Reader to read from this file.
		 * @throws IOException if an I/O error occurs
		 */
		public Reader reader() throws IOException
		{
			return new InputStreamReader(Files.newInputStream(path_, options_), charset_);
		}


		/**
		 * @return a BufferedReader to read from this file.
		 * @throws IOException if an I/O error occurs
		 */
		public BufferedReader bufferedReader() throws IOException
		{
			return new BufferedReader(reader());
		}


		/**
		 * @return a Writer to write to this file.
		 * @throws IOException if an I/O error occurs
		 */
		public Writer writer() throws IOException
		{
			return new OutputStreamWriter(Files.newOutputStream(path_, options_), charset_);
		}


		/**
		 * @return a PrintWriter to write to this file.
		 * @throws IOException if an I/O error occurs
		 */
		public PrintWriter printWriter() throws IOException
		{
			return new PrintWriter(writer());
		}
	}


	/**
	 * @return a path that is this path with redundant name elements eliminated.
	 * @see Path#normalize()
	 */
	public FilePath normalize()
	{
		return thisOrNew(path_.normalize());
	}


	/**
	 * Returns if this path exists. Links are followed.
	 * Same as {@code getTargetType() == TargetType.NOT_FOUND}.
	 * To test the path itself without following links, use
	 * {@code getEntryType() == EntryType.NOT_FOUND}.
	 * @return true if this path does not exist
	 * @see Files#isDirectory(Path, LinkOption...)
	 */
	public boolean notExists()
	{
		return Files.notExists(path_);
	}


	/**
	 * Probes the content type of a file.
	 * @return The content type of the file, or {@code null} if the content type cannot be determined
	 * @see Files#probeContentType(Path)
	 * @throws IOException if an I/O error occurs
	 */
	public String probeContentType() throws IOException
	{
		return Files.probeContentType(path_);
	}


	/**
	 * @return a builder to read the content of this file.
	 */
	@CheckReturnValue
	public PathRead read()
	{
		return new PathRead(FluentIO.Bytes.from(path_));
	}


	/**
	 * A builder class to specify what to read from this {@link FilePath}.
	 * @see FilePath#read()
	 */
	public static class PathRead extends ByteReadData<IOException> implements AsCharset<CharReadData<IOException>>
	{
		private PathRead(ByteSource source)
		{
			super(source, ErrorFunction.throwUncheckedOrIOE());
		}


		@CheckReturnValue
		@Override
		public CharReadData<IOException> as(Charset charset)
		{
			return source_.as(charset).read();
		}
	}


	/**
	 * Constructs a relative path between this path and a given path.
	 * @param other the other path
	 * @see Path#relativize(Path)
	 * @return the new path
	 * @see Path#relativize(Path)
	 */
	public FilePath relativize(FilePath other)
	{
		Check.notNull(other, "other");
		return thisOrNew(path_.relativize(other.path_));
	}


	/**
	 * Resolve the given path against this path.
	 * @param other the path to resolve against this path
	 * @return the resulting path
	 * @see Path#resolve(Path)
	 */
	public FilePath resolve(FilePath other)
	{
		Check.notNull(other, "other");
		return thisOrNew(path_.resolve(other.path_));
	}


	/**
	 * Converts a given path string to a {@code FilePath} and resolves it against
	 * this {@code FilePath}
	 * @param other the path string to resolve against this path
	 * @return the resulting path
	 * @see Path#resolve(String)
	 */
	public FilePath resolve(String other)
	{
		return thisOrNew(path_.resolve(other));
	}


	/**
	 * Iteratively resolves path strings against this path.
	 * @param other the initial path string to resolve against this path
	 * @param more more path strings to resolve
	 * @return the resulting path
	 */
	public FilePath resolve(String other, String... more)
	{
		FilePath p = resolve(other);
		for (String m : more)
			p = p.resolve(m);
		return p;
	}


	/**
	 * Resolves the given path against this path's {@link #getParent parent}
	 * path.
	 * @param other the path string to resolve against this path's parent
	 * @return the resulting path
	 * @see Path#resolveSibling(Path)
	 */
	public FilePath resolveSibling(FilePath other)
	{
		Check.notNull(other, "other");
		return thisOrNew(path_.resolveSibling(other.path_));
	}


	/**
	 * Converts a given path string to a {@code FilePath} and resolves it against
	 * this path's {@link #getParent parent} path.
	 * @param other the path string to resolve against this path's parent
	 * @return the resulting path
	 * @see Path#resolveSibling(String)
	 * @see FilePath#resolveSibling(FilePath)
	 */
	public FilePath resolveSibling(String other)
	{
		return thisOrNew(path_.resolveSibling(other));
	}


	/**
	 * @return the path to which this symbolic link points
	 * @throws IOException if an I/O error occurs
	 * @see Files#readSymbolicLink(Path)
	 */
	public FilePath resolveSymbolicLink() throws IOException
	{
		return thisOrNew(Files.readSymbolicLink(path_));
	}


	/**
	 * @return the size of the path.
	 * @throws IOException if an I/O error occurs
	 */
	public long size() throws IOException
	{
		return Files.size(path_);
	}


	/**
	 * @return if this path starts with the other path.
	 * @param other another path
	 */
	public boolean startsWith(FilePath other)
	{
		Check.notNull(other, "other");
		return path_.startsWith(other.path_);
	}


	/**
	 * @return if this path starts with the other path.
	 * @param other another path
	 */
	public boolean startsWith(String other)
	{
		return path_.startsWith(other);
	}


	/**
	 * @return a builder to specify what to write to this FilePath.
	 */
	@CheckReturnValue
	public PathWrite write()
	{
		return new PathWrite(FluentIO.Bytes.to(this));
	}


	/**
	 * A builder class to specify what to write to this {@link FilePath}.
	 * @see FilePath#write()
	 */
	public class PathWrite extends ByteWriteData<Void,IOException> implements AsCharset<CharWriteData<Void,IOException>>
	{
		private PathWrite(ByteTarget target)
		{
			super(target, ErrorFunction.throwUncheckedOrIOE());
		}


		/**
		 * Configures this builder to append to an existing file. If the file does not exist, it will be created.
		 * Calls {@link #options(OpenOption...)} with {@link StandardOpenOption#CREATE} and {@link StandardOpenOption#APPEND}
		 * @return a new builder object with updated options
		 */
		@CheckReturnValue
		public PathWrite append()
		{
			// if the file does not exist and CREATE is not passed the write operation would fail later
			// with NoSuchFileException in Files.newOutputStream(path, options...) whereas
			// FileInputStream(file, true) always creates a missing file silently
			return options(StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		}


		/**
		 * Specifies options how to open this file.
		 * @param options the options
		 * @return a new builder object with updated options
		 * @see Files#newOutputStream(Path, OpenOption...)
		 */
		@CheckReturnValue
		public PathWrite options(OpenOption... options)
		{
			return new PathWrite(FluentIO.Bytes.to(FilePath.this, options));
		}


		/**
		 * Returns a {@link CharWriteData} to write the bytes of this source encoded with
		 * a certain charset.
		 * @param charset a charset, not null
		 * @return the CharWriteData
		 */
		@CheckReturnValue
		@Override
		public CharWriteData<Void,IOException> as(Charset charset)
		{
			return new CharWriteData<>(target_.as(charset), error_);
		}
	}


	private FilePath thisOrNew(Path path)
	{
		return path == path_ || path_.equals(path) ? this : of(path);
	}


	@Override
	public int compareTo(FilePath other)
	{
		return path_.compareTo(other.path_);
	}


	/**
	 * @return a hash code for this path.
	 * @see Path#hashCode()
	 */
	@Override
	public int hashCode()
	{
		return path_.hashCode();
	}


	/**
	 * @return equality with the given object.
	 * @see Path#equals(Object)
	 */
	@Override
	public boolean equals(Object other)
	{
		return other instanceof FilePath && (((FilePath)other).path_).equals(path_);
	}


	/**
	 * @return a {@code FilePath} object representing the absolute path of this path.
	 * @see Path#toAbsolutePath()
	 */
	public FilePath toAbsolutePath()
	{
		return thisOrNew(path_.toAbsolutePath());
	}


	/**
	 * @return the <em>real</em> path of an existing file.
	 * @param options indicating how symbolic links are handled
	 * @see Path#toRealPath(LinkOption...)
	 * @throws IOException if an I/O error occurs
	 */
	public FilePath toRealPath(LinkOption... options) throws IOException
	{
		return thisOrNew(path_.toRealPath(options));
	}


	/**
	 * @return the Path object used by this FilePath.
	 */
	@Override
	public Path toNioPath()
	{
		return path_;
	}


	/**
	 * @return a URI representing this path.
	 * @see Path#toUri()
	 */
	public URI toUri()
	{
		return path_.toUri();
	}


	/**
	 * @return a closeable FilePath which deletes the underlying path when closed.
	 */
	public FilePath.Closeable toCloseable()
	{
		return new Closeable(path_);
	}


	/**
	 * A FilePath class that implements Closeable.
	 * When closed, it deletes the underlying file or recursively deletes the underlying directory.
	 * @see FilePath#toCloseable()
	 */
	public static class Closeable extends FilePath implements java.io.Closeable
	{
		public Closeable(Path path)
		{
			super(path);
		}


		@Override
		public void close() throws IOException
		{
			deleteRecursively(); // handles files, links, junctions and non-existing paths
		}
	}


	/**
	 * @return a File representing this path.
	 * @see Path#toFile()
	 */
	public File toFile()
	{
		return path_.toFile();
	}


	/**
	 * @return a String to represent this path.
	 * @see Path#toString()
	 */
	@Override
	public String toString()
	{
		return path_.toString();
	}


	/**
	 * A builder class to select a target for a FilePath operation.
	 */
	private abstract class FilePathTarget implements FileTarget
	{
		@Override
		public FilePath to(FilePath path) throws IOException
		{
			Check.notNull(path, "path");
			execute(path);
			return path;
		}


		/**
		 * Executes the operation of this target.
		 * @param path a path
		 * @throws IOException if an I/O error occurs
		 */
		protected abstract void execute(FilePath path) throws IOException;
	}


	/**
	 * Implements FileTarget.Sibling.
	 */
	private abstract class SiblingFilePathTarget extends FilePathTarget implements FileTarget.Sibling
	{
		@Override
		public FilePath toSibling(String name) throws IOException
		{
			Check.notNull(name, "name");
			return to(FilePath.this.resolveSibling(name));
		}
	}
}
