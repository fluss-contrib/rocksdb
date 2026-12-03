// Copyright (c) Meta Platforms, Inc. and affiliates.
// This source code is licensed under both the GPLv2 (found in the
// COPYING file in the root directory) and Apache 2.0 License
// (found in the LICENSE.Apache file in the root directory).
package io.github.fluss_contrib.rocksdb;

/** Whether a metadata allocation is charged to the block cache. */
public enum CacheUsageDecision {
  /** Use the native default for the role. */
  FALLBACK((byte) 0),
  /** Charge allocations for the role. */
  ENABLED((byte) 1),
  /** Do not charge allocations for the role. */
  DISABLED((byte) 2);

  private final byte value;

  CacheUsageDecision(final byte value) {
    this.value = value;
  }

  byte getValue() {
    return value;
  }
}
