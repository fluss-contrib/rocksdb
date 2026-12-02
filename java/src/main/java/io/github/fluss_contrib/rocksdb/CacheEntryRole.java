// Copyright (c) Meta Platforms, Inc. and affiliates.
// This source code is licensed under both the GPLv2 (found in the
// COPYING file in the root directory) and Apache 2.0 License
// (found in the LICENSE.Apache file in the root directory).
package io.github.fluss_contrib.rocksdb;

/** Metadata allocations that can be charged to a block cache. */
public enum CacheEntryRole {
  /** Memory owned by block-based table readers. */
  BLOCK_BASED_TABLE_READER,
  /** Memory owned by file metadata. */
  FILE_METADATA,
  /** Temporary memory used while constructing filters. */
  FILTER_CONSTRUCTION
}
