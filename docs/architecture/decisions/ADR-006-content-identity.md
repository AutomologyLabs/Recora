# ADR-006: Separate item identity from source location

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

The inherited model identifies memories with auto-incrementing database IDs and stores an exact MediaStore URI. Neither proves stable identity across rename/move, content change, deletion, or duplicate discovery.

## Decision

Keep the inherited Room row ID as current item identity and store SHA-256 as source revision, never as the item ID. Exact source reference wins and a changed hash updates that row. A unique hash match across references can retain identity only if previous reference is unavailable; accessible identical items remain separate; ambiguous matches are never merged. This is incremental policy, not final multi-reference schema.

## Alternatives

- Use URI as permanent item ID: rejected because provider locators can change or become inaccessible.
- Use filename/date/size alone: rejected because collisions and edits cannot be reliably distinguished.
- Hash all bytes as the only ID: rejected because changed bytes would change item ID, full-file I/O has battery/performance cost, and identical bytes may represent separate user saves.

## Consequences

Phase 4 implements revision hashing and a conservative match resolver. Remaining risk: current entity stores only one original reference; complete alias/history, moved-and-modified resolution, and stale/deleted-reference lifecycle require further model work and tests.
