//  Copyright (c) Meta Platforms, Inc. and affiliates.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).
//
//  Copyright (c) 2017-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

/**
 * Just a Java wrapper around FlussTtlCompactionFilter implemented in C++.
 *
 * Note: this compaction filter is a special implementation designed for use only by Fluss.
 */
public class FlussTtlCompactionFilter extends AbstractCompactionFilter<Slice> {
  public enum StateType {
    // WARNING!!! Do not change the order of enum entries as it is important for jni translation
    Disabled,
    Value,
    List
  }

  public FlussTtlCompactionFilter(ConfigHolder configHolder, TimeProvider timeProvider) {
    this(configHolder, timeProvider, null);
  }

  public FlussTtlCompactionFilter(
      ConfigHolder configHolder, TimeProvider timeProvider, Logger logger) {
    super(createNewFlussTtlCompactionFilter0(
        configHolder.nativeHandle_, timeProvider, logger == null ? 0 : logger.nativeHandle_));
  }

  private native static long createNewFlussTtlCompactionFilter0(
      long configHolderHandle, TimeProvider timeProvider, long loggerHandle);
  private native static long createNewFlussTtlCompactionFilterConfigHolder();
  private native static void disposeFlussTtlCompactionFilterConfigHolder(long configHolderHandle);
  private native static boolean configureFlussTtlCompactionFilter(long configHolderHandle,
      int stateType, int timestampOffset, long ttl, long queryTimeAfterNumEntries,
      int fixedElementLength, ListElementFilterFactory listElementFilterFactory);

  private native static boolean configureFlussTtlCompactionFilterWithTombstone(
      long configHolderHandle, long ttl, long retention, long queryTimeAfterNumEntries,
      long neverExpireTimestamp);

  public interface ListElementFilter {
    /**
     * Gets offset of the first unexpired element in the list.
     *
     * <p>Native code wraps this java object and calls it for list state
     * for which element byte length is unknown and a custom type serializer has to be used
     * to compute offset of the next element in serialized form.
     *
     * @param list serialised list of elements with timestamp
     * @param ttl time-to-live of the list elements
     * @param currentTimestamp current timestamp to check expiration against
     * @return offset of the first unexpired element in the list
     */
    @SuppressWarnings("unused")
    int nextUnexpiredOffset(byte[] list, long ttl, long currentTimestamp);
  }

  public interface ListElementFilterFactory {
    @SuppressWarnings("unused") ListElementFilter createListElementFilter();
  }

  public static class Config {
    private final long tombstoneRetention;
    private final long neverExpireTimestamp;
    final StateType stateType;
    final int timestampOffset;
    final long ttl;
    /**
     * Number of state entries to process by compaction filter before updating current timestamp.
     */
    final long queryTimeAfterNumEntries;
    final int fixedElementLength;
    final ListElementFilterFactory listElementFilterFactory;

    private Config(StateType stateType, int timestampOffset, long ttl,
        long queryTimeAfterNumEntries, int fixedElementLength,
        ListElementFilterFactory listElementFilterFactory) {
      this(stateType, timestampOffset, ttl, queryTimeAfterNumEntries, fixedElementLength,
          listElementFilterFactory, 0, 0);
    }

    private Config(StateType stateType, int timestampOffset, long ttl,
        long queryTimeAfterNumEntries, int fixedElementLength,
        ListElementFilterFactory listElementFilterFactory, long tombstoneRetention,
        long neverExpireTimestamp) {
      this.tombstoneRetention = tombstoneRetention;
      this.neverExpireTimestamp = neverExpireTimestamp;
      this.stateType = stateType;
      this.timestampOffset = timestampOffset;
      this.ttl = ttl;
      this.queryTimeAfterNumEntries = queryTimeAfterNumEntries;
      this.fixedElementLength = fixedElementLength;
      this.listElementFilterFactory = listElementFilterFactory;
    }

    @SuppressWarnings("WeakerAccess")
    public static Config createNotList(
        StateType stateType, int timestampOffset, long ttl, long queryTimeAfterNumEntries) {
      return new Config(stateType, timestampOffset, ttl, queryTimeAfterNumEntries, -1, null);
    }

    @SuppressWarnings("unused")
    public static Config createForValue(long ttl, long queryTimeAfterNumEntries) {
      return createNotList(StateType.Value, 0, ttl, queryTimeAfterNumEntries);
    }

    /**
     * Configures Fluss tagged rows: BE64 base timestamp, LE16 schema ID, row bytes.
     * Expired rows become an eight-byte BE64 expiration marker until retention ends.
     * This mode uses timestamp offset zero and only filters ordinary values.
     *
     * @param ttl positive row lifetime in milliseconds
     * @param retention positive marker lifetime after expiration in milliseconds
     * @param queryTimeAfterNumEntries nonnegative time refresh interval
     * @param neverExpireTimestamp base timestamp denoting a row that never expires
     * @return the dedicated tagged-row configuration
     */
    public static Config createForValueWithTombstone(long ttl, long retention,
        long queryTimeAfterNumEntries, long neverExpireTimestamp) {
      if (ttl <= 0 || retention <= 0 || queryTimeAfterNumEntries < 0) {
        throw new IllegalArgumentException("TTL and retention must be positive; refresh interval must be nonnegative");
      }
      return new Config(StateType.Value, 0, ttl, queryTimeAfterNumEntries, -1, null,
          retention, neverExpireTimestamp);
    }

    @SuppressWarnings("unused")
    public static Config createForMap(long ttl, long queryTimeAfterNumEntries) {
      return createNotList(StateType.Value, 1, ttl, queryTimeAfterNumEntries);
    }

    @SuppressWarnings("WeakerAccess")
    public static Config createForFixedElementList(
        long ttl, long queryTimeAfterNumEntries, int fixedElementLength) {
      return new Config(StateType.List, 0, ttl, queryTimeAfterNumEntries, fixedElementLength, null);
    }

    @SuppressWarnings("WeakerAccess")
    public static Config createForList(long ttl, long queryTimeAfterNumEntries,
        ListElementFilterFactory listElementFilterFactory) {
      return new Config(
          StateType.List, 0, ttl, queryTimeAfterNumEntries, -1, listElementFilterFactory);
    }
  }

  private static class ConfigHolder extends RocksObject {
    ConfigHolder() {
      super(createNewFlussTtlCompactionFilterConfigHolder());
    }

    @Override
    protected void disposeInternal(long handle) {
      disposeFlussTtlCompactionFilterConfigHolder(handle);
    }
  }

  /** Provides current timestamp to check expiration, it must be thread safe. */
  public interface TimeProvider {
    long currentTimestamp();
  }

  public static class FlussTtlCompactionFilterFactory
      extends AbstractCompactionFilterFactory<FlussTtlCompactionFilter> {
    private final ConfigHolder configHolder;
    private final TimeProvider timeProvider;
    private final Logger logger;

    @SuppressWarnings("unused")
    public FlussTtlCompactionFilterFactory(TimeProvider timeProvider) {
      this(timeProvider, null);
    }

    @SuppressWarnings("WeakerAccess")
    public FlussTtlCompactionFilterFactory(TimeProvider timeProvider, Logger logger) {
      this.configHolder = new ConfigHolder();
      this.timeProvider = timeProvider;
      this.logger = logger;
    }

    @Override
    public void close() {
      super.close();
      configHolder.close();
      if (logger != null) {
        logger.close();
      }
    }

    @Override
    public FlussTtlCompactionFilter createCompactionFilter(Context context) {
      return new FlussTtlCompactionFilter(configHolder, timeProvider, logger);
    }

    @Override
    public String name() {
      return "FlussTtlCompactionFilterFactory";
    }

    @SuppressWarnings("WeakerAccess")
    public void configure(Config config) {
      boolean already_configured =
          !(config.tombstoneRetention > 0
              ? configureFlussTtlCompactionFilterWithTombstone(configHolder.nativeHandle_, config.ttl,
                  config.tombstoneRetention, config.queryTimeAfterNumEntries, config.neverExpireTimestamp)
              : configureFlussTtlCompactionFilter(configHolder.nativeHandle_, config.stateType.ordinal(),
              config.timestampOffset, config.ttl, config.queryTimeAfterNumEntries,
              config.fixedElementLength, config.listElementFilterFactory));
      if (already_configured) {
        throw new IllegalStateException("Compaction filter is already configured");
      }
    }
  }
}
