# 7. Concurrency: atomic upsert, ETag/If-Match, required Idempotency-Key

**Status:** accepted

## Decision
- **Add** is one `INSERT ... ON CONFLICT DO UPDATE` statement. Concurrent adds of the same lot serialise on the unique index and end as one row holding the sum. No application locks, so it holds across any number of app instances.
- **Edit** requires `If-Match` with the duck's ETag (its version). A stale ETag returns 412, a missing one 428. This prevents lost updates, including an edit based on a version from before a merge.
- **Add** requires an `Idempotency-Key` header (a UUID). The key is claimed in the same transaction as the add, so a retry with the same key returns the first response and adds nothing; a reused key with a different body returns 422; a failed add releases the key. Keys are purged after 24 hours.

## Why
The brief tests "behaviour under concurrent requests". Without idempotency, a client retry after a lost response would silently double the stock.
