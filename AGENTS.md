# jd.commons: agent cheat sheet (v1.3.0, Java 11+, zero runtime deps)
Maven: io.github.jdlib:jd.commons:1.3.0

## Grammar (learn this, then guess)
- Sources: Bytes.from(path|file|stream|bytes) | Resource.if("a/b.txt") | Chars.from(reader) / Chars.fromString(s); FilePath.of(p).read() only reads
  (import static jd.commons.io.fluent.FluentIO.*;  Bytes/Chars are static fields, not classes)
- Charset is MANDATORY before any char op: .asUtf8() | .asLatin1() | .asAscii() | .as(cs)
- Read terminals: bytes .all() / .first(n);  chars .all() -> String, .lines().[.trim()|.removeBlank()].toList()/first()/forEach()
- Write: FilePath.write()[.append()].asUtf8().string(s) | .lines(...) | .bytes(b)   (lines use System.lineSeparator())
- Copy source to target: <source>.write().to(target)   e.g. Resource.of(n).write().to(file); Chars.from(r).write().asUtf8().to(path)
- Result as String: <charSource>.write().toText()   (NOT toString())
- Error modes (insert before terminal): .unchecked() -> throws only runtime exceptions
  .throwing(MyEx::new)  |  .silent(e -> log.warn("error", e)) -> returns the Exception (null on success); never use silent() without a logger
- Two-step builders MUST be terminated: copy().to(x) | move().to(x) | copy().toSibling("n")

## Files
FilePath.of(..) wraps Path; Files.* static methods become instance methods (see @see Files#...).
- exists(), isDirectory(), size(), getName(), resolve(..), toNioPath(), toFile()
- getEntryType() (the path itself; .isLink() == symlink or junction | 
- getTargetType() (follows links); isDirectory()/isRegularFile()/existss() follo links
- children()<.glob("*.txt")><.filter(p)>.toList()/size()/delete()     (non-recursive)
- write().append() appends to an existing or creates a missing file
- FileTree is immutable: excludeRoot() | excludeDirs() | pruneDirs(p) | followLinks() | maxDepth(n) | filterFiles/filterDirs(p) return a new tree
- on Windows deleteRecursively() deletes directory junctions without descending
- deleteRecursively()  |  delete() (fails on non-empty dir)  |  deleteIfExists()
  (tree delete continues after failures, then throws them: several as one FileSystemException with suppressed)
- FileTree.of(dir).excludeRoot().copy(REPLACE_EXISTING).to(dest)   copies CONTENTS of dir into dest
  (existing files: fail by default | REPLACE_EXISTING | FileTree.TreeCopyOption.SKIP_EXISTING keeps them)
  (without excludeRoot(): creates dest/<dirName>/...)
- predicates take a FileTree.Entry: getPath() getRelativePath() getName() getDepth() getType() isDirectory() getAttributes()
- FileTree.of(dir).filterFiles(e -> ...).toList() (filterFiles also tests links) | .findFirst(e -> ...) -> Optional<Entry>
- tree.accept(e -> ...) is a FileTree.Visitor: visit(entry), optional exit(dir) | failed(path, e) (default throws) | pruned(dir)
- delete matching files, keep all dirs: FileTree.of(dir).excludeDirs().filterFiles(..).delete()   (a delete() with filter or maxDepth but without excludeDirs() throws)
- pruneDirs(e -> e.getName().equals(".git")) prunes subtrees; excludeDirs(): dirs are no members, copy() creates only dirs that receive a file
- Temp: try (FilePath.Closeable t = FilePath.of(Files.createTempDirectory("x")).toCloseable()) {..}  // deletes recursively

## Resources
Resource.of("dir/file.txt")   NO leading slash (ClassLoader-relative, loader = jd.commons' own CL)
.loadBy(MyClass.class) -> Class-relative (package-relative names) | .loadBy(ResourceLoader.context())
.exists() | .checkExists() | .asUtf8().read().all() | .getInputStream() (throws if missing)

## Check (argument validation)
Throws IllegalArgumentException for EVERYTHING, including null (not NPE). 2nd arg is the NAME, not a message.
Check.notNull(x,"x") | notEmpty(s|coll|map|array,"s") | notBlank(s,"s") | isTrue(cond,"cond desc") | isA(o,Type.class,"o")
Check.value(n,"n").greater(0).lessEq(10).get()   (int/long/double; finite()/notNaN() only for double)
Check.size(coll,"c").greater(0).indexValid(i, "i") | .rangeValid(start,end) (end exclusive) | Check.elems(list,"l").notEmpty().noneNull()
Check.path(p,"p").exists().isFile() | Check.file(f,"f").isDir()
Messages contain values: don't run value-printing checks on personal data.

## Config
Config c = new PropsConfig() / PropsConfig.readProps().asUtf8().from(file) / MapConfig.getenv() / PropsConfig.system()
c.get("k").value() | .asInt() (trims; throws if missing/malformed) | .asIntOr(8080) (default only if missing/empty; malformed throws)
.notEmpty().asFile() | .asEnumOr(E.class, d) | c.set("k").to(4.5) | Config.concat(a,b) | c.prefix("app.") (include the dot) | c.immutable() (read-only view)
asBoolean() ignores case and trims, accepts true/false. 

## Checked lambdas (package jd.commons.function)
XFunction<Path,String,IOException> f = Files::readString;  stream.map(XFunction.unchecked(f))
(XFunction.unchecked(Files::readString) needs a target type, e.g. as argument of map(...));
UncheckedException.wrap(e) | UncheckedException.wrapCaught(e) | return UncheckedException.rethrow(e, IOException.class), also covers UncheckedIOException

## Processes (package jd.commons.process)
ProcessRunner.of("git", "status").dir(path).timeout(Duration.ofSeconds(30)).run() (immutable, output collected in memory
.checkExit() throws ExitException (getResult()) | .exitCode() | .stdout()/.stderr() are ByteSources: .asUtf8().read().all()
.input(bytes) | .env("K", "v") (null removes) | .mergeStderr() | .maxOutput(bytes) | .inheritOutput() for large output
timeout -> ProcessRunner.TimeoutException (getStdout() has the partial output
