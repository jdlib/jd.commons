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


import static deepdive.ExpectStatic.*;
import static deepdive.ExpectThat.*;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileVisitResult;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;


/**
 * Tests the visitor proxies of FileTree without a file system: each test feeds the events
 * of a tree walk to a proxy and checks what reaches the inner visitor.
 * The paths don't exist, the attributes are made up (TestAttrs), so junctions can be tested on every OS.
 */
public class FileTreeProxyTest
{
	private final RecordingVisitor rec = new RecordingVisitor();


	private static FilePath p(String path)
	{
		return FilePath.of(path);
	}


	//------------------------
	// JunctionLoopProxy
	//------------------------


	/**
	 * A realPath function for JunctionLoopProxy: returns the real path of a junction from a map,
	 * else the walk path itself, and records each call.
	 */
	private static class RealPaths
	{
		final Map<FilePath,Path> junctions = new HashMap<>();
		final List<String> calls = new ArrayList<>();

		RealPaths junction(String walkPath, String realPath)
		{
			junctions.put(p(walkPath), p(realPath).toNioPath());
			return this;
		}

		Path realPath(FilePath dir)
		{
			calls.add(RecordingVisitor.name(dir));
			Path real = junctions.get(dir);
			return real != null ? real : dir.toNioPath();
		}

		FileTree.JunctionLoopProxy proxy(RecordingVisitor inner)
		{
			return new FileTree.JunctionLoopProxy(inner, this::realPath);
		}
	}


	@Test
	public void testJunctionLoopProxyForwardsTreeWithoutJunctions() throws IOException
	{
		RealPaths realPaths = new RealPaths();
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a"), TestAttrs.dir());
		proxy.visitFile(p("r/a/x.txt"), TestAttrs.file());
		proxy.postVisitDirectory(p("r/a"), null);
		proxy.preVisitDirectory(p("r/b"), TestAttrs.dir());
		proxy.postVisitDirectory(p("r/b"), null);
		proxy.postVisitDirectory(p("r"), null);

		expectThat(rec.log).elems("pre r", "pre r/a", "file r/a/x.txt", "post r/a", "pre r/b", "post r/b", "post r");
		// only the root needs file access, ordinary directories derive their real path from the parent
		expectThat(realPaths.calls).elems("r");
	}


	@Test
	public void testJunctionLoopProxyRejectsJunctionToAncestor() throws IOException
	{
		RealPaths realPaths = new RealPaths().junction("r/a/j", "r");
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a"), TestAttrs.dir());
		// visitFileFailed returns CONTINUE: This would enter j, so the proxy turns into SKIP_SUBTREE
		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("r/a/j"), TestAttrs.junction()));

		expectThat(rec.log).elems("pre r", "pre r/a", "failed r/a/j FileSystemLoopException");
		expectThat(realPaths.calls).elems("r", "r/a/j");
	}


	@Test
	public void testJunctionLoopProxyPassesOnOtherResultsOfVisitFileFailed() throws IOException
	{
		for (FileVisitResult result : List.of(FileVisitResult.SKIP_SIBLINGS, FileVisitResult.TERMINATE))
		{
			RealPaths realPaths = new RealPaths().junction("r/j", "r");
			FileTree.JunctionLoopProxy proxy = realPaths.proxy(new RecordingVisitor().onVisitFileFailed("r/j", result));

			proxy.preVisitDirectory(p("r"), TestAttrs.dir());
			expectSame(result, proxy.preVisitDirectory(p("r/j"), TestAttrs.junction()));
		}
	}


	@Test
	public void testJunctionLoopProxyRejectsJunctionToItsOwnDirectory() throws IOException
	{
		RealPaths realPaths = new RealPaths().junction("r/a/j", "r/a");
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a/j"), TestAttrs.junction());

		expectThat(rec.log).elems("pre r", "pre r/a", "failed r/a/j FileSystemLoopException");
	}


	@Test
	public void testJunctionLoopProxyEntersJunctionToSibling() throws IOException
	{
		// r/b/j leads to r/a, which the walk has already left: that's a duplicate, not a loop
		RealPaths realPaths = new RealPaths().junction("r/b/j", "r/a");
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a"), TestAttrs.dir());
		proxy.postVisitDirectory(p("r/a"), null);
		proxy.preVisitDirectory(p("r/b"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/b/j"), TestAttrs.junction());
		proxy.postVisitDirectory(p("r/b/j"), null);

		expectThat(rec.log).elems("pre r", "pre r/a", "post r/a", "pre r/b", "pre r/b/j", "post r/b/j");
	}


	@Test
	public void testJunctionLoopProxyRejectsCycleOfTwoJunctions() throws IOException
	{
		// r/a/j1 leads to the sibling r/b (no loop), inside it j2 leads back to r/a (loop)
		RealPaths realPaths = new RealPaths()
			.junction("r/a/j1", "r/b")
			.junction("r/a/j1/j2", "r/a");
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/a/j1"), TestAttrs.junction());
		proxy.preVisitDirectory(p("r/a/j1/j2"), TestAttrs.junction());

		expectThat(rec.log).elems("pre r", "pre r/a", "pre r/a/j1", "failed r/a/j1/j2 FileSystemLoopException");
	}


	@Test
	public void testJunctionLoopProxyForgetsDirectoryWhenSubtreeIsSkipped() throws IOException
	{
		// SKIP_SUBTREE: the walk sends no postVisitDirectory for r/a, so the proxy must forget r/a itself.
		// Else it would take r/b as r/a/b, and the junction r/b/j -> r/a as a loop.
		RealPaths realPaths = new RealPaths().junction("r/b/j", "r/a");
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec.onPreVisit("r/a", FileVisitResult.SKIP_SUBTREE));

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("r/a"), TestAttrs.dir()));
		proxy.preVisitDirectory(p("r/b"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/b/j"), TestAttrs.junction());

		expectThat(rec.log).elems("pre r", "pre r/a", "pre r/b", "pre r/b/j");
	}


	@Test
	public void testJunctionLoopProxyForgetsDirectoryWhenSiblingsAreSkipped() throws IOException
	{
		// SKIP_SIBLINGS on r/x/a: no postVisitDirectory for r/a, the walk continues with postVisitDirectory of r/x.
		// If the proxy kept r/x/a, that post would remove r/x/a instead of r/x, and the junction r/y/j -> r/x
		// would be taken as a loop.
		RealPaths realPaths = new RealPaths().junction("r/y/j", "r/x");
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec.onPreVisit("r/x/a", FileVisitResult.SKIP_SIBLINGS));

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/x"), TestAttrs.dir());
		expectSame(FileVisitResult.SKIP_SIBLINGS, proxy.preVisitDirectory(p("r/x/a"), TestAttrs.dir()));
		proxy.postVisitDirectory(p("r/x"), null);
		proxy.preVisitDirectory(p("r/y"), TestAttrs.dir());
		proxy.preVisitDirectory(p("r/y/j"), TestAttrs.junction());

		expectThat(rec.log).elems("pre r", "pre r/x", "pre r/x/a", "post r/x", "pre r/y", "pre r/y/j");
	}


	@Test
	public void testJunctionLoopProxyIgnoresSymbolicLinks() throws IOException
	{
		// without FOLLOW_LINKS the walk reports a symbolic link as file, never as directory: only junctions are checked
		RealPaths realPaths = new RealPaths();
		FileTree.JunctionLoopProxy proxy = realPaths.proxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.visitFile(p("r/link"), TestAttrs.symlink());

		expectThat(rec.log).elems("pre r", "file r/link");
		expectThat(realPaths.calls).elems("r");
	}


	//------------------------
	// LinksAsFileProxy
	//------------------------


	/**
	 * @return a LinksAsFileProxy which reads attributes from the map,
	 * 		a missing entry acts like a file which can't be read
	 */
	private static FileTree.LinksAsFileProxy linksAsFileProxy(RecordingVisitor inner, Map<String,BasicFileAttributes> attrs)
	{
		return new FileTree.LinksAsFileProxy(inner, file -> {
			BasicFileAttributes a = attrs.get(RecordingVisitor.name(file));
			if (a == null)
				throw new NoSuchFileException(file.toString());
			return a;
		});
	}


	@Test
	public void testLinksAsFileProxyForwardsDirectory() throws IOException
	{
		FileTree.LinksAsFileProxy proxy = linksAsFileProxy(rec, Map.of());

		expectSame(FileVisitResult.CONTINUE, proxy.preVisitDirectory(p("r/d"), TestAttrs.dir()));
		proxy.visitFile(p("r/d/x.txt"), TestAttrs.file());
		proxy.postVisitDirectory(p("r/d"), null);

		expectThat(rec.log).elems("pre r/d", "file r/d/x.txt", "post r/d");
	}


	@Test
	public void testLinksAsFileProxyVisitsJunctionAsFile() throws IOException
	{
		FileTree.LinksAsFileProxy proxy = linksAsFileProxy(rec, Map.of());

		// the walk opened the junction like a directory: the proxy hands it to visitFile and skips its content
		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("r/j"), TestAttrs.junction()));

		expectThat(rec.log).elems("file r/j");
	}


	@Test
	public void testLinksAsFileProxyPassesOtherResultsOfVisitFile() throws IOException
	{
		// only CONTINUE becomes SKIP_SUBTREE: TERMINATE must still stop the walk
		FileTree.LinksAsFileProxy proxy = linksAsFileProxy(rec.onVisitFile("r/j", FileVisitResult.TERMINATE), Map.of());

		expectSame(FileVisitResult.TERMINATE, proxy.preVisitDirectory(p("r/j"), TestAttrs.junction()));
	}


	@Test
	public void testLinksAsFileProxyVisitsDanglingLinksAsFiles() throws IOException
	{
		// the walk fails to open a junction whose target is missing, and reports it to visitFileFailed
		FileTree.LinksAsFileProxy proxy = linksAsFileProxy(rec, Map.of(
			"r/j", TestAttrs.junction(),
			"r/link", TestAttrs.symlink()));

		proxy.visitFileFailed(p("r/j"), new NoSuchFileException("r/j"));
		proxy.visitFileFailed(p("r/link"), new NoSuchFileException("r/link"));

		expectThat(rec.log).elems("file r/j", "file r/link");
	}


	@Test
	public void testLinksAsFileProxyPassesErrorsOfOtherPaths() throws IOException
	{
		FileTree.LinksAsFileProxy proxy = linksAsFileProxy(rec, Map.of(
			"r/d", TestAttrs.dir(),
			"r/x.txt", TestAttrs.file()));

		proxy.visitFileFailed(p("r/d"), new AccessDeniedException("r/d"));
		proxy.visitFileFailed(p("r/x.txt"), new AccessDeniedException("r/x.txt"));
		// the attributes can't be read either: the original error is reported, not the read error
		proxy.visitFileFailed(p("r/gone"), new AccessDeniedException("r/gone"));

		expectThat(rec.log).elems(
			"failed r/d AccessDeniedException",
			"failed r/x.txt AccessDeniedException",
			"failed r/gone AccessDeniedException");
	}


	//------------------------
	// FilterProxy
	//------------------------


	@Test
	public void testFilterProxyWalksRejectedDirectory() throws IOException
	{
		// the dir filter rejects r/b, but its content is still walked: only r/b itself is hidden from the inner visitor
		FileTree tree = FileTree.of(p("r")).filterDirs((f,a) -> !f.getName().equals("b"));
		FileTree.FilterProxy proxy = tree.new FilterProxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		expectSame(FileVisitResult.CONTINUE, proxy.preVisitDirectory(p("r/b"), TestAttrs.dir()));
		proxy.visitFile(p("r/b/x.txt"), TestAttrs.file());
		proxy.postVisitDirectory(p("r/b"), null);
		proxy.postVisitDirectory(p("r"), null);

		expectThat(rec.log).elems("pre r", "file r/b/x.txt", "post r");
	}


	@Test
	public void testFilterProxyPassesErrorOfRejectedDirectory() throws IOException
	{
		// an error while reading a rejected directory must not get lost
		FileTree tree = FileTree.of(p("r")).filterDirs((f,a) -> !f.getName().equals("b"));
		FileTree.FilterProxy proxy = tree.new FilterProxy(rec);

		proxy.preVisitDirectory(p("r/b"), TestAttrs.dir());
		proxy.postVisitDirectory(p("r/b"), new AccessDeniedException("r/b"));

		expectThat(rec.log).elems("post r/b AccessDeniedException");
	}


	@Test
	public void testFilterProxyFiltersFiles() throws IOException
	{
		// the file filter applies to all entries which are not directories, directories pass
		FileTree tree = FileTree.of(p("r")).filterFiles((f,a) -> f.getName().endsWith(".txt"));
		FileTree.FilterProxy proxy = tree.new FilterProxy(rec);

		proxy.preVisitDirectory(p("r"), TestAttrs.dir());
		proxy.visitFile(p("r/a.txt"), TestAttrs.file());
		proxy.visitFile(p("r/b.bin"), TestAttrs.file());
		proxy.preVisitDirectory(p("r/sub"), TestAttrs.dir());
		proxy.postVisitDirectory(p("r/sub"), null);
		proxy.postVisitDirectory(p("r"), null);

		expectThat(rec.log).elems("pre r", "file r/a.txt", "pre r/sub", "post r/sub", "post r");
	}


	@Test
	public void testFilterProxyCombinesFilters() throws IOException
	{
		// added filters must all accept a path
		FileTree tree = FileTree.of(p("r"))
			.filterFiles((f,a) -> f.getName().endsWith(".txt"))
			.filterFiles((f,a) -> f.getName().startsWith("a"));
		FileTree.FilterProxy proxy = tree.new FilterProxy(rec);

		proxy.visitFile(p("r/a.txt"), TestAttrs.file());
		proxy.visitFile(p("r/b.txt"), TestAttrs.file());
		proxy.visitFile(p("r/a.bin"), TestAttrs.file());

		expectThat(rec.log).elems("file r/a.txt");
	}


	@Test
	public void testFilterProxyPassesFailedFiles() throws IOException
	{
		// a failed path has no attributes, so the filter can't decide: the error is always passed
		FileTree tree = FileTree.of(p("r")).filterFiles((f,a) -> false);
		FileTree.FilterProxy proxy = tree.new FilterProxy(rec);

		proxy.visitFileFailed(p("r/x.txt"), new AccessDeniedException("r/x.txt"));

		expectThat(rec.log).elems("failed r/x.txt AccessDeniedException");
	}


	@Test
	public void testFilterProxyFiltersLinksAsFiles() throws IOException
	{
		// the file filter tests every entry which is not a directory, the directory filter none of them
		FileTree.FilterProxy proxy = FileTree.of(p("r")).filterFiles((f,a) -> false).new FilterProxy(rec);
		proxy.visitFile(p("r/link"), TestAttrs.symlink());
		proxy.visitFile(p("r/j"), TestAttrs.junction());
		proxy.visitFile(p("r/x"), TestAttrs.other());
		expectThat(rec.log).empty();

		proxy = FileTree.of(p("r")).filterDirs((f,a) -> false).new FilterProxy(rec);
		proxy.visitFile(p("r/link"), TestAttrs.symlink());
		proxy.visitFile(p("r/j"), TestAttrs.junction());
		expectThat(rec.log).elems("file r/link", "file r/j");
	}


	@Test
	public void testFilterProxyExcludesDirs() throws IOException
	{
		// excluded directories are hidden but walked, also a directory at max depth which the walk reports as file
		FileTree.FilterProxy proxy = FileTree.of(p("r")).excludeDirs().new FilterProxy(rec);

		expectSame(FileVisitResult.CONTINUE, proxy.preVisitDirectory(p("r"), TestAttrs.dir()));
		expectSame(FileVisitResult.CONTINUE, proxy.preVisitDirectory(p("r/sub"), TestAttrs.dir()));
		proxy.visitFile(p("r/sub/a.txt"), TestAttrs.file());
		proxy.visitFile(p("r/sub/deep"), TestAttrs.dir());
		proxy.visitFile(p("r/sub/link"), TestAttrs.symlink());
		proxy.postVisitDirectory(p("r/sub"), null);
		proxy.postVisitDirectory(p("r"), null);

		expectThat(rec.log).elems("file r/sub/a.txt", "file r/sub/link");
	}


	@Test
	public void testFilterProxySkipsDirs() throws IOException
	{
		// a skipped directory is not entered and not reported, the root is never skipped
		FileTree.FilterProxy proxy = FileTree.of(p("r")).skipDirs((d,a) -> true).new FilterProxy(rec);

		expectSame(FileVisitResult.CONTINUE, proxy.preVisitDirectory(p("r"), TestAttrs.dir()));
		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("r/sub"), TestAttrs.dir()));
		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("r/j"), TestAttrs.junction()));
		proxy.visitFile(p("r/deep"), TestAttrs.dir());		// a directory at max depth
		proxy.visitFile(p("r/j2"), TestAttrs.junction());	// a junction which LinksAsFileProxy reports as file
		proxy.visitFile(p("r/a.txt"), TestAttrs.file());
		proxy.postVisitDirectory(p("r"), null);

		expectThat(rec.log).elems("pre r", "file r/a.txt", "post r");
	}


	//------------------------
	// SkipOutputProxy
	//------------------------


	private static Path nio(String path)
	{
		return p(path).toNioPath();
	}


	/**
	 * @return a SkipOutputProxy whose realPath function maps the given links to their real path,
	 * 		every other path is its own real path
	 */
	private static FileTree.SkipOutputProxy skipOutputProxy(RecordingVisitor inner, Set<Path> outputDirs, Map<String,String> links)
	{
		return new FileTree.SkipOutputProxy(inner, outputDirs, dir -> {
			String real = links.get(RecordingVisitor.name(dir));
			return real != null ? nio(real) : dir.toNioPath();
		});
	}


	@Test
	public void testSkipOutputProxySkipsOutputDirectory() throws IOException
	{
		FileTree.SkipOutputProxy proxy = skipOutputProxy(rec, Set.of(nio("out")), Map.of());

		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("out"), TestAttrs.dir()));
		expectSame(FileVisitResult.CONTINUE, proxy.preVisitDirectory(p("src"), TestAttrs.dir()));

		expectThat(rec.log).elems("pre src");
	}


	@Test
	public void testSkipOutputProxySkipsOutputReachedThroughLink() throws IOException
	{
		// src/link is a junction or followed link into the output: its real path decides
		FileTree.SkipOutputProxy proxy = skipOutputProxy(rec, Set.of(nio("out")), Map.of("src/link", "out"));

		expectSame(FileVisitResult.SKIP_SUBTREE, proxy.preVisitDirectory(p("src/link"), TestAttrs.junction()));

		expectThat(rec.log).empty();
	}


	@Test
	public void testSkipOutputProxySeesDirectoriesAddedDuringTheCopy() throws IOException
	{
		// the copy adds each directory it writes to the shared set while the walk runs
		Set<Path> outputDirs = new HashSet<>();
		FileTree.SkipOutputProxy proxy = skipOutputProxy(rec, outputDirs, Map.of());

		proxy.preVisitDirectory(p("out/copy"), TestAttrs.dir());
		outputDirs.add(nio("out/copy"));
		proxy.preVisitDirectory(p("out/copy"), TestAttrs.dir());

		expectThat(rec.log).elems("pre out/copy");
	}


	@Test
	public void testSkipOutputProxyPassesOtherEvents() throws IOException
	{
		FileTree.SkipOutputProxy proxy = skipOutputProxy(rec, Set.of(nio("out")), Map.of());

		proxy.visitFile(p("out"), TestAttrs.file()); // a file is never skipped, even at an output path
		proxy.visitFileFailed(p("src/x"), new AccessDeniedException("src/x"));
		proxy.postVisitDirectory(p("src"), null);

		expectThat(rec.log).elems("file out", "failed src/x AccessDeniedException", "post src");
	}
}
