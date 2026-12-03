// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).
//
// This file implements the "bridge" between Java and C++ for
// ROCKSDB_NAMESPACE::Cache.

#include <jni.h>

#include "include/io_github_fluss_contrib_rocksdb_Cache.h"
#include "rocksdb/advanced_cache.h"
#include "rocksjni/portal.h"

/*
 * Class:     io_github_fluss_contrib_rocksdb_Cache
 * Method:    setCapacity
 * Signature: (JJ)V
 */
void Java_io_github_fluss_1contrib_rocksdb_Cache_setCapacity(JNIEnv* env,
                                                             jclass,
                                                             jlong jhandle,
                                                             jlong jcapacity) {
  auto s = ROCKSDB_NAMESPACE::JniUtil::check_if_jlong_fits_size_t(jcapacity);
  if (!s.ok()) {
    ROCKSDB_NAMESPACE::IllegalArgumentExceptionJni::ThrowNew(env, s);
    return;
  }
  auto* sptr_cache =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::Cache>*>(jhandle);
  sptr_cache->get()->SetCapacity(static_cast<size_t>(jcapacity));
}

/*
 * Class:     io_github_fluss_contrib_rocksdb_Cache
 * Method:    getUsage
 * Signature: (J)J
 */
jlong Java_io_github_fluss_1contrib_rocksdb_Cache_getUsage(JNIEnv*, jclass,
                                                           jlong jhandle) {
  auto* sptr_cache =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::Cache>*>(jhandle);
  return static_cast<jlong>(sptr_cache->get()->GetUsage());
}

/*
 * Class:     io_github_fluss_contrib_rocksdb_Cache
 * Method:    getPinnedUsage
 * Signature: (J)J
 */
jlong Java_io_github_fluss_1contrib_rocksdb_Cache_getPinnedUsage(
    JNIEnv*, jclass, jlong jhandle) {
  auto* sptr_cache =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::Cache>*>(jhandle);
  return static_cast<jlong>(sptr_cache->get()->GetPinnedUsage());
}
