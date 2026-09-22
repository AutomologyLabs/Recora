# R1 domain contracts

These contracts describe product meaning, not Room schema or Android implementation. Phase 3 will translate them into package-level Kotlin types after persistence and migration design. Phase 4 will decide stable identity semantics. No provider, database, Compose, MediaStore, or Android `Uri` type belongs in the domain contract.

| Contract | R1 purpose | Minimum information |
|---|---|---|
| `ContentItem` | One indexed saved item; original remains authoritative | Stable domain ID; source kind; created/observed timestamps; lifecycle/index state |
| `ContentReference` | Locate original without claiming ownership of it | Opaque reference value; reference kind; access/open capability; last validation state |
| `ContentText` | Searchable extracted or user-supplied text | Text; origin (`USER`, `OCR`, `TRANSCRIPT`, `METADATA`, `IMPORT`); language if known; processor/version if derived |
| `SourceMetadata` | Deterministic filters and source display | MIME/type; display name; source timestamp; optional size/dimensions; provider-specific fields stay in adapter |
| `SemanticRepresentation` | Versioned vector candidate generation when supported | Vector values; model identifier/version; dimensions; source-text version; creation time |
| `AIEnrichment` | Derived labels/description with provenance | Enrichment kind/value; provider/model; source revision; created time; confidence only when provider supplies meaningful confidence |
| `IndexState` | Explain processing, retry, and stale/deleted lifecycle | State; stage; attempts; retryable flag; last error category; updated time |
| `SearchQuery` | Retrieval request independent of UI | Natural-language text; optional type/date/source filters; bounded result limit |
| `SearchResult` | Ranked item with measured signals | Item ID; rank; component scores/signals; evidence collection |
| `SearchEvidence` | Explain real retrieval match | Signal kind; matched field/artifact; optional matched text span/value; no generated rationale without evidence |
| `ProviderConfig` | Select explicit capabilities without exposing credentials | Provider ID; declared capabilities; local/remote classification; enabled/consent state; opaque credential reference |

## Contract rules

- Original source reference and derived artifacts have separate lifecycles. Reprocessing derived data must not overwrite originals.
- `ContentText` and `AIEnrichment` retain provenance so stale or corrected output can be replaced without losing user input.
- `IndexState` is persisted per item/stage and recoverable after process death. Exact states and transitions are finalized with pipeline tests in Phase 4/5.
- Search filters are optional constraints; ranking weights are not part of the contract and must be benchmark-derived.
- Evidence records only actual lexical, semantic, metadata, type, or date signals used for retrieval.
- Provider configuration stores references to secure credentials, never credential values in domain objects or logs.
- `SemanticRepresentation` remains optional. Lexical/local metadata retrieval must work without it or any provider.
- This contract is not authorization to migrate the inherited database yet. Phase 3 must document target schema and migration plan; Phase 4/5 add migrations only with fixtures and data-preservation tests.

## R1 scope disposition

Keep content identity, source reference, extracted text, metadata, index lifecycle, query/result/evidence, and optional semantic representation in the R1 contract. Do not add task, reminder, collection, chat, workflow, or cloud-storage domain contracts for R1. `AIEnrichment` supports optional derived metadata only; it is not the system of record.
