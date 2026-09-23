# ADR-006: Separate item identity from source location

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

The inherited model identifies memories with auto-incrementing database IDs and stores an exact MediaStore URI. Neither proves stable identity across rename/move, content change, deletion, or duplicate discovery.

## Decision

Recora's persistent content-item identity is independent of a mutable source locator. Track references and source revisions separately; select the identity/deduplication algorithm only after platform and corpus tests.

## Alternatives

- Use URI as permanent item ID: rejected because provider locators can change or become inaccessible.
- Use filename/date/size alone: rejected because collisions and edits cannot be reliably distinguished.
- Hash all bytes as the only identity: deferred because full-file I/O has battery/performance cost and identical bytes may represent separate user saves.

## Consequences

Phase 4 must define identity, revision, duplicate policy, and permission behavior with tests. No identity migration or algorithm is selected by this ADR.
