// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

package io.github.fluss_contrib.rocksdb;

import java.util.Objects;

/**
 * Ribbon filter policy with optional Bloom filters for upper levels.
 * Close the policy after closing all databases that use it.
 */
public class RibbonFilterPolicy extends Filter {
  private static final int DEFAULT_BLOOM_BEFORE_LEVEL = 0;

  private final double bloomEquivalentBitsPerKey;
  private final int bloomBeforeLevel;

  /**
   * Creates a Ribbon policy that uses Bloom filters only for flushes under
   * leveled and universal compaction.
   *
   * @param bloomEquivalentBitsPerKey Bloom bits per key for the target false positive rate
   */
  public RibbonFilterPolicy(final double bloomEquivalentBitsPerKey) {
    this(bloomEquivalentBitsPerKey, DEFAULT_BLOOM_BEFORE_LEVEL);
  }

  /**
   * Creates a Ribbon policy that uses Bloom filters before the specified level.
   *
   * @param bloomEquivalentBitsPerKey Bloom bits per key for the target false positive rate
   * @param bloomBeforeLevel first Ribbon level for leveled and universal compaction;
   *     use -1 to include flushes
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
