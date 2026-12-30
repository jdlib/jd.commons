# jd.commons.io.FileTree

`FileTree` represents a root file and all its descendants, constructed from a `java.io.File`, `java.nio.file.Path` or `jd.commons.io.FilePath`.

If the root does not exist then the FileTree is empty. If the root is a regular file, the tree consists of just that file. If the root is a directory, the tree consists of the directory and all its descendants.

Given a `FileTree` you can 
- list the tree members
- delete all tree elements
- copy all tree elements to a target destination
- visit the tree members, letting you control whether to descend into subtrees or apply changes to visited tree members

	FilePath srcDir = ...
	FilePath targetDir = ...
	FileTree srcTree = FileTree.of(srcDir);
	srcTree.copy().to(targetDir);
	srcTree.delete();
	
`FileTree` lets you restrict operations on the tree to
- exclude the root
- exclude directories, so that it consists of files and links only
- skip directories together with their subtrees
- apply to descendants matching a filter
- apply to descendants up to a certain depth
- follow symbolic links

`FileTree` is immutable: each restriction returns a new tree, so a restricted tree can be used for several operations.

Example: Copy the files with ".txt" extension to a target directory, then delete them in the source:

	FileTree txtFiles = srcTree.excludeDirs().filterFiles((file,attr) -> file.getName().endsWith(".txt"));
	txtFiles.copy().to(targetDir); // creates only the directories which contain .txt files
	txtFiles.delete();             // deletes the .txt files, keeps all directories

A tree with a filter or a max depth can only be deleted if it excludes directories: else `delete()` throws an `IllegalStateException`.
