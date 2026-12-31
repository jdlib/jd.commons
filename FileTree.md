# jd.commons.io.FileTree

`FileTree` represents a root file and all its descendants, constructed from a `java.io.File`, `java.nio.file.Path` or `jd.commons.io.FilePath`.

If the root does not exist then the FileTree is empty. If the root is a regular file, the tree consists of just that file. If the root is a directory, the tree consists of the directory and all its descendants.

Given a `FileTree` you can
- list the tree members, or find the first member which matches a predicate
- delete all tree elements
- copy all tree elements to a target destination
- visit the tree members with a `FileTree.Visitor`

```java
FilePath srcDir = ...
FilePath targetDir = ...
FileTree srcTree = FileTree.of(srcDir);
srcTree.copy().to(targetDir);
srcTree.delete();
```

`FileTree` is immutable: each setting returns a new tree, so one tree can be used for several operations, and from several threads. A tree holds no snapshot of the files: each operation walks the file system again.

## Selecting members

Every operation acts on the same members: `toList()` previews what `copy()` and `delete()` act on.

| Setting | Effect |
|---|---|
| `excludeRoot()` | The root is no member. Copy puts the content of the root into the target. |
| `excludeDirs()` | Directories are no members, the tree consists of files, links and other entries. Copy creates only the directories which receive a member. |
| `filterFiles(p)` | Only entries which are no directory and match `p` are members: files, links and other entries. |
| `filterDirs(p)` | Only directories which match `p` are members. A directory the filter rejects is still walked: its content can be members. |
| `pruneDirs(p)` | Directories which match `p` are no members, and nothing below them is walked. |
| `maxDepth(n)` | The root has depth 0. A directory at depth `n` is a member without content: copy creates it empty. |
| `followLinks()` | Links and junctions to directories are walked like directories. |

Filters combine with AND, prune predicates with OR. The root is never pruned. Filters, `pruneDirs` and `findFirst` test a `FileTree.Entry`: its path, its path relative to the root, its depth, its type (`FilePath.EntryType`) and its attributes.

The difference between hiding and pruning matters most for delete: a directory which `filterDirs` hides keeps its content in the tree, a directory which `pruneDirs` prunes takes its subtree out of the tree.

Example: copy the files with ".txt" extension to a target directory, then delete them in the source:

```java
FileTree txtFiles = srcTree.excludeDirs().filterFiles(e -> e.getName().endsWith(".txt"));
txtFiles.copy().to(targetDir); // creates only the directories which contain .txt files
txtFiles.delete();             // deletes the .txt files, keeps all directories
```

These are two walks, not an atomic move: a file which appears or changes between them may be deleted without being copied. Use this only on input no other process changes.

## Links and special entries

By default a tree does not follow links. Symbolic links and Windows junctions are leaves of the tree: the walk does not enter them.

| Entry | List | Copy | Delete |
|---|---|---|---|
| Directory | Member, then its content, unless pruned or at the depth limit | Created, or merged into an existing directory | Deleted after its content |
| Regular file | Member | Copied | Deleted |
| Symbolic link, also a broken one | Member, a leaf | Recreated with its target unchanged. On Windows this needs the privilege to create symbolic links | The link is deleted, not its target |
| Junction, also a broken one | Member, a leaf | Fails: Java can't recreate a junction. Exclude it with a filter or `pruneDirs`, or follow links to copy its content | The junction is deleted, not its target |
| Other entry: device, named pipe, socket, Windows app execution alias | Member | Fails before it opens the entry, since opening a pipe could block. Exclude such entries with `filterFiles(e -> e.getType() != FilePath.EntryType.OTHER)` | Deleted |

With `followLinks()` a link or junction to a directory is walked, and its entry has the type of its target. A broken symbolic link stays a link member. A broken junction, or a link which leads back to a directory the walk is inside, is an error with `NoSuchFileException` or `FileSystemLoopException`, unless `pruneDirs` prunes it: for such a link the predicate sees the link itself. `delete()` does not support `followLinks()`: it removes links and never deletes through them.

If the root is a symbolic link or junction to a directory, the tree depends on whether the root is included:
- Included, the link is the tree: list reports it, copy recreates it, delete deletes the link.
- Excluded, the tree consists of the content of the directory the link leads to, reported below the link. List, copy and delete act on that content and keep the link. Links below the root are handled as the tree says.

## Copy

`copy(options).to(target)` copies the members:
- With the root included it creates `target/<root name>`, with the root excluded it copies the content into `target`. The target is created if it is missing. A root without a name, like `/`, must be excluded.
- It merges into existing directories. A file which exists in the target makes the copy fail, unless an option says otherwise: `REPLACE_EXISTING` replaces it, `FileTree.TreeCopyOption.SKIP_EXISTING` keeps it, so that a second copy adds only what is missing. Both apply to files, links and other entries in the target. A directory is never replaced by a file, and a file never by a directory: the copy fails with a `FileSystemException`, also with `SKIP_EXISTING`, which would hide the conflict.
- The target itself may be reached through a link, but the copy never writes through a link or junction below the target, which could lead outside of it: it fails with a `FileSystemException`.
- It refuses a target which is the root or inside it, and a target above the root if the copy would overwrite source files, like copying `dist/app` with its content into `dist` while `dist/app/app` exists. With `followLinks()` it never descends into a directory it has written to.
- With `COPY_ATTRIBUTES` a directory the copy creates gets the attributes of its source directory, including its last modified time. An existing directory keeps its attributes.
- `NOFOLLOW_LINKS` together with `followLinks()` is rejected: the copy follows the same links as the walk.
- The copy stops at the first failure. Files copied before stay in the target.

## Delete

`delete()` deletes the members and returns how many entries it deleted:
- A directory is deleted after its content. A pruned directory, and the directories which contain it, stay. On Windows, entries with the read-only attribute are deleted too. If such a delete fails anyway, the attribute is set again.
- A tree with a filter or a max depth can only be deleted if it excludes directories, else it would be unclear which directories to delete: `delete()` throws an `IllegalStateException`.
- It goes on after an entry it can't delete, for example a file another process holds open on Windows, and after a directory it can't read. It keeps the directories which contain a failed entry. Then it throws the failure, or for several failures one `FileSystemException` which carries the first 64 as suppressed exceptions.
- It refuses a tree whose root is a file system root, like `/` or `C:\`, also if the root is excluded or leads there through `..`, a link or a junction: it throws an `IllegalStateException` before deleting anything.
- It is not safe against a concurrent change of the tree: if another process replaces a directory by a link while the delete walks the tree, the delete may follow the link and delete outside the tree. Delete only trees which no untrusted process can write to. `SecureDirectoryStream`, which would prevent this, is not available on all file systems, for example not on Windows.

## Visiting

`accept(visitor)` reports the members to a `FileTree.Visitor`:
- `visit(entry)` for each member, a directory before its content.
- `exit(dir)` after the content of each member directory. `visit` and `exit` pair up for every entry whose `isDirectory()` is true. A link or junction which is not followed is no directory.
- `failed(path, exception)` for each error, also of an entry which is no member, like a hidden directory or an excluded root. By default it throws the exception, which ends the walk. If it returns, the walk goes on.
- `pruned(dir)` for each directory which `pruneDirs` prunes.

The walk is depth-first. The order of siblings is that of the file system and is unspecified. A visitor can't steer the walk, so that `accept` reaches the same entries as copy and delete. To end a search early, use `findFirst(predicate)`. `toList()` returns the paths in the order of `accept`.

A missing root gives an empty tree for every operation. A root which exists but can't be read is an error: `toList()`, `findFirst`, copy and delete throw it, and `accept` reports it to `failed`.

## Design decisions

- **One tree type for all operations.** Copy and delete share almost all settings, and one selection serves several operations, as in the example above. Settings only one operation needs belong to that operation, like the options of `copy()`.
- **The JDK walker.** `FileTree` walks with `Files.walkFileTree`, which takes the attributes of each entry from the directory listing on Windows. A walker based on `DirectoryStream` measured about 8 times slower on a tree of 22,000 entries. The package-private `FileTreeWalk` is the only class which knows the quirks of the JDK walker: it opens a junction like a directory, reports a directory at the depth limit as a file, and reports a followed junction with its own attributes on Windows. Tests replay the JDK walker with a fake tree, which a contract test compares with real walks on Jimfs and on Windows.
- **Junctions are leaves.** Following a junction by default let list, copy and delete reach different entries, and could loop. Use `followLinks()` to walk through links and junctions.
- **No per-case link options.** If a caller needs to follow junctions but keep symbolic links, add one named policy for that combination, not a boolean per link kind.
- **No `deleteFiles()` shorthand.** `excludeDirs().delete()` is short enough, and the error of a filtered delete names `excludeDirs()`.
