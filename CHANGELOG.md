# Changelog

This changelog summarizes engine, Java/JNI API, and runtime compatibility
changes in published Fluss releases. For changes inherited from RocksDB, see
the upstream [HISTORY.md](https://github.com/facebook/rocksdb/blob/main/HISTORY.md).

## [v11.8.1-fluss-7] - 2026-12-26

Based on upstream RocksDB
[v11.8.1](https://github.com/facebook/rocksdb/releases/tag/v11.8.1).

### Added

- Bundle static `liburing` in Linux JNI artifacts, fall back on `EINVAL` from
  `io_uring`, and defer per-thread initialization. RocksJava exposes
  `RocksDB.setIoUringEnabled(...)`, `RocksDB.isIoUringEnabled()`, and
  `RocksDB.isIoUringSupported()`
  ([#54](https://github.com/fluss-contrib/rocksdb/pull/54)).
- Expose `RibbonFilterPolicy` in RocksJava for Ribbon and Hybrid Ribbon filters
  via `BlockBasedTableConfig.setFilterPolicy(Filter)`. Fix the
  `std::shared_ptr<const FilterPolicy>*` handle cast in `java/rocksjni/table.cc`
  ([#56](https://github.com/fluss-contrib/rocksdb/pull/56)).

## [v11.8.1-fluss-6] - 2026-12-03

Based on upstream RocksDB
[v11.8.1](https://github.com/facebook/rocksdb/releases/tag/v11.8.1).

### Added

- Resize a shared cache and adjust a shared write-buffer manager's flush
  threshold while databases are open. RocksJava also exposes the bytes that
  the manager has reserved in the cache.
- Configure per-role block-cache charging in RocksJava for table readers,
  SST file metadata, and filter construction
  ([#47](https://github.com/fluss-contrib/rocksdb/pull/47)).

## [v11.8.1-fluss-5] - 2026-10-30

Based on upstream RocksDB
[v11.8.1](https://github.com/facebook/rocksdb/releases/tag/v11.8.1).

### Fixed

- Java byte-array multi-get operations now throw `RocksDBException` when a key
  encounters a read error instead of reporting it as a missing key. This also
  applies to transaction multi-get and multi-get-for-update. Missing keys still
  return `null`; any other error fails the entire batch without additional point
  lookups ([#37](https://github.com/fluss-contrib/rocksdb/pull/37)).

## [v11.8.1-fluss-4] - 2026-10-28

Based on upstream RocksDB
[v11.8.1](https://github.com/facebook/rocksdb/releases/tag/v11.8.1).

### Added

- Added a native layout-based prefix extractor and Java/JNI `PrefixLayout` API
  for configuring prefix Bloom filters without per-key Java callbacks
  ([#33](https://github.com/fluss-contrib/rocksdb/pull/33)).

### Fixed

- Corrected published POM metadata and hardened immutable release recovery
  ([#29](https://github.com/fluss-contrib/rocksdb/pull/29)).

## [v11.8.1-fluss-3] - 2026-08-29

Based on upstream RocksDB
[v11.8.1](https://github.com/facebook/rocksdb/releases/tag/v11.8.1).

### Added

- Added the FloorSet compaction filter and its Java/JNI API
  ([#24](https://github.com/fluss-contrib/rocksdb/pull/24)).

### Changed

- Relocated the Java API and JNI entry points from `org.fluss.rocksdb` to
  `io.github.fluss_contrib.rocksdb`
  ([#27](https://github.com/fluss-contrib/rocksdb/pull/27)).

## [v11.8.1-fluss-2] - 2026-08-28

Based on upstream RocksDB
[v11.8.1](https://github.com/facebook/rocksdb/releases/tag/v11.8.1).

### Added

- Relocated the Java API and JNI entry points to `org.fluss.rocksdb` and gave
  the native library the Fluss-specific `flussrocksdbjni` identity so it can
  coexist with the upstream RocksDB JNI library
  ([#2](https://github.com/fluss-contrib/rocksdb/pull/2)).
- Hid non-JNI native symbols on all supported platforms to prevent symbol
  conflicts when both native libraries are loaded in one process
  ([#6](https://github.com/fluss-contrib/rocksdb/pull/6)).
- Added the Fluss TTL compaction filter for value and list state, including its
  Java/JNI API and failure-safe filtering behavior
  ([#14](https://github.com/fluss-contrib/rocksdb/pull/14)).

[v11.8.1-fluss-7]: https://github.com/fluss-contrib/rocksdb/releases/tag/v11.8.1-fluss-7
[v11.8.1-fluss-6]: https://github.com/fluss-contrib/rocksdb/releases/tag/v11.8.1-fluss-6
[v11.8.1-fluss-5]: https://github.com/fluss-contrib/rocksdb/releases/tag/v11.8.1-fluss-5
[v11.8.1-fluss-4]: https://github.com/fluss-contrib/rocksdb/releases/tag/v11.8.1-fluss-4
[v11.8.1-fluss-3]: https://github.com/fluss-contrib/rocksdb/releases/tag/v11.8.1-fluss-3
[v11.8.1-fluss-2]: https://github.com/fluss-contrib/rocksdb/releases/tag/v11.8.1-fluss-2
