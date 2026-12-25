package jd.commons.io;


import static jd.commons.io.fluent.FluentIO.*;
import java.io.File;
import java.io.IOException;


class FileTreeFs
{
	public final FilePath root;
	public final FilePath root_atxt;
	public final FilePath root_sub;
	public final FilePath root_sub_btxt;


	public FileTreeFs(File root) throws IOException
	{
		this(FilePath.of(root));
	}


	public FileTreeFs(FilePath root) throws IOException
	{
		this.root = root;

		root_atxt = root.resolve("a.txt");
		Chars.fromString("abc").write().asUtf8().to(root_atxt);

		root_sub = root.resolve("sub");
		root_sub.createDirectory();

		root_sub_btxt = root_sub.resolve("b.txt");
		Chars.fromString("1234567890").write().asUtf8().to(root_sub_btxt);
	}
}
