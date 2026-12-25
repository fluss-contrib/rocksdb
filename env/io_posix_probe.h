//  Copyright (c) Meta Platforms, Inc. and affiliates.
//  This source code is licensed under both the GPLv2 (found in the
//  COPYING file in the root directory) and Apache 2.0 License
//  (found in the LICENSE.Apache file in the root directory).

#pragma once

#include "rocksdb/rocksdb_namespace.h"

namespace ROCKSDB_NAMESPACE {

#if defined(OS_LINUX)
bool ProbeIOUringSupport();
#else
inline bool ProbeIOUringSupport() { return false; }
#endif

}  // namespace ROCKSDB_NAMESPACE
