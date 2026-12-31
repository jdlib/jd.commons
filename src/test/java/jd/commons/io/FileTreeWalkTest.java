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
import java.nio.file.FileSystem;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;


/**
 * Tests FileTreeWalk, which turns the callbacks of the JDK walker into the events of a FileTree.Visitor.
 * The semantic tests use FakeTree, so junctions, unreadable directories and errors while reading a directory
 * are tested on every OS. The contract tests check that FakeTree plays the same callbacks as the real JDK walker.
 */
public class FileTreeWalkTest
{
	private static final String ROOT = "faketree"; // must not exist in the working directory


	/**
	 * Walks the fake tree, configured by config, and returns the log of a RecordingVisitor with names relative to the root.
	 */
	private static List<String> walk(FakeTree fake, UnaryOperator<FileTree> config) throws IOException
	{
		RecordingVisitor rec = new RecordingVisitor(fake.root());
		walk(fake, config, rec);
		return rec.log;
	}


	private static FileTreeWalk walk(FakeTree fake, UnaryOperator<FileTree> config, FileTree.Visitor visitor) throws IOException
	{
		FileTreeWalk walk = new FileTreeWalk(config.apply(FileTree.of(fake.root())), visitor).fake(fake, fake::readAttrsNoFollowLinks, fake::readAttrs);
		walk.run();
		return walk;
	}


	private static final FakeTree TREE = FakeTree.of(ROOT, "a/x", "a/b/y", "f");


	//------------------------
	// membership and events
	//------------------------


	@Test
	public void testDirectoriesArePairedAndVisitedBeforeTheirContent() throws IOException
	{
		expectThat(walk(TREE, t -> t)).elems(
			"visit .", "visit a", "visit a/b", "visit a/b/y", "exit a/b", "visit a/x", "exit a", "visit f", "exit .");
	}


	@Test
	public void testExcludedRootAndDirectoriesAreNoMembers() throws IOException
	{
		expectThat(walk(TREE, FileTree::excludeRoot)).elems(
			"visit a", "visit a/b", "visit a/b/y", "exit a/b", "visit a/x", "exit a", "visit f");
		expectThat(walk(TREE, FileTree::excludeDirs)).elems("visit a/b/y", "visit a/x", "visit f");
	}


	@Test
	public void testHiddenDirectoryKeepsItsContent() throws IOException
	{
		// a directory the filter rejects is no member: no visit, no exit, but its content is walked
		expectThat(walk(TREE, t -> t.filterDirs(e -> !e.getName().equals("a")))).elems(
			"visit .", "visit a/b", "visit a/b/y", "exit a/b", "visit a/x", "visit f", "exit .");
		expectThat(walk(TREE, t -> t.filterFiles(e -> e.getName().equals("x")))).elems(
			"visit .", "visit a", "visit a/b", "exit a/b", "visit a/x", "exit a", "exit .");
	}


	@Test
	public void testPrunedDirectoryIsReportedButNotWalked() throws IOException
	{
		expectThat(walk(TREE, t -> t.pruneDirs(e -> e.getName().equals("b")))).elems(
			"visit .", "visit a", "pruned a/b", "visit a/x", "exit a", "visit f", "exit .");
		// the root is never pruned
		expectThat(walk(TREE, t -> t.pruneDirs(e -> true))).elems("visit .", "pruned a", "visit f", "exit .");
	}


	@Test
	public void testDirectoryAtDepthLimitIsMemberWithoutContent() throws IOException
	{
		expectThat(walk(TREE, t -> t.maxDepth(1))).elems("visit .", "visit a", "exit a", "visit f", "exit .");
		// pruneDirs also tests a directory at the depth limit
		expectThat(walk(TREE, t -> t.maxDepth(1).pruneDirs(e -> e.getName().equals("a")))).elems("visit .", "pruned a", "visit f", "exit .");
		expectThat(walk(TREE, t -> t.maxDepth(0))).elems("visit .", "exit .");
	}


	@Test
	public void testIgnoredDirectoryIsNotReported() throws IOException
	{
		RecordingVisitor rec = new RecordingVisitor(TREE.root());
		new FileTreeWalk(FileTree.of(TREE.root()), rec).fake(TREE, TREE::readAttrsNoFollowLinks, TREE::readAttrs)
			.ignore(dir -> dir.getName().equals("a")).run();
		expectThat(rec.log).elems("visit .", "visit f", "exit .");
	}


	@Test
	public void testStopEndsTheWalk() throws IOException
	{
		List<String> visited = new ArrayList<>();
		FileTreeWalk[] walk = new FileTreeWalk[1];
		walk[0] = new FileTreeWalk(FileTree.of(TREE.root()), e -> {
			visited.add(RecordingVisitor.name(TREE.root().relativize(e.getPath())));
			if (e.getName().equals("b"))
				walk[0].stop();
		}).fake(TREE, TREE::readAttrsNoFollowLinks, TREE::readAttrs);
		walk[0].run();
		expectThat(visited).elems("", "a", "a/b");
	}


	@Test
	public void testEntryDescribesItsPosition() throws IOException
	{
		List<FileTree.Entry> entries = new ArrayList<>();
		walk(TREE, t -> t, entries::add);
		FileTree.Entry root = entries.get(0);
		FileTree.Entry y = entries.get(3);

		expectTrue(root.isRoot());
		expectEqual(0, root.getDepth());
		expectEqual("", root.getRelativePath().toString());
		expectTrue(root.isDirectory());

		expectEqual("y", y.getName());
		expectEqual(3, y.getDepth());
		expectEqual("a/b/y", RecordingVisitor.name(y.getRelativePath()));
		expectFalse(y.isRoot());
		expectSame(FilePath.EntryType.REGULAR_FILE, y.getType());
		expectEqual(y.getPath().toString(), y.toString());
	}


	//------------------------
	// links
	//------------------------


	/**
	 * @return "name:TYPE" for each visited entry
	 */
	private static List<String> types(FakeTree fake, UnaryOperator<FileTree> config) throws IOException
	{
		List<String> types = new ArrayList<>();
		walk(fake, config, e -> types.add(RecordingVisitor.name(fake.root().relativize(e.getPath())) + ":" + e.getType()));
		return types;
	}


	@Test
	public void testJunctionIsLeafUnlessFollowed() throws IOException
	{
		FakeTree fake = FakeTree.of(ROOT, "a/x", "j => a");
		// the JDK walk opens the junction like a directory: it is a leaf with nothing below it
		expectThat(walk(fake, t -> t)).elems("visit .", "visit a", "visit a/x", "exit a", "visit j", "exit .");
		expectThat(types(fake, FileTree::excludeRoot)).elems("a:DIRECTORY", "a/x:REGULAR_FILE", "j:JUNCTION");
		expectThat(walk(fake, t -> t.pruneDirs(e -> e.getName().equals("j")))).elems("visit .", "visit a", "visit a/x", "exit a", "pruned j", "exit .");
		expectThat(walk(fake, t -> t.excludeDirs().filterFiles(e -> !e.getName().equals("j")))).elems("visit a/x");

		expectThat(walk(fake, FileTree::followLinks)).elems(
			"visit .", "visit a", "visit a/x", "exit a", "visit j", "visit j/x", "exit j", "exit .");
		// the JDK reports a followed junction with its own attributes: the entry has those of the target
		expectThat(types(fake, t -> t.excludeRoot().followLinks())).elems("a:DIRECTORY", "a/x:REGULAR_FILE", "j:DIRECTORY", "j/x:REGULAR_FILE");
		expectThat(walk(fake, t -> t.followLinks().maxDepth(1))).elems("visit .", "visit a", "exit a", "visit j", "exit j", "exit .");
	}


	@Test
	public void testJunctionLoop() throws IOException
	{
		FakeTree fake = FakeTree.of(ROOT, "a/x", "a/up => ..");
		expectThat(walk(fake, t -> t.maxDepth(5))).elems("visit .", "visit a", "visit a/up", "visit a/x", "exit a", "exit .");
		expectThat(walk(fake, t -> t.followLinks().maxDepth(5))).elems(
			"visit .", "visit a", "failed a/up FileSystemLoopException", "visit a/x", "exit a", "exit .");
	}


	@Test
	public void testPruneDirsVetoesFollowedLinkWhichFails() throws IOException
	{
		// the JDK walker reports a loop or a missing target of a followed link as failure, before the link is entered:
		// pruneDirs vetoes it there too, testing the link itself
		FakeTree fake = FakeTree.of(ROOT, "a/x", "a/up => ..", "bj => gone");
		expectThat(walk(fake, t -> t.followLinks().pruneDirs(e -> e.getName().equals("up") || e.getName().equals("bj")))).elems(
			"visit .", "visit a", "pruned a/up", "visit a/x", "exit a", "pruned bj", "exit .");
		expectThat(walk(fake, FileTree::followLinks)).elems(
			"visit .", "visit a", "failed a/up FileSystemLoopException", "visit a/x", "exit a", "failed bj NoSuchFileException", "exit .");
	}


	@Test
	public void testBrokenJunction() throws IOException
	{
		// the JDK walk fails to open a junction whose target is missing: unless links are followed, it is a leaf
		FakeTree fake = FakeTree.of(ROOT, "j => gone");
		expectThat(types(fake, FileTree::excludeRoot)).elems("j:JUNCTION");
		expectThat(walk(fake, FileTree::followLinks)).elems("visit .", "failed j NoSuchFileException", "exit .");
	}


	@Test
	public void testSymbolicLinks() throws IOException
	{
		FakeTree fake = FakeTree.of(ROOT, "a/x", "dl -> a", "f", "fl -> f", "broken -> missing");
		expectThat(types(fake, FileTree::excludeRoot)).elems(
			"a:DIRECTORY", "a/x:REGULAR_FILE", "broken:SYMBOLIC_LINK", "dl:SYMBOLIC_LINK", "f:REGULAR_FILE", "fl:SYMBOLIC_LINK");
		// followed, a link has the type of its target, a broken link stays a link
		expectThat(types(fake, t -> t.excludeRoot().followLinks())).elems(
			"a:DIRECTORY", "a/x:REGULAR_FILE", "broken:SYMBOLIC_LINK", "dl:DIRECTORY", "dl/x:REGULAR_FILE", "f:REGULAR_FILE", "fl:REGULAR_FILE");
	}


	@Test
	public void testOtherEntry() throws IOException
	{
		expectThat(types(FakeTree.of(ROOT, "pipe |"), FileTree::excludeRoot)).elems("pipe:OTHER");
	}


	//------------------------
	// errors
	//------------------------


	@Test
	public void testDirectoryWhichCantBeOpened() throws IOException
	{
		FakeTree fake = FakeTree.of(ROOT, "a/x", "a/ !open", "b/y");
		expectThat(walk(fake, t -> t)).elems("visit .", "failed a AccessDeniedException", "visit b", "visit b/y", "exit b", "exit .");
		// also a directory which is no member reports its error
		expectThat(walk(fake, FileTree::excludeDirs)).elems("failed a AccessDeniedException", "visit b/y");
	}


	@Test
	public void testReadingDirectoryFails() throws IOException
	{
		// the error comes after the entries the walk could read, before the exit
		FakeTree fake = FakeTree.of(ROOT, "a/x", "a/ !list");
		expectThat(walk(fake, t -> t)).elems("visit .", "visit a", "visit a/x", "failed a IOException", "exit a", "exit .");
		expectThat(walk(fake, FileTree::excludeDirs)).elems("visit a/x", "failed a IOException");
	}


	@Test
	public void testErrorsOfExcludedRoot() throws IOException
	{
		expectThat(walk(FakeTree.of(ROOT, "x").rootListFails(), FileTree::excludeRoot)).elems("visit x", "failed . IOException");
		expectThat(walk(FakeTree.of(ROOT, "x").rootOpenFails(), FileTree::excludeRoot)).elems("failed . AccessDeniedException");
	}


	@Test
	public void testDefaultVisitorThrowsErrors() throws IOException
	{
		FakeTree fake = FakeTree.of(ROOT, "a/ !list");
		expectError(() -> walk(fake, t -> t, e -> {})).isA(IOException.class).message().contains("reading");
	}


	//------------------------
	// contract: FakeTree plays the callbacks of the JDK walker
	//------------------------


	/**
	 * Records the callbacks of a JDK walk as "pre x dir", "file x link", "failed x Exception" and "post x [Exception]",
	 * with names relative to the start ("." for the start).
	 */
	private static final class JdkRecorder implements FileVisitor<Path>
	{
		final List<String> log = new ArrayList<>();
		private final Path start_;

		JdkRecorder(Path start)
		{
			start_ = start;
		}

		private String name(Path p)
		{
			String s = start_.relativize(p).toString().replace('\\', '/');
			return s.isEmpty() ? "." : s;
		}

		private static String kind(BasicFileAttributes a)
		{
			if (a.isSymbolicLink())
				return "link";
			if (a.isDirectory())
				return a.isOther() ? "junction" : "dir";
			return a.isRegularFile() ? "file" : "other";
		}

		@Override
		public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
		{
			log.add("pre " + name(dir) + " " + kind(attrs));
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
		{
			log.add("file " + name(file) + " " + kind(attrs));
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult visitFileFailed(Path file, IOException e)
		{
			log.add("failed " + name(file) + " " + e.getClass().getSimpleName());
			return FileVisitResult.CONTINUE;
		}

		@Override
		public FileVisitResult postVisitDirectory(Path dir, IOException e)
		{
			log.add("post " + name(dir) + (e != null ? " " + e.getClass().getSimpleName() : ""));
			return FileVisitResult.CONTINUE;
		}
	}


	/**
	 * Renders a callback log as nested text in which siblings are sorted:
	 * the order in which a file system lists a directory is unspecified.
	 */
	static String canonical(List<String> log)
	{
		Deque<List<String>> children = new ArrayDeque<>();
		Deque<String> heads = new ArrayDeque<>();
		children.push(new ArrayList<>());
		for (String event : log)
		{
			if (event.startsWith("pre "))
			{
				heads.push(event);
				children.push(new ArrayList<>());
			}
			else if (event.startsWith("post "))
			{
				List<String> inner = children.pop();
				inner.sort(null);
				children.peek().add(heads.pop() + " {" + String.join(", ", inner) + "} " + event);
			}
			else
				children.peek().add(event);
		}
		List<String> top = children.pop();
		top.sort(null);
		return String.join("\n", top);
	}


	private static void expectSameCallbacks(FilePath real, FakeTree fake, int maxDepth, FileVisitOption... options) throws IOException
	{
		Set<FileVisitOption> opts = options.length == 0 ? EnumSet.noneOf(FileVisitOption.class) : EnumSet.of(options[0], options);
		JdkRecorder jdk = new JdkRecorder(real.toNioPath());
		Files.walkFileTree(real.toNioPath(), opts, maxDepth, jdk);
		JdkRecorder faked = new JdkRecorder(fake.root().toNioPath());
		fake.walk(fake.root().toNioPath(), opts, maxDepth, faked);
		expectEqual(canonical(jdk.log), canonical(faked.log));
	}


	@Test
	public void testFakeTreeMatchesJdkWalkWithSymbolicLinks() throws IOException
	{
		String[] entries = { "a/x=x", "a/b/y=y", "f=f", "fl -> f", "dl -> a", "broken -> missing", "a/up -> .." };
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix()))
		{
			FilePath real = TestTree.create(FilePath.of(fs.getPath("/test")).createDirectories(), entries);
			FakeTree fake = FakeTree.of(ROOT, entries);
			for (int maxDepth : new int[] { Integer.MAX_VALUE, 2, 1, 0 })
			{
				expectSameCallbacks(real, fake, maxDepth);
				expectSameCallbacks(real, fake, maxDepth, FileVisitOption.FOLLOW_LINKS);
			}
		}
	}


	@Test
	public void testFakeTreeMatchesJdkWalkWithJunctions(@FilePathTempDir FilePath temp) throws IOException
	{
		// TestTree skips the test where junctions can't be created
		String[] entries = { "a/x=x", "j => a", "gone/", "bj => gone", "a/up => .." };
		FilePath real = TestTree.create(temp.resolve("r").createDirectories(), entries);
		Files.delete(real.resolve("gone").toNioPath());
		FakeTree fake = FakeTree.of(ROOT, "a/x=x", "j => a", "bj => gone", "a/up => ..");
		// without FOLLOW_LINKS the JDK enters a junction, so a/up loops until the depth limit
		for (int maxDepth : new int[] { 4, 1 })
		{
			expectSameCallbacks(real, fake, maxDepth);
			expectSameCallbacks(real, fake, maxDepth, FileVisitOption.FOLLOW_LINKS);
		}
	}
}
