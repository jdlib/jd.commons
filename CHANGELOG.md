# Changelog

## [2.0.0] (upcoming)
The next release will be 2.0.0 and will contain breaking changes, for example:
- `jd.commons.util.function` will move to `jd.commons.function`
- `FilePath.createLink()` / `createSymbolicLink()` become `createHardLinkTo()` / `createSymbolicLinkTo()`
- new packages `jd.commons.process` and `jd.commons.function`

## [1.2.0] - 2026-04-13
- feature: added `jd.commons.io.FileName` (base name extensions, `hasExtension`) and `FilePath#getFileName()`
- feature: added `FilePath#ancestors()` to iterate and filter the parent directories of a path
- feature: added `Resource#of(String...)` to build a resource name from parts
- feature: added `Check.file(..).exists()`, `.get()` and `Check.path(..).exists()`
- feature: added `XPredicate#TRUE()` and `#FALSE()`
- feature: added `jd.commons.util.Slice`, a JSON Path array slice for lists and arrays
- breaking: `FilePath#getExtension()` and `#getExtensionOr()` moved to `FileName`, use `getFileName().getExtension()`
- breaking: `FilePath.Children#count()` renamed to `size()`, and `Children` is now immutable
- breaking: renamed `FilePath.ByteOpen`, `ByteRead`, `ByteWrite` to `PathOpen`, `PathRead`, `PathWrite`
- breaking: renamed `CharWritable#of(..)` to `CharWritable#from(..)`


## [1.1.0] - 2025-10-27
- feature: added `jd.commons.io.FilePath#Closeable`
- feature: added `jd.commons.io.FilePath#createTempDir` and `#createTempFile`
- feature: improved error messages in `jd.commons.util.GetString`
- fix: made `jd.commons.check.CheckSize` public


## [1.0.0]
- Initial release