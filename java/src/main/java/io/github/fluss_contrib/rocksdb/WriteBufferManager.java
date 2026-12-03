// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

/**
 * Java wrapper over native write_buffer_manager class
 */
public class WriteBufferManager extends RocksObject {
  /**
   * Construct a new instance of WriteBufferManager.
   * <p>
   * Check <a href="https://github.com/facebook/rocksdb/wiki/Write-Buffer-Manager">
   *     https://github.com/facebook/rocksdb/wiki/Write-Buffer-Manager</a>
   * for more details on when to use it
   *
   * @param bufferSizeBytes buffer size(in bytes) to use for native write_buffer_manager.
   *     Zero enables cache charging only for the lifetime of this manager.
   * @param cache cache whose memory should be bounded by this write buffer manager
   * @param allowStall if set true, it will enable stalling of writes when memory_usage() exceeds
   *     buffer_size.
   *        It will wait for flush to complete and memory usage to drop down.
   */
  public WriteBufferManager(
      final long bufferSizeBytes, final Cache cache, final boolean allowStall) {
    super(newWriteBufferManagerInstance(bufferSizeBytes, cache.nativeHandle_, allowStall));
    this.allowStall_ = allowStall;
  }

  public WriteBufferManager(final long bufferSizeBytes, final Cache cache){
    this(bufferSizeBytes, cache, false);
  }

  public boolean allowStall() {
    return allowStall_;
  }

  /**
   * Changes the soft memtable memory threshold shared by all databases using this manager, in
   * bytes. Existing memory is not freed synchronously. Subsequent writes can trigger flushes
   * according to the new budget and this manager's flush and stall policies.
   * <p>If {@code allowStall} is enabled, shrinking the budget below aggregate memory usage can
   * stall writes to any database sharing this manager. A write only schedules flushes in its own
   * database; it does not flush another database's memtables. If the memory belongs to an idle
   * database, explicitly flushing that database may be needed to let memory usage drop and resume
   * writes. Raising the budget above memory usage can also clear the stall. Writes with
   * {@link WriteOptions#setNoSlowdown(boolean) noSlowdown} fail with a {@link RocksDBException}
   * whose status code is {@link Status.Code#Incomplete} instead of waiting for a stall to clear.
   * <p>Callers must serialize calls to this method on the same manager.
   *
   * @param bufferSizeBytes new memory budget in bytes
   *
   * @throws IllegalArgumentException if bufferSizeBytes is not positive or exceeds SIZE_MAX / 7,
   *     preventing overflow when native code calculates the mutable memtable limit. The maximum
   *     is 613566756 bytes on 32-bit platforms and 2635249153387078802 bytes on 64-bit platforms.
   * @throws IllegalStateException if this manager was constructed with a zero budget
   */
  public void setBufferSize(final long bufferSizeBytes) {
    assert (isOwningHandle());
    if (bufferSizeBytes <= 0) {
      throw new IllegalArgumentException("bufferSizeBytes must be positive");
    }
    if (!setBufferSize(nativeHandle_, bufferSizeBytes)) {
      throw new IllegalStateException("Cannot resize a cache-charge-only write buffer manager");
    }
  }

  /**
   * Returns the bytes successfully reserved in the associated cache for this manager's memtables.
   * Rounding and delayed release can make this value exceed actual memtable memory usage.
   * If the cache rejects a reservation, this value can be lower than actual memtable memory usage.
   *
   * @return reserved cache bytes
   */
  public long getReservedCacheBytes() {
    assert (isOwningHandle());
    return getReservedCacheBytes(nativeHandle_);
  }

  private static long newWriteBufferManagerInstance(
      final long bufferSizeBytes, final long cacheHandle, final boolean allowStall) {
    RocksDB.loadLibrary();
    return newWriteBufferManager(bufferSizeBytes, cacheHandle, allowStall);
  }
  private static native long newWriteBufferManager(
      final long bufferSizeBytes, final long cacheHandle, final boolean allowStall);
  private static native boolean setBufferSize(final long handle, final long bufferSizeBytes);
  private static native long getReservedCacheBytes(final long handle);

  @Override
  protected void disposeInternal(final long handle) {
    disposeInternalJni(handle);
  }

  private static native void disposeInternalJni(final long handle);

  private final boolean allowStall_;
}
