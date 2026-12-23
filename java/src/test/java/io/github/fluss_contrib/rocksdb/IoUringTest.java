package io.github.fluss_contrib.rocksdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assume.assumeTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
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

  @BeforeClass
  public static void initialSetting() {
    assertThat(RocksDB.isIoUringEnabled())
        .isEqualTo(Boolean.parseBoolean(System.getenv("ROCKSDB_IO_URING_ENABLED")));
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
    checkReads(false);
  }

  @Test
  public void directReads() throws RocksDBException {
    checkReads(true);
  }

  private void checkReads(final boolean direct) throws RocksDBException {
    assumeTrue(RocksDB.isIoUringSupported());
    RocksDB.setIoUringEnabled(true);
    final List<ColumnFamilyHandle> handles = new ArrayList<>();
    try (final DBOptions options =
             new DBOptions().setCreateIfMissing(true).setUseDirectReads(direct);
         final ColumnFamilyOptions cfOptions = new ColumnFamilyOptions();
         final RocksDB db = RocksDB.open(options, dbFolder.getRoot().getAbsolutePath(),
             Collections.singletonList(
                 new ColumnFamilyDescriptor(RocksDB.DEFAULT_COLUMN_FAMILY, cfOptions)),
             handles);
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
    }
  }
}
