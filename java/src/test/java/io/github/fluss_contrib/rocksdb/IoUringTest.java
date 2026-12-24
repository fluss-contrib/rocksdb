//  Copyright (c) Meta Platforms, Inc. and affiliates.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class IoUringTest {
  @ClassRule
  public static final RocksNativeLibraryResource ROCKS_NATIVE_LIBRARY_RESOURCE =
      new RocksNativeLibraryResource();

  @Rule public final TemporaryFolder dbFolder = new TemporaryFolder();

  private static boolean initiallyEnabled;

  @BeforeClass
  public static void initialSetting() {
    initiallyEnabled = RocksDB.isIoUringEnabled();
    assertThat(initiallyEnabled)
        .isEqualTo(Boolean.parseBoolean(System.getenv("ROCKSDB_IO_URING_ENABLED")));
  }

  @AfterClass
  public static void restoreInitialSetting() {
    RocksDB.setIoUringEnabled(initiallyEnabled);
  }

  @After
  public void disableIoUring() {
    RocksDB.setIoUringEnabled(false);
  }

  @Test
  public void toggleIoUring() {
    RocksDB.setIoUringEnabled(true);
    assertThat(RocksDB.isIoUringEnabled()).isTrue();
    RocksDB.setIoUringEnabled(false);
    assertThat(RocksDB.isIoUringEnabled()).isFalse();
  }

  @Test
  public void bufferedReads() throws RocksDBException {
    assumeTrue(RocksDB.isIoUringSupported());
    checkReads(false, false);
    checkReads(false, true);
  }

  @Test
  public void directReads() throws RocksDBException {
    assumeTrue(RocksDB.isIoUringSupported());
    checkReads(true, false);
    checkReads(true, true);
  }

  private static RocksDB openDb(final DBOptions options, final File path,
      final ColumnFamilyOptions cfOptions, final List<ColumnFamilyHandle> handles)
      throws RocksDBException {
    try {
      return RocksDB.open(options, path.getAbsolutePath(),
          Collections.singletonList(
              new ColumnFamilyDescriptor(RocksDB.DEFAULT_COLUMN_FAMILY, cfOptions)),
          handles);
    } catch (final RocksDBException e) {
      if (options.useDirectReads() && e.getStatus() != null
          && e.getStatus().getCode() == Status.Code.InvalidArgument && e.getMessage() != null
          && (e.getMessage().contains("Direct I/O is not supported")
              || e.getMessage().contains("Invalid argument"))) {
        assumeNoException("O_DIRECT is unavailable", e);
      }
      throw e;
    }
  }

  private void checkReads(final boolean direct, final boolean enabled) throws RocksDBException {
    RocksDB.setIoUringEnabled(enabled);
    final File path = new File(dbFolder.getRoot(), enabled ? "enabled" : "disabled");
    final List<ColumnFamilyHandle> handles = new ArrayList<>();
    try (final Statistics statistics = new Statistics();
         final DBOptions options =
             new DBOptions().setCreateIfMissing(true).setUseDirectReads(direct).setStatistics(
                 statistics);
         final ColumnFamilyOptions cfOptions = new ColumnFamilyOptions();
         final RocksDB db = openDb(options, path, cfOptions, handles);
         final ColumnFamilyHandle handle = handles.get(0);
         final FlushOptions flush = new FlushOptions().setWaitForFlush(true);
         final ReadOptions reads = new ReadOptions().setAsyncIo(true).setFillCache(false)) {
      final List<byte[]> keys = Arrays.asList(new byte[] {1}, new byte[] {2});
      final List<byte[]> values = Arrays.asList(new byte[8192], new byte[8192]);
      final List<ByteBuffer> keyBuffers = new ArrayList<>();
      final List<ByteBuffer> valueBuffers = new ArrayList<>();
      for (int index = 0; index < keys.size(); ++index) {
        Arrays.fill(values.get(index), keys.get(index)[0]);
        db.put(handle, keys.get(index), values.get(index));
        final ByteBuffer key = ByteBuffer.allocateDirect(1);
        key.put(keys.get(index)).flip();
        keyBuffers.add(key);
        valueBuffers.add(ByteBuffer.allocateDirect(values.get(index).length));
      }
      db.flush(flush, handle);
      final List<byte[]> results = db.multiGetAsList(reads, keys);
      final List<ByteBufferGetStatus> statuses =
          db.multiGetByteBuffers(reads, keyBuffers, valueBuffers);
      assertThat(results).hasSize(keys.size());
      assertThat(statuses).hasSize(keys.size());
      final long before = statistics.getHistogramData(HistogramType.ASYNC_READ_BYTES).getCount();
      try (final RocksIterator iterator = db.newIterator(reads)) {
        iterator.seek(keys.get(0));
        for (int index = 0; index < keys.size(); ++index) {
          assertThat(results.get(index)).isEqualTo(values.get(index));
          assertThat(statuses.get(index).status.getCode()).isEqualTo(Status.Code.Ok);
          assertThat(statuses.get(index).value).isEqualTo(ByteBuffer.wrap(values.get(index)));
          assertThat(iterator.isValid()).isTrue();
          assertThat(iterator.key()).isEqualTo(keys.get(index));
          assertThat(iterator.value()).isEqualTo(values.get(index));
          iterator.next();
        }
        assertThat(iterator.isValid()).isFalse();
        iterator.status();
      }
      final long asyncReads =
          statistics.getHistogramData(HistogramType.ASYNC_READ_BYTES).getCount() - before;
      if (enabled) {
        assertThat(asyncReads).isPositive();
      } else {
        assertThat(asyncReads).isZero();
      }
    }
  }
}
