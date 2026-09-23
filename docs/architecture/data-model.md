# R1 logical data model

This is a product target model, not a description of the inherited Room schema or a complete Room schema. It refines `domain-contracts.md`; stable item-ID policy, reference multiplicity, file strategy, index implementation, and most column layout remain to be selected with tests.

## Logical records

| Record | Purpose | Lifecycle and constraints |
|---|---|---|
| `content_items` | One user-saved item in Recora | Stable opaque ID; source kind; timestamps; visibility/deletion state; no derived text embedded as sole record |
| `content_references` | One or more ways to access original content | Reference kind, opaque locator, availability/permission state, last validation; locator changes must not change item ID |
| `content_text` | User text and extracted/OCR/transcript/metadata text | Origin and provenance; processor/version for derived content; replace derived revision without replacing user input |
| `source_metadata` | Filterable source facts | MIME/type, observed/source time, display name, size/dimensions when permitted; avoid unbounded arbitrary metadata as indexed columns |
| `ai_enrichments` | Optional summaries, labels, structured extraction | Provider/model/version, source revision, created time, validated payload; revocable/deletable separately |
| `semantic_representations` | Optional versioned embedding data | Model/version, dimensions, source-text revision; rebuildable and never source of truth |
| `index_states` | Durable per-item/per-stage processing progress | Stage/state, attempt count, retry category, timestamps, processor version; recover stale in-progress stages |

Search query/result/evidence and provider configuration are domain/application contracts, not necessarily persisted as Room entities. Keep provider credentials outside this model.

## Identity and references

An item must remain the same logical item when file name or location changes, and must distinguish content changes, removals, and duplicate bytes. The existing auto-increment Room ID remains item identity for now; `sourceFingerprint` is a version-18 nullable SHA-256 of source bytes, not the item ID. Exact `originalMediaUri` lookup still does not establish identity across moves, and duplicate merging is not implemented. Full hashing has I/O and battery cost; URI-only identity may change on move; filename/time/size may collide. Phase 4 must test the resolver and deduplication policy against representative MediaStore cases before claiming reliable cross-location identity.

Original reference and app-owned cache are separate. Recora deletion first removes its derived/index records and app-owned copies; deleting an external original requires separate explicit user intent and platform permission. Missing or revoked references transition to stale/unavailable state without deleting derived data silently.

## Processing state

Candidate state vocabulary from product requirements: `DISCOVERED`, `QUEUED`, `PROCESSING`, `INDEXED`, `FAILED`, `RETRYABLE`, `STALE`, `DELETED`. This is not yet a Room enum or transition table. Phase 4/5 must define legal transitions per stage, restart recovery for abandoned work, retry limits/backoff, cancellation, processor-version invalidation, and terminal errors. A whole-item status must not hide partial success.

## Migration and preservation

- Inherited schema is Room v17 in database `recora_db`; its entities and migrations are recorded in `docs/audit/RECORA_AUDIT.md`.
- Phase 4 adds nullable `memories.sourceFingerprint` and a non-unique lookup index in Room v18. New single-image imports and screenshot copies compute the SHA-256 while copying; existing rows and grouped multi-image saves retain null fingerprints until resumable re-indexing/per-image identity is defined.
- No destructive migration or whole-model rewrite has occurred.
- Before the first migration, export and commit Room schema snapshots for current and target versions, create versioned database fixtures from each supported origin, and assert all records, source references, and cross-links survive.
- Current chain starts at 8→9 and therefore does not document upgrades from database versions 1–7. Product support for these versions is unresolved and must be decided before claiming legacy migration coverage.
- Verify application ID and private-data transfer requirements independently from Room migration. Never assume a fresh Recora package can read Recora's app-private database.
- Add uniqueness, foreign-key cascade/cleanup, deletion, duplicate, restart, and rebuild tests before schema rollout. Do not use `fallbackToDestructiveMigration` or delete the old DB as a recovery shortcut.
