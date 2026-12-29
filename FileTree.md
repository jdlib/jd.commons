# jd.commons.io.FileTree

`FileTree` represents a root file and all its descendants, constructed from a `java.io.File`, `java.nio.file.Path` or `jd.commons.io.FilePath`.

If the root does not exist then the FileTree is empty. If the root is a regular file, the tree consists of just that file. If the root is a directory, the tree consists of the directory and all its descendants.

Given a `FileTree` you can 
- stream the tree elements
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
- apply to descendants matching a filter
- apply to descendants up to a certain depth
- follow symbolic links

`FileTree` is immutable: each restriction returns a new tree, so a restricted tree can be used for several operations.

Example: Copy the files with ".txt" extension to a target directory, then delete them in the source:

	FileTree txtFiles = srcTree.filterFiles((file,attr) -> file.getName().endsWith(".txt"));
	txtFiles.copy().to(targetDir);
	txtFiles.excludeRoot().delete();
