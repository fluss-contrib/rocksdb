//  Copyright (c) Meta Platforms, Inc. and affiliates.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

import java.util.Objects;

/**
 * Ribbon filter policy with optional Bloom filters for upper levels.
 * The {@code bloomBeforeLevel} setting selects the policy when building filters.
 * Ribbon construction may fall back to Bloom for very small filters or when
 * cache reservation limits are reached.
 *
 * <p>Do not use this policy with a comparator that considers different byte
 * sequences equal, such as one that ignores trailing spaces.
 *
 * <p>Close this policy after closing all databases and options instances that
 * use it. Do not reuse it after closing.
 */
public class RibbonFilterPolicy extends Filter {
  private static final int DEFAULT_BLOOM_BEFORE_LEVEL = 0;

  private final double bloomEquivalentBitsPerKey;
  private final int bloomBeforeLevel;

  /**
   * Creates a policy with {@code bloomBeforeLevel} set to {@code 0}.
   *
   * @param bloomEquivalentBitsPerKey Bloom bits per key for the target false positive rate,
   *     as in {@link #RibbonFilterPolicy(double, int)}
   */
  public RibbonFilterPolicy(final double bloomEquivalentBitsPerKey) {
    this(bloomEquivalentBitsPerKey, DEFAULT_BLOOM_BEFORE_LEVEL);
  }

  /**
   * Creates a policy that selects Bloom before the first Ribbon level.
   *
   * @param bloomEquivalentBitsPerKey Bloom bits per key for the target false positive rate.
   *     Values below {@code 0.5} disable filter generation. Values in {@code [0.5, 1.0)}
   *     round up to {@code 1.0}. Values at least {@code 100.0} and {@code NaN} clamp to
   *     {@code 100.0}.
   * @param bloomBeforeLevel first Ribbon level under leveled and universal compaction.
   *     {@code -1} includes flushes. {@code 0} selects Bloom for flushes and Ribbon for
   *     non-negative levels. {@link Integer#MAX_VALUE} always selects Bloom.
   */
  public RibbonFilterPolicy(final double bloomEquivalentBitsPerKey, final int bloomBeforeLevel) {
    super(createNewRibbonFilter(bloomEquivalentBitsPerKey, bloomBeforeLevel));
    this.bloomEquivalentBitsPerKey = bloomEquivalentBitsPerKey;
    this.bloomBeforeLevel = bloomBeforeLevel;
  }

  @Override
  public boolean equals(final Object obj) {
    if (this == obj) {
      return true;
    }
    if (obj == null || getClass() != obj.getClass()) {
      return false;
    }
    final RibbonFilterPolicy other = (RibbonFilterPolicy) obj;
    return Double.compare(bloomEquivalentBitsPerKey, other.bloomEquivalentBitsPerKey) == 0
        && bloomBeforeLevel == other.bloomBeforeLevel;
  }

  @Override
  public int hashCode() {
    return Objects.hash(bloomEquivalentBitsPerKey, bloomBeforeLevel);
  }

  private static native long createNewRibbonFilter(
      final double bloomEquivalentBitsPerKey, final int bloomBeforeLevel);
}
