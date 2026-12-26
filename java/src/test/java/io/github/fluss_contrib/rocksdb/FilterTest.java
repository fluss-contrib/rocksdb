// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Map;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FilterTest {
  private static final int KEYS_PER_BATCH = 2048;

  @Rule public final TemporaryFolder folder = new TemporaryFolder();

  @ClassRule
  public static final RocksNativeLibraryResource ROCKS_NATIVE_LIBRARY_RESOURCE =
      new RocksNativeLibraryResource();

  @Test
  public void filter() {
    // new Bloom filter
    final BlockBasedTableConfig blockConfig = new BlockBasedTableConfig();
    try(final Options options = new Options()) {

      try(final Filter bloomFilter = new BloomFilter()) {
        blockConfig.setFilterPolicy(bloomFilter);
        options.setTableFormatConfig(blockConfig);
      }

      try(final Filter bloomFilter = new BloomFilter(10)) {
        blockConfig.setFilterPolicy(bloomFilter);
        options.setTableFormatConfig(blockConfig);
      }

      try(final Filter bloomFilter = new BloomFilter(10, false)) {
        blockConfig.setFilterPolicy(bloomFilter);
        options.setTableFormatConfig(blockConfig);
      }
    }
  }

  @Test
  public void ribbonFilterPolicy() {
    try (final RibbonFilterPolicy policy = new RibbonFilterPolicy(10.0);
         final RibbonFilterPolicy hybrid = new RibbonFilterPolicy(10.0, 0);
         final RibbonFilterPolicy pure = new RibbonFilterPolicy(10.0, -1);
         final RibbonFilterPolicy otherBits = new RibbonFilterPolicy(9.5)) {
      assertThat(policy).isEqualTo(hybrid).isNotEqualTo(pure).isNotEqualTo(otherBits);
      assertThat(policy.hashCode()).isEqualTo(hybrid.hashCode());
      assertThat(new BlockBasedTableConfig().setFilterPolicy(policy).filterPolicy())
          .isSameAs(policy);
    }
  }

  @Test
  public void ribbonFilterOnFlush() throws IOException, RocksDBException {
    final long ribbonFilterSize = filterSize(-1, false);
    final long bloomOnFlushFilterSize = filterSize(0, false);
    assertThat(ribbonFilterSize).isLessThan(bloomOnFlushFilterSize);
  }

  @Test
  public void ribbonFilterBoundaryParameters() throws IOException, RocksDBException {
    try (final RibbonFilterPolicy policy = new RibbonFilterPolicy(0.0, -1);
         final Options options = optionsWithFilter(policy);
         final RocksDB db = RocksDB.open(options, folder.newFolder().getAbsolutePath())) {
      writeAndFlush(db, "a");
      final Map<String, TableProperties> tables = db.getPropertiesOfAllTables();
      assertThat(tables).hasSize(1);
      final TableProperties properties = tables.values().iterator().next();
      assertThat(properties.getFilterSize()).isZero();
      verifyKeys(db, "a");
    }

    final long hybridCompactedSize = filterSize(0, true);
    final long alwaysBloomCompactedSize = filterSize(Integer.MAX_VALUE, true);
    assertThat(hybridCompactedSize).isLessThan(alwaysBloomCompactedSize);
  }

  private long filterSize(final int bloomBeforeLevel, final boolean compact)
      throws IOException, RocksDBException {
    try (final RibbonFilterPolicy policy = new RibbonFilterPolicy(10.0, bloomBeforeLevel);
         final Options options = optionsWithFilter(policy);
         final RocksDB db = RocksDB.open(options, folder.newFolder().getAbsolutePath())) {
      writeAndFlush(db, "a");
      if (compact) {
        writeAndFlush(db, "b");
        db.compactRange();
      }
      final Map<String, TableProperties> tables = db.getPropertiesOfAllTables();
      assertThat(tables).hasSize(1);
      final TableProperties properties = tables.values().iterator().next();
      assertRibbonFilterProperties(properties);
      verifyKeys(db, compact ? new String[] {"a", "b"} : new String[] {"a"});
      return properties.getFilterSize();
    }
  }

  @Test
  public void bloomAndRibbonFilters() throws RocksDBException {
    final String path = folder.getRoot().getAbsolutePath();
    try (final BloomFilter policy = new BloomFilter(10.0);
         final Options options = optionsWithFilter(policy);
         final RocksDB db = RocksDB.open(options, path)) {
      writeAndFlush(db, "a");
    }
    try (final RibbonFilterPolicy policy = new RibbonFilterPolicy(10.0, -1);
         final Options options = optionsWithFilter(policy);
         final RocksDB db = RocksDB.open(options, path)) {
      writeAndFlush(db, "b");
      final Map<String, TableProperties> tables = db.getPropertiesOfAllTables();
      assertThat(tables).hasSize(2);
      final TableProperties bloomTable = tableWithFilter(tables, "bloomfilter");
      final TableProperties ribbonTable = tableWithFilter(tables, "ribbonfilter");
      assertThat(bloomTable.getFilterSize()).isPositive();
      assertThat(ribbonTable.getFilterSize()).isPositive().isLessThan(bloomTable.getFilterSize());
      verifyKeys(db, "a", "b");

      db.compactRange();
      final Map<String, TableProperties> compactedTables = db.getPropertiesOfAllTables();
      assertThat(compactedTables).isNotEmpty();
      compactedTables.values().forEach(FilterTest::assertRibbonFilterProperties);
      verifyKeys(db, "a", "b");
    }
    try (final BloomFilter policy = new BloomFilter(10.0);
         final Options options = optionsWithFilter(policy);
         final RocksDB db = RocksDB.open(options, path)) {
      verifyKeys(db, "a", "b");
    }
  }

  private static TableProperties tableWithFilter(
      final Map<String, TableProperties> tables, final String policyName) {
    for (final TableProperties properties : tables.values()) {
      if (policyName.equals(properties.getFilterPolicyName())) {
        return properties;
      }
    }
    throw new AssertionError("No table with filter policy " + policyName);
  }

  private static void assertRibbonFilterProperties(final TableProperties properties) {
    assertThat(properties.getFilterPolicyName()).isEqualTo("ribbonfilter");
    assertThat(properties.getFilterSize()).isPositive();
  }

  private static Options optionsWithFilter(final Filter policy) {
    return new Options().setCreateIfMissing(true).setTableFormatConfig(
        new BlockBasedTableConfig().setFilterPolicy(policy));
  }

  private static void writeAndFlush(final RocksDB db, final String suffix) throws RocksDBException {
    for (int i = 0; i < KEYS_PER_BATCH; i++) {
      final byte[] key = (i + suffix).getBytes(UTF_8);
      db.put(key, key);
    }
    try (final FlushOptions flush = new FlushOptions().setWaitForFlush(true)) {
      db.flush(flush);
    }
  }

  private static void verifyKeys(final RocksDB db, final String... suffixes)
      throws RocksDBException {
    for (int i = 0; i < KEYS_PER_BATCH; i++) {
      for (final String suffix : suffixes) {
        final byte[] key = (i + suffix).getBytes(UTF_8);
        assertThat(db.get(key)).isEqualTo(key);
      }
      assertThat(db.get((i + "missing").getBytes(UTF_8))).isNull();
    }
  }
}
