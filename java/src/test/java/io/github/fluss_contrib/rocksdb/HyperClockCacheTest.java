//  Copyright (c) Meta Platforms, Inc. and affiliates.
//
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class HyperClockCacheTest {
  @Rule public TemporaryFolder dbFolder = new TemporaryFolder();

  @Test
  public void newHyperClockCache() throws RocksDBException {
    RocksDB.loadLibrary();
    try (Cache cache = new HyperClockCache(1024 * 1024, 0, 8, false)) {
      BlockBasedTableConfig tableConfing = new BlockBasedTableConfig();
      tableConfing.setBlockCache(cache);
      try (Options options = new Options()) {
        options.setTableFormatConfig(tableConfing);
        options.setCreateIfMissing(true);
        try (RocksDB db = RocksDB.open(options, dbFolder.getRoot().getAbsolutePath())) {
          db.put("testKey".getBytes(), "testData".getBytes());
          // no op
          assertThat(cache.getUsage()).isGreaterThanOrEqualTo(0);
          assertThat(cache.getPinnedUsage()).isGreaterThanOrEqualTo(0);
        }
      }
    }
  }

  @Test
  public void resizeAutoSizedCache() throws Exception {
    RocksDB.loadLibrary();
    for (final int numShardBits : new int[] {0, 1}) {
      final long smallCapacity = 1024 * 1024;
      try (final Cache cache = new HyperClockCache(16 * smallCapacity, 0, numShardBits, true);
           final Options options =
               new Options()
                   .setCreateIfMissing(true)
                   .setCompressionType(CompressionType.NO_COMPRESSION)
                   .setTableFormatConfig(new BlockBasedTableConfig().setBlockCache(cache));
           final FlushOptions flushOptions = new FlushOptions().setWaitForFlush(true)) {
        cache.setCapacity(smallCapacity);
        try (final RocksDB db = RocksDB.open(options, dbFolder.newFolder().getAbsolutePath())) {
          final byte[] value = new byte[4096];
          for (int i = 0; i < 1536; ++i) {
            Arrays.fill(value, (byte) i);
            db.put(Integer.toString(i).getBytes(StandardCharsets.UTF_8), value);
          }
          db.flush(flushOptions);
          for (final long capacity : new long[] {smallCapacity, 16 * smallCapacity}) {
            cache.setCapacity(capacity);
            assertThat(db.getLongProperty("rocksdb.block-cache-capacity")).isEqualTo(capacity);
            for (int i = 0; i < 1536; ++i) {
              Arrays.fill(value, (byte) i);
              assertThat(db.get(Integer.toString(i).getBytes(StandardCharsets.UTF_8)))
                  .isEqualTo(value);
            }
            assertThat(cache.getUsage()).isLessThanOrEqualTo(capacity);
            if (capacity > smallCapacity) {
              assertThat(cache.getUsage()).isGreaterThan(smallCapacity);
            }
          }
        }
      }
    }
  }
}
