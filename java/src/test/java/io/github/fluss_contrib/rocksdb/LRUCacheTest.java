// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.fluss_contrib.rocksdb.util.Environment;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LRUCacheTest {
  @Rule public TemporaryFolder dbFolder = new TemporaryFolder();
  @ClassRule
  public static final RocksNativeLibraryResource ROCKS_NATIVE_LIBRARY_RESOURCE =
      new RocksNativeLibraryResource();

  @Test
  public void newLRUCache() {
    final long capacity = 80000000;
    final int numShardBits = 16;
    final boolean strictCapacityLimit = true;
    final double highPriPoolRatio = 0.5;
    final double lowPriPoolRatio = 0.5;
    try (final Cache lruCache = new LRUCache(
             capacity, numShardBits, strictCapacityLimit, highPriPoolRatio, lowPriPoolRatio)) {
      //no op
      assertThat(lruCache.getUsage()).isGreaterThanOrEqualTo(0);
      assertThat(lruCache.getPinnedUsage()).isGreaterThanOrEqualTo(0);
    }
  }

  @Test
  public void resizeSharedCache() throws Exception {
    try (final Cache cache = new LRUCache(8 * 1024 * 1024);
         final Options options = new Options().setCreateIfMissing(true).setTableFormatConfig(
             new BlockBasedTableConfig().setBlockCache(cache));
         final RocksDB first = RocksDB.open(options, dbFolder.newFolder().getAbsolutePath());
         final RocksDB second = RocksDB.open(options, dbFolder.newFolder().getAbsolutePath())) {
      for (final long capacity : new long[] {1024 * 1024, 16 * 1024 * 1024, 0}) {
        cache.setCapacity(capacity);
        assertThat(first.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(capacity);
        assertThat(second.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(capacity);
      }
      assertThatThrownBy(() -> cache.setCapacity(-1)).isInstanceOf(IllegalArgumentException.class);
      if (Environment.is64Bit()) {
        cache.setCapacity(1L << 32);
        assertThat(first.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(1L << 32);
        assertThat(second.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(1L << 32);
      } else {
        final long maxCapacity = (1L << 32) - (1 << 19);
        cache.setCapacity(maxCapacity);
        assertThatThrownBy(() -> cache.setCapacity(maxCapacity + 1))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.setCapacity(1L << 32))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(first.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(maxCapacity);
        assertThat(second.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(maxCapacity);
      }
    }
  }
}
