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


import static deepdive.ExpectThat.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assumptions;


/**
 * Builds and lists small file trees for tests, in one notation:
 * <pre>
 * "sub/"          a directory
 * "a.txt"         an empty file
 * "a.txt=abc"     a file with UTF-8 content (the name ends at the first '=')
 * "link -&gt; sub"   a symbolic link, the target is taken as written (relative to the link's directory, may be missing)
 * "j =&gt; ../out"   a Windows junction, the target is relative to the junction's directory
 * </pre>
 * File operations use plain java.nio, not FilePath or FileTree, so the fixture does not depend on the code under test.
 * If the platform can't create a link or junction, the test is aborted (skipped), not failed.
 */
final class TestTree
{
	private static final String SYMLINK  = " -> ";
	private static final String JUNCTION = " => ";


	private TestTree()
	{
	}


	/**
	 * Creates the entries below root, in the given order. Missing parent directories are created.
	 * @param root an existing directory
	 * @param entries the entries, see the class comment
	 * @return root
	 * @throws IOException if an entry can't be created
	 */
	static FilePath create(FilePath root, String... entries) throws IOException
	{
		Path r = root.toNioPath();
		for (String entry : entries)
			createEntry(r, entry);
		return root;
	}


	private static void createEntry(Path root, String entry) throws IOException
	{
		int j = entry.indexOf(JUNCTION);
		int s = entry.indexOf(SYMLINK);
		if (j >= 0)
		{
			Path junction = withParents(root.resolve(entry.substring(0, j)));
			Path target   = junction.getParent().resolve(entry.substring(j + JUNCTION.length())).normalize();
			IoTestUtil.createWindowsJunction(junction, target);
		}
		else if (s >= 0)
		{
			Path link = withParents(root.resolve(entry.substring(0, s)));
			createSymlink(link, root.getFileSystem().getPath(entry.substring(s + SYMLINK.length())));
		}
		else if (entry.endsWith("/"))
			Files.createDirectories(root.resolve(entry));
		else
		{
			int eq = entry.indexOf('=');
			Path file = withParents(root.resolve(eq >= 0 ? entry.substring(0, eq) : entry));
			Files.write(file, (eq >= 0 ? entry.substring(eq + 1) : "").getBytes(UTF_8));
		}
	}


	private static Path withParents(Path p) throws IOException
	{
		Files.createDirectories(p.getParent());
		return p;
	}


	private static void createSymlink(Path link, Path target)
	{
		try
		{
			Files.createSymbolicLink(link, target);
		}
		catch (IOException | UnsupportedOperationException e)
		{
			Assumptions.abort("cannot create symbolic link: " + e);
		}
	}


	/**
	 * Tests that the result of {@link #list(FilePath)} contains exactly the given elements.
	 */
	static void expectList(FilePath root, String... elems) throws IOException
	{
		expectThat(list(root)).elems(elems);
	}


	/**
	 * Lists the tree below root (root excluded) in the notation of {@link #create(FilePath, String...)},
	 * sorted, with "/" as separator. Directories are listed explicitly ("sub/"). Links and junctions
	 * are not entered. A junction whose target is missing is listed as "j =&gt; ?".
	 * @param root an existing directory
	 * @return the entries
	 * @throws IOException if the tree can't be read
	 */
	static List<String> list(FilePath root) throws IOException
	{
		List<String> result = new ArrayList<>();
		list(root.toNioPath(), root.toNioPath(), result);
		return result;
	}


	private static void list(Path root, Path dir, List<String> out) throws IOException
	{
		List<Path> children = new ArrayList<>();
		try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir))
		{
			ds.forEach(children::add);
		}
		children.sort(null);
		for (Path p : children)
		{
			String name = slashes(root.relativize(p));
			BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
			if (a.isSymbolicLink())
				out.add(name + SYMLINK + slashes(Files.readSymbolicLink(p)));
			else if (a.isDirectory() && a.isOther())
				out.add(name + JUNCTION + junctionTarget(p));
			else if (a.isDirectory())
			{
				out.add(name + "/");
				list(root, p, out);
			}
			else if (a.isRegularFile())
			{
				String content = new String(Files.readAllBytes(p), UTF_8);
				out.add(content.isEmpty() ? name : name + "=" + content);
			}
			else
				out.add(name + " (other)");
		}
	}


	// the JDK can't read the target of a junction: derive it from the real paths
	private static String junctionTarget(Path junction)
	{
		try
		{
			Path parent = junction.getParent().toRealPath();
			return slashes(parent.relativize(junction.toRealPath()));
		}
		catch (IOException e)
		{
			return "?";
		}
		catch (IllegalArgumentException e)
		{
			return "(other drive)";
		}
	}


	private static String slashes(Path p)
	{
		return p.toString().replace('\\', '/');
	}
}
