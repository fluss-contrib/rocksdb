// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

public abstract class Cache extends RocksObject {
  protected Cache(final long nativeHandle) {
    super(nativeHandle);
  }

  /**
   * Changes the capacity of this cache, shared by all databases using it, in bytes.
   * Reducing capacity may evict entries; pinned entries can delay reclamation.
   * A zero capacity is allowed. Cache implementation limits still apply when growing capacity.
   *
   * @param capacityBytes new capacity in bytes
   *
   * @throws IllegalArgumentException if capacityBytes is negative or exceeds
   *     SIZE_MAX - (2^19 - 1), reserving space for native shard rounding. On 32-bit platforms,
   *     the maximum is 2^32 - 2^19 bytes; on 64-bit platforms all nonnegative long values fit.
   */
  public void setCapacity(final long capacityBytes) {
    assert (isOwningHandle());
    if (capacityBytes < 0) {
      throw new IllegalArgumentException("capacityBytes must not be negative");
    }
    setCapacity(nativeHandle_, capacityBytes);
  }

  /**
   * Returns the memory size for the entries
   * residing in cache.
   *
   * @return cache usage size.
   *
   */
  public long getUsage() {
    assert (isOwningHandle());
    return getUsage(this.nativeHandle_);
  }

  /**
   * Returns the memory size for the entries
   * being pinned in cache.
   *
   * @return cache pinned usage size.
   *
   */
  public long getPinnedUsage() {
    assert (isOwningHandle());
    return getPinnedUsage(this.nativeHandle_);
  }

  private static native void setCapacity(final long handle, final long capacityBytes);
  private static native long getUsage(final long handle);
  private static native long getPinnedUsage(final long handle);
}
