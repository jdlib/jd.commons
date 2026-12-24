package jd.commons.check;


import java.nio.file.Path;


/**
 * PathLike can provide a Path.
 * Its main purpose is to be being implemented by jd.commons.io.FilePath,
 * so we can do the same checks on FilePath as on Path,
 * without needing to making the check package dependent on the io package.
 */
public interface PathLike
{
	/**
	 * @return a Path.
	 */
	public Path toNioPath();
}
