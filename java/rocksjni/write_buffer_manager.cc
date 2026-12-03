// Copyright (c) 2011-present, Facebook, Inc.  All rights reserved.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

#include "rocksdb/write_buffer_manager.h"

#include <jni.h>

#include <cassert>
#include <limits>

#include "include/io_github_fluss_contrib_rocksdb_WriteBufferManager.h"
#include "rocksdb/cache.h"
#include "rocksjni/cplusplus_to_java_convert.h"
#include "rocksjni/portal.h"

/*
 * Class:     io_github_fluss_contrib_rocksdb_WriteBufferManager
 * Method:    setBufferSize
 * Signature: (JJ)Z
 */
jboolean Java_io_github_fluss_1contrib_rocksdb_WriteBufferManager_setBufferSize(
    JNIEnv* env, jclass, jlong jhandle, jlong jbuffer_size) {
  auto s = ROCKSDB_NAMESPACE::JniUtil::check_if_jlong_fits_size_t(jbuffer_size);
  if (!s.ok()) {
    ROCKSDB_NAMESPACE::IllegalArgumentExceptionJni::ThrowNew(env, s);
    return JNI_FALSE;
  }
  // SetBufferSize computes the mutable limit as new_size * 7 / 8.
  if (static_cast<size_t>(jbuffer_size) >
      std::numeric_limits<size_t>::max() / 7) {
    ROCKSDB_NAMESPACE::IllegalArgumentExceptionJni::ThrowNew(
        env, ROCKSDB_NAMESPACE::Status::InvalidArgument(
                 "buffer size exceeds SIZE_MAX / 7"));
    return JNI_FALSE;
  }
  auto* write_buffer_manager =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::WriteBufferManager>*>(
          jhandle);
  // A disabled manager does not track active memtable bytes.
  if (!write_buffer_manager->get()->enabled()) {
    return JNI_FALSE;
  }
  write_buffer_manager->get()->SetBufferSize(static_cast<size_t>(jbuffer_size));
  return JNI_TRUE;
}

/*
 * Class:     io_github_fluss_contrib_rocksdb_WriteBufferManager
 * Method:    getReservedCacheBytes
 * Signature: (J)J
 */
jlong Java_io_github_fluss_1contrib_rocksdb_WriteBufferManager_getReservedCacheBytes(
    JNIEnv*, jclass, jlong jhandle) {
  auto* write_buffer_manager =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::WriteBufferManager>*>(
          jhandle);
  return static_cast<jlong>(
      write_buffer_manager->get()->dummy_entries_in_cache_usage());
}

/*
 * Class:     io_github_fluss_contrib_rocksdb_WriteBufferManager
 * Method:    newWriteBufferManager
 * Signature: (JJ)J
 */
jlong Java_io_github_fluss_1contrib_rocksdb_WriteBufferManager_newWriteBufferManager(
    JNIEnv* /*env*/, jclass /*jclazz*/, jlong jbuffer_size, jlong jcache_handle,
    jboolean allow_stall) {
  auto* cache_ptr =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::Cache>*>(
          jcache_handle);
  auto* write_buffer_manager =
      new std::shared_ptr<ROCKSDB_NAMESPACE::WriteBufferManager>(
          std::make_shared<ROCKSDB_NAMESPACE::WriteBufferManager>(
              jbuffer_size, *cache_ptr, allow_stall));
  return GET_CPLUSPLUS_POINTER(write_buffer_manager);
}

/*
 * Class:     io_github_fluss_contrib_rocksdb_WriteBufferManager
 * Method:    disposeInternal
 * Signature: (J)V
 */
void Java_io_github_fluss_1contrib_rocksdb_WriteBufferManager_disposeInternalJni(
    JNIEnv* /*env*/, jclass /*jcls*/, jlong jhandle) {
  auto* write_buffer_manager =
      reinterpret_cast<std::shared_ptr<ROCKSDB_NAMESPACE::WriteBufferManager>*>(
          jhandle);
  assert(write_buffer_manager != nullptr);
  delete write_buffer_manager;
}
