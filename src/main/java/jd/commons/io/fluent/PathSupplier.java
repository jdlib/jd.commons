package jd.commons.io.fluent;


import java.nio.file.Path;


/**
 * Implemented by sources and targets which read or write a file.
 * Internal: used to detect a copy of a file onto itself.
 */
interface PathSupplier
{
	/**
	 * @return the path of the file, or null if it is not known
	 */
	public Path getPath();
}
