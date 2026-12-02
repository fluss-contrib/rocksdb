Added Java APIs `Cache.setCapacity(long)`, `WriteBufferManager.setBufferSize(long)`, and `WriteBufferManager.getReservedCacheBytes()` for resizing shared memory budgets and inspecting memtable cache reservations.

RocksJava `BlockBasedTableConfig.setCacheUsageCharged(CacheEntryRole, CacheUsageDecision)` configures block-cache charging for table readers, file metadata, and filter construction. `FALLBACK` removes the role override and retains its native default.
