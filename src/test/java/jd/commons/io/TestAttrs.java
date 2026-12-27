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


import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;


/**
 * Made-up file attributes, to feed tree walk visitors without a file system.
 * {@link #junction()} reports what the Windows JDK reports for a directory junction,
 * so junction logic can be tested on every OS.
 */
final class TestAttrs implements BasicFileAttributes
{
	private static final FileTime THE_TIME = FileTime.fromMillis(0);

	private final boolean regularFile;
	private final boolean directory;
	private final boolean symbolicLink;
	private final boolean other;

	private static final BasicFileAttributes FILE    = new TestAttrs(true, false, false, false);
	private static final BasicFileAttributes DIR     = new TestAttrs(false, true, false, false);
	private static final BasicFileAttributes SYMLINK = new TestAttrs(false, false, true, false);
	private static final BasicFileAttributes JUNCTION= new TestAttrs(false, true, false, true);


	static BasicFileAttributes file()
	{
		return FILE;
	}


	static BasicFileAttributes dir()
	{
		return DIR;
	}


	static BasicFileAttributes symlink()
	{
		return SYMLINK;
	}


	/**
	 * @return attributes of a junction, as the Windows JDK reports them: directory and other
	 */
	static BasicFileAttributes junction()
	{
		return JUNCTION;
	}


	static TestAttrs other()
	{
		return new TestAttrs(false, false, false, true);
	}


	private TestAttrs(boolean regularFile, boolean directory, boolean symbolicLink, boolean other)
	{
		this.regularFile  = regularFile;
		this.directory    = directory;
		this.symbolicLink = symbolicLink;
		this.other        = other;
	}


	@Override public boolean isRegularFile()		{ return regularFile; }
	@Override public boolean isDirectory()			{ return directory; }
	@Override public boolean isSymbolicLink()		{ return symbolicLink; }
	@Override public boolean isOther()				{ return other; }
	@Override public FileTime lastModifiedTime()	{ return THE_TIME; }
	@Override public FileTime lastAccessTime()		{ return THE_TIME; }
	@Override public FileTime creationTime()		{ return THE_TIME; }
	@Override public long size()					{ return 0; }
	@Override public Object fileKey()				{ return null; }
}
