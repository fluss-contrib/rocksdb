/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.github.fluss_contrib.rocksdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.fluss_contrib.rocksdb.FlussTtlCompactionFilter.StateType;
import io.github.fluss_contrib.rocksdb.FlussTtlCompactionFilter.TimeProvider;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.stream.Collectors;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FlussTtlCompactionFilterTest {
  private static final int LONG_LENGTH = 8;
  private static final int INT_LENGTH = 4;
  private static final String MERGE_OPERATOR_NAME = "stringappendtest";
  private static final byte DELIMITER = ',';
  private static final long TTL = 100;
  private static final long QUERY_TIME_AFTER_NUM_ENTRIES = 100;
  private static final int TEST_TIMESTAMP_OFFSET = 2;
  private static final Random rnd = new Random();

  private TestTimeProvider timeProvider;
  private List<StateContext> stateContexts;
  private List<ColumnFamilyDescriptor> cfDescs;
  private List<ColumnFamilyHandle> cfHandles;

  @Rule public TemporaryFolder dbFolder = new TemporaryFolder();

  @Before
  public void init() {
    timeProvider = new TestTimeProvider();
    timeProvider.time = rnd.nextLong();
    stateContexts =
        Arrays.asList(new StateContext(StateType.Value, timeProvider, TEST_TIMESTAMP_OFFSET),
            new FixedElementListStateContext(timeProvider),
            new NonFixedElementListStateContext(timeProvider));
    cfDescs = new ArrayList<>();
    cfHandles = new ArrayList<>();
    cfDescs.add(new ColumnFamilyDescriptor(RocksDB.DEFAULT_COLUMN_FAMILY));
    for (StateContext stateContext : stateContexts) {
      cfDescs.add(stateContext.getCfDesc());
    }
  }

  @After
  public void cleanup() {
    for (StateContext stateContext : stateContexts) {
      stateContext.cfDesc.getOptions().close();
      stateContext.filterFactory.close();
    }
  }

  @Test
  public void checkStateTypeEnumOrder() {
    // if the order changes it also needs to be adjusted
    // in utilities/fluss/fluss_ttl_compaction_filter.h
    // and in utilities/fluss/fluss_ttl_compaction_filter_test.cc
    assertThat(StateType.Disabled.ordinal()).isEqualTo(0);
    assertThat(StateType.Value.ordinal()).isEqualTo(1);
    assertThat(StateType.List.ordinal()).isEqualTo(2);
  }

  @Test
  public void testCompactionFilter() throws RocksDBException {
    try (DBOptions options = createDbOptions(); RocksDB rocksDb = setupDb(options)) {
      try {
        for (StateContext stateContext : stateContexts) {
          stateContext.updateValueWithTimestamp(rocksDb);
          stateContext.checkUnexpired(rocksDb);
          rocksDb.compactRange(stateContext.columnFamilyHandle);
          stateContext.checkUnexpired(rocksDb);
        }

        timeProvider.time += TTL + TTL / 2; // expire state

        for (StateContext stateContext : stateContexts) {
          stateContext.checkUnexpired(rocksDb);
          rocksDb.compactRange(stateContext.columnFamilyHandle);
          stateContext.checkExpired(rocksDb);
          rocksDb.compactRange(stateContext.columnFamilyHandle);
        }
      } finally {
        for (ColumnFamilyHandle cfHandle : cfHandles) {
          cfHandle.close();
        }
      }
    }
  }

  @Test
  public void repeatedConfigurationIsRejected() {
    try (FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory filterFactory =
             new FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory(() -> 0)) {
      filterFactory.configure(FlussTtlCompactionFilter.Config.createForValue(TTL, 1));
      assertThatThrownBy(
          () -> filterFactory.configure(FlussTtlCompactionFilter.Config.createForValue(TTL, 1)))
          .isInstanceOf(IllegalStateException.class);
    }
  }

  @Test
  public void timeProviderFailureKeepsValue() throws Exception {
    TimeProvider failingTimeProvider = () -> {
      throw new IllegalStateException("time unavailable");
    };
    assertFailureKeepsValue(failingTimeProvider,
        FlussTtlCompactionFilter.Config.createForValue(TTL, 0), timestampedValue(0));
  }

  @Test
  public void listCallbackFailureKeepsValue() throws Exception {
    TimeProvider timeProvider = () -> 1000;
    FlussTtlCompactionFilter.ListElementFilterFactory failingFilterFactory =
        () -> (list, ttl, currentTimestamp) -> {
      throw new IllegalStateException("list unavailable");
    };
    assertFailureKeepsValue(timeProvider,
        FlussTtlCompactionFilter.Config.createForList(TTL, 0, failingFilterFactory),
        timestampedValue(0));
  }

  @Test
  public void invalidListCallbackOffsetsKeepValue() throws Exception {
    TimeProvider timeProvider = () -> 1000;
    final byte[] value = timestampedValue(0);
    for (int invalidOffset : new int[] {-1, 0, value.length + 1}) {
      assertFailureKeepsValue(timeProvider,
          FlussTtlCompactionFilter.Config.createForList(
              TTL, 0, () -> (list, ttl, currentTimestamp) -> invalidOffset),
          value);
    }
  }

  @Test
  public void tombstoneConfigurationRejectsInvalidDurations() {
    assertThatThrownBy(() -> FlussTtlCompactionFilter.Config.createForValueWithTombstone(
        0, 1, 0, Long.MAX_VALUE / 2)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> FlussTtlCompactionFilter.Config.createForValueWithTombstone(
        1, 0, 0, Long.MAX_VALUE / 2)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> FlussTtlCompactionFilter.Config.createForValueWithTombstone(
        1, 1, -1, Long.MAX_VALUE / 2)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void tombstoneSelectiveCompactionKeepsDeeperVersionHidden() throws Exception {
    timeProvider.time = 0;
    try (FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory factory =
             new FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory(timeProvider);
         DBOptions dbOptions = new DBOptions().setCreateIfMissing(true);
         ColumnFamilyOptions cfOptions = new ColumnFamilyOptions().setNumLevels(4)
             .setLevelCompactionDynamicLevelBytes(false).setDisableAutoCompactions(true)
             .setCompactionStyle(CompactionStyle.LEVEL).setCompactionFilterFactory(factory);
         Options options = new Options(dbOptions, cfOptions);
         FlushOptions flush = new FlushOptions().setWaitForFlush(true)) {
      factory.configure(FlussTtlCompactionFilter.Config.createForValueWithTombstone(
          100, 100, 0, Long.MAX_VALUE / 2));
      try (RocksDB db = RocksDB.open(options, dbFolder.newFolder().getAbsolutePath())) {
        byte[] key = getASCII("key");
        byte[] direct = getASCII("direct");
        byte[] old = taggedValue(Long.MAX_VALUE / 2, "old");
        db.put(key, old);
        db.put(direct, old);
        db.flush(flush);
        compactLevel(db, 0, 3, null);
        String oldFile = filesAt(db, 3).get(0);
        assertThat(db.get(key)).isEqualTo(old);
        byte[] fresh = taggedValue(0, "new");
        db.put(key, fresh);
        db.put(direct, taggedValue(-100, "direct-expired"));
        db.flush(flush);
        assertThat(db.get(key)).isEqualTo(fresh);
        timeProvider.time = 100;
        assertThat(db.get(key)).isEqualTo(fresh);
        compactLevel(db, 0, 1, oldFile);
        assertThat(filesAt(db, 3)).containsExactly(oldFile);
        assertThat(db.get(key)).isEqualTo(timestampedValue(100));
        assertThat(db.get(direct)).isNull();
        timeProvider.time = 199;
        compactLevel(db, 1, 1, oldFile);
        assertThat(db.get(key)).isEqualTo(timestampedValue(100));
        timeProvider.time = 50;
        compactLevel(db, 1, 1, oldFile);
        assertThat(db.get(key)).isEqualTo(timestampedValue(100));
        timeProvider.time = 200;
        compactLevel(db, 1, 2, oldFile);
        assertThat(filesAt(db, 3)).containsExactly(oldFile);
        assertThat(db.get(key)).isNull();
        assertThat(db.getLiveFilesMetaData().stream().filter(f -> f.level() == 2)
                       .mapToLong(LiveFileMetaData::numDeletions).sum()).isEqualTo(2);
        compactLevel(db, 2, 3, null);
        assertThat(filesAt(db, 3)).doesNotContain(oldFile);
        assertThat(db.get(key)).isNull();
        assertThat(db.get(direct)).isNull();
      }
    }
  }

  @Test
  public void tombstoneCompactionPreservesNewerPutAndDelete() throws Exception {
    timeProvider.time = 100;
    try (FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory factory =
             new FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory(timeProvider);
         DBOptions dbOptions = new DBOptions().setCreateIfMissing(true);
         ColumnFamilyOptions cfOptions = new ColumnFamilyOptions().setDisableAutoCompactions(true)
             .setCompactionFilterFactory(factory);
         Options options = new Options(dbOptions, cfOptions);
         FlushOptions flush = new FlushOptions().setWaitForFlush(true)) {
      factory.configure(FlussTtlCompactionFilter.Config.createForValueWithTombstone(
          100, 100, 0, Long.MAX_VALUE / 2));
      try (RocksDB db = RocksDB.open(options, dbFolder.newFolder().getAbsolutePath())) {
        byte[] key = getASCII("sequence");
        db.put(key, taggedValue(0, "expired"));
        db.flush(flush);
        byte[] newer = taggedValue(50, "newer");
        db.put(key, newer);
        compactLevel(db, 0, 1, null);
        assertThat(db.get(key)).isEqualTo(newer);
        db.flush(flush);
        db.delete(key);
        compactLevel(db, 0, 1, null);
        assertThat(db.get(key)).isNull();
        byte[] reinsert = taggedValue(-10, "later-sequence-earlier-event");
        db.put(key, reinsert);
        assertThat(db.get(key)).isEqualTo(reinsert);
        db.flush(flush);
        compactLevel(db, 0, 1, null);
        assertThat(db.get(key)).isEqualTo(timestampedValue(90));
        db.delete(key);
        assertThat(db.get(key)).isNull();
        db.put(key, newer);
        assertThat(db.get(key)).isEqualTo(newer);
      }
    }
  }

  private static byte[] taggedValue(long timestamp, String payload) {
    byte[] bytes = getASCII(payload);
    return ByteBuffer.allocate(10 + bytes.length).putLong(timestamp).put((byte) 1).put((byte) 0)
        .put(bytes).array();
  }

  private static List<String> filesAt(RocksDB db, int level) {
    return db.getLiveFilesMetaData().stream().filter(f -> f.level() == level)
        .map(f -> new File(f.fileName()).getName()).collect(Collectors.toList());
  }

  private static void compactLevel(RocksDB db, int inputLevel, int outputLevel,
      String excludedFile) throws Exception {
    List<String> selected = filesAt(db, inputLevel);
    assertThat(selected).isNotEmpty();
    try (CompactionOptions options = new CompactionOptions();
         CompactionJobInfo job = new CompactionJobInfo()) {
      db.compactFiles(options, null, selected, outputLevel, -1, job);
      List<String> actual = job.inputFiles().stream().map(f -> new File(f).getName())
          .collect(Collectors.toList());
      assertThat(actual).containsAll(selected);
      if (excludedFile != null) {
        assertThat(actual).doesNotContain(excludedFile);
      }
      System.out.println("FIP70 SST L" + inputLevel + "->L" + outputLevel
          + " selected=" + selected + " actual=" + actual + " output=" + job.outputFiles()
          + " excluded=" + excludedFile);
      for (String output : job.outputFiles()) {
        assertThat(filesAt(db, outputLevel)).contains(new File(output).getName());
      }
    }
  }

  private void assertFailureKeepsValue(TimeProvider timeProvider,
      FlussTtlCompactionFilter.Config config, byte[] value) throws Exception {
    try (FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory filterFactory =
             new FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory(timeProvider);
         ColumnFamilyOptions columnFamilyOptions =
             new ColumnFamilyOptions().setCompactionFilterFactory(filterFactory);
         DBOptions options = createDbOptions()) {
      filterFactory.configure(config);
      List<ColumnFamilyDescriptor> descriptors =
          Arrays.asList(new ColumnFamilyDescriptor(RocksDB.DEFAULT_COLUMN_FAMILY),
              new ColumnFamilyDescriptor(getASCII("failure-safety"), columnFamilyOptions));
      List<ColumnFamilyHandle> handles = new ArrayList<>();
      try (RocksDB db = RocksDB.open(
               options, dbFolder.newFolder().getAbsolutePath(), descriptors, handles)) {
        try {
          byte[] key = getASCII("key");
          db.put(handles.get(1), key, value);
          db.compactRange(handles.get(1));
          assertThat(db.get(handles.get(1), key)).isEqualTo(value);
        } finally {
          for (ColumnFamilyHandle handle : handles) {
            handle.close();
          }
        }
      }
    }
  }

  private static byte[] timestampedValue(long timestamp) {
    return ByteBuffer.allocate(LONG_LENGTH).putLong(timestamp).array();
  }

  private static DBOptions createDbOptions() {
    return new DBOptions().setCreateIfMissing(true).setCreateMissingColumnFamilies(true);
  }

  private RocksDB setupDb(DBOptions options) throws RocksDBException {
    RocksDB db = RocksDB.open(options, dbFolder.getRoot().getAbsolutePath(), cfDescs, cfHandles);
    for (int i = 0; i < stateContexts.size(); i++) {
      stateContexts.get(i).columnFamilyHandle = cfHandles.get(i + 1);
    }
    return db;
  }

  private static class StateContext {
    private final String cf;
    final String key;
    final ColumnFamilyDescriptor cfDesc;
    final String userValue;
    final long currentTime;
    final FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory filterFactory;

    ColumnFamilyHandle columnFamilyHandle;

    private StateContext(StateType type, TimeProvider timeProvider, int timestampOffset) {
      this.currentTime = timeProvider.currentTimestamp();
      userValue = type.name() + "StateValue";
      cf = getClass().getSimpleName() + "StateCf";
      key = type.name() + "StateKey";
      filterFactory = new FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory(
          timeProvider, createLogger());
      filterFactory.configure(createConfig(type, timestampOffset));
      cfDesc = new ColumnFamilyDescriptor(getASCII(cf), getOptionsWithFilter(filterFactory));
    }

    private Logger createLogger() {
      try (DBOptions opts = new DBOptions().setInfoLogLevel(InfoLogLevel.DEBUG_LEVEL)) {
        return new Logger(opts) {
          @Override
          protected void log(InfoLogLevel infoLogLevel, String logMsg) {
            System.out.println(infoLogLevel + ": " + logMsg);
          }
        };
      }
    }

    FlussTtlCompactionFilter.Config createConfig(StateType type, int timestampOffset) {
      return FlussTtlCompactionFilter.Config.createNotList(
          type, timestampOffset, TTL, QUERY_TIME_AFTER_NUM_ENTRIES);
    }

    private static ColumnFamilyOptions getOptionsWithFilter(
        FlussTtlCompactionFilter.FlussTtlCompactionFilterFactory filterFactory) {
      return new ColumnFamilyOptions()
          .setCompactionFilterFactory(filterFactory)
          .setMergeOperatorName(MERGE_OPERATOR_NAME);
    }

    public String getKey() {
      return key;
    }

    ColumnFamilyDescriptor getCfDesc() {
      return cfDesc;
    }

    byte[] getValueWithTimestamp(RocksDB db) throws RocksDBException {
      return db.get(columnFamilyHandle, getASCII(key));
    }

    void updateValueWithTimestamp(RocksDB db) throws RocksDBException {
      db.put(columnFamilyHandle, getASCII(key), valueWithTimestamp());
    }

    byte[] valueWithTimestamp() {
      return valueWithTimestamp(TEST_TIMESTAMP_OFFSET);
    }

    byte[] valueWithTimestamp(@SuppressWarnings("SameParameterValue") int offset) {
      return valueWithTimestamp(offset, currentTime);
    }

    byte[] valueWithTimestamp(int offset, long timestamp) {
      ByteBuffer buffer = getByteBuffer(offset);
      buffer.put(new byte[offset]);
      appendValueWithTimestamp(buffer, userValue, timestamp);
      return buffer.array();
    }

    void appendValueWithTimestamp(ByteBuffer buffer, String value, long timestamp) {
      buffer.putLong(timestamp);
      buffer.putInt(value.length());
      buffer.put(getASCII(value));
    }

    ByteBuffer getByteBuffer(int offset) {
      int length = offset + LONG_LENGTH + INT_LENGTH + userValue.length();
      return ByteBuffer.allocate(length);
    }

    byte[] unexpiredValue() {
      return valueWithTimestamp();
    }

    byte[] expiredValue() {
      return null;
    }

    void checkUnexpired(RocksDB db) throws RocksDBException {
      assertThat(getValueWithTimestamp(db)).isEqualTo(unexpiredValue());
    }

    void checkExpired(RocksDB db) throws RocksDBException {
      assertThat(getValueWithTimestamp(db)).isEqualTo(expiredValue());
    }
  }

  private static class FixedElementListStateContext extends StateContext {
    private FixedElementListStateContext(TimeProvider timeProvider) {
      super(StateType.List, timeProvider, 0);
    }

    @Override
    FlussTtlCompactionFilter.Config createConfig(StateType type, int timestampOffset) {
      // return FlussTtlCompactionFilter.Config.createForList(TTL, QUERY_TIME_AFTER_NUM_ENTRIES,
      // ELEM_FILTER_FACTORY);
      return FlussTtlCompactionFilter.Config.createForFixedElementList(
          TTL, QUERY_TIME_AFTER_NUM_ENTRIES, 13 + userValue.getBytes().length);
    }

    @Override
    void updateValueWithTimestamp(RocksDB db) throws RocksDBException {
      db.merge(columnFamilyHandle, getASCII(key), listExpired(3));
      db.merge(columnFamilyHandle, getASCII(key), mixedList(2, 3));
      db.merge(columnFamilyHandle, getASCII(key), listUnexpired(4));
    }

    @Override
    byte[] unexpiredValue() {
      return mixedList(5, 7);
    }

    byte[] mergeBytes(byte[]... bytes) {
      int length = 0;
      for (byte[] a : bytes) {
        length += a.length;
      }
      ByteBuffer buffer = ByteBuffer.allocate(length);
      for (byte[] a : bytes) {
        buffer.put(a);
      }
      return buffer.array();
    }

    @Override
    byte[] expiredValue() {
      return listUnexpired(7);
    }

    private byte[] mixedList(int numberOfExpiredElements, int numberOfUnexpiredElements) {
      assert numberOfExpiredElements > 0;
      assert numberOfUnexpiredElements > 0;
      return mergeBytes(listExpired(numberOfExpiredElements), new byte[] {DELIMITER},
          listUnexpired(numberOfUnexpiredElements));
    }

    private byte[] listExpired(int numberOfElements) {
      return list(numberOfElements, currentTime);
    }

    private byte[] listUnexpired(int numberOfElements) {
      return list(numberOfElements, currentTime + TTL);
    }

    private byte[] list(int numberOfElements, long timestamp) {
      ByteBuffer buffer = getByteBufferForList(numberOfElements);
      for (int i = 0; i < numberOfElements; i++) {
        appendValueWithTimestamp(buffer, userValue, timestamp);
        if (i < numberOfElements - 1) {
          buffer.put(DELIMITER);
        }
      }
      return buffer.array();
    }

    private ByteBuffer getByteBufferForList(int numberOfElements) {
      int length = ((LONG_LENGTH + INT_LENGTH + userValue.length() + 1) * numberOfElements) - 1;
      return ByteBuffer.allocate(length);
    }
  }

  private static class NonFixedElementListStateContext extends FixedElementListStateContext {
    private static FlussTtlCompactionFilter.ListElementFilterFactory ELEM_FILTER_FACTORY =
        new ListElementFilterFactory();

    private NonFixedElementListStateContext(TimeProvider timeProvider) {
      super(timeProvider);
    }

    @Override
    FlussTtlCompactionFilter.Config createConfig(StateType type, int timestampOffset) {
      // return FlussTtlCompactionFilter.Config.createForList(TTL, QUERY_TIME_AFTER_NUM_ENTRIES,
      // ELEM_FILTER_FACTORY);
      return FlussTtlCompactionFilter.Config.createForList(
          TTL, QUERY_TIME_AFTER_NUM_ENTRIES, ELEM_FILTER_FACTORY);
    }

    private static class ListElementFilterFactory
        implements FlussTtlCompactionFilter.ListElementFilterFactory {
      @Override
      public FlussTtlCompactionFilter.ListElementFilter createListElementFilter() {
        return new FlussTtlCompactionFilter.ListElementFilter() {
          @Override
          public int nextUnexpiredOffset(byte[] list, long ttl, long currentTimestamp) {
            int currentOffset = 0;
            while (currentOffset < list.length) {
              ByteBuffer bf = ByteBuffer.wrap(list, currentOffset, list.length - currentOffset);
              long timestamp = bf.getLong();
              if (timestamp + ttl > currentTimestamp) {
                break;
              }
              int elemLen = bf.getInt(8);
              currentOffset += 13 + elemLen;
            }
            return currentOffset;
          }
        };
      }
    }
  }

  private static byte[] getASCII(String str) {
    return str.getBytes(StandardCharsets.US_ASCII);
  }

  private static class TestTimeProvider implements TimeProvider {
    private volatile long time;

    @Override
    public long currentTimestamp() {
      return time;
    }
  }
}
