# R1 retrieval benchmark methodology

## Purpose

Measure whether a user can retrieve saved information from remembered meaning rather than exact filenames. Benchmark is the acceptance oracle for lexical, semantic, and hybrid search changes. Scenario definitions use synthetic metadata and text; no personal library content is included.

## Corpus

`scenarios/r1-scenarios.json` defines a deterministic synthetic corpus spanning screenshots, photos, documents, receipts, tickets, saved URLs, notes, and audio transcripts. Records include titles, dates, source/type metadata, and representative OCR/transcript/user text. Binary media and device-specific MediaStore references are intentionally absent; Android ingestion and OCR fixtures are separate integration-test responsibilities.

Every benchmark run must use same corpus, query set, filters, expected IDs, and tie policy for all methods. Record corpus revision/hash, app revision, search config, embedding/provider/model revision where relevant, and device/runtime for on-device runs. Use fixed model settings or cached embeddings so repeated runs are comparable.

## Scenario contract

Each scenario contains:

- `query`: natural-language request as user might remember it.
- `expected`: required relevant item IDs.
- `acceptable`: alternate relevant IDs; may be empty.
- `irrelevant`: known hard negatives that must not be treated as relevant.
- Optional filters can be added only when the scenario explicitly specifies them.

Relevant set is `expected ∪ acceptable`. Ranking evaluation reports strict expected-only and inclusive relevant-set results. A scenario is a Top-k hit when any relevant ID occurs in first k. The benchmark must retain scenario-level ranked output for review; aggregate score alone cannot hide regressions.

## Baselines and comparison

Run identical scenarios against:

1. **Lexical baseline:** local metadata plus user/OCR/transcript text; no cloud call.
2. **Semantic baseline:** semantic candidate retrieval only, with embedding/model identity recorded.
3. **Hybrid:** lexical and semantic candidates plus metadata constraints; weights/reranking recorded and tuned only on benchmark evidence.

No baseline may call a hosted model to reinterpret the query unless the evaluated system explicitly includes that component and records payload/consent. Offline retrieval checks lexical and cached semantic paths with network disabled.

## Metrics

- Top-1, Top-3, Top-5 hit rate, both strict and inclusive.
- Zero-result rate: scenarios returning no candidates.
- Time-to-find: observed seconds from query submission to opening correct original; gather in moderated or diary usability runs, not inferred from search latency.
- Search abandonment: session ends without opening a relevant result; report denominator and session rule.
- First successful retrieval: proportion of users’ first attempt that opens relevant item; collect in UX study.
- AI-derived metadata correction rate: corrected derived fields divided by reviewed derived fields; report by field/provider and avoid treating user correction as a ranking label without consent.
- Search latency p50/p95 and candidate count as engineering diagnostics, not substitutes for user success.

## Release gates

- At least 30 scenarios must pass schema/reference validation.
- Compare lexical-only, semantic-only, and hybrid results and publish per-scenario deltas before accepting ranking changes.
- Do not claim semantic or hybrid improvement without measured improvement on agreed success metrics and no unexplained critical-query regression.
- Product thresholds for Top-k, zero-result, time-to-find, abandonment, and first success remain unresolved; Phase 13 must set them with product owner before release decision.

## Measured baseline (API 36 emulator, Universal Sentence Encoder float32)

On-device instrumented run over the 30-query corpus with USE embeddings:

```text
LEXICAL:  Top-1 1.00  Top-3 1.00  Top-5 1.00  zero-results 0/30
SEMANTIC: Top-1 0.87  Top-3 0.90  Top-5 0.90  zero-results 0/30
HYBRID:   Top-1 1.00  Top-3 1.00  Top-5 1.00  zero-results 0/30
```

Hybrid maintains the lexical baseline's perfect results while adding semantic candidate recall; no regression observed on this corpus. Semantic-only falls short on exact-code queries (booking references, model numbers), which the hybrid ranker covers through lexical scoring. Corpus is small (22 records); rerun on larger synthetic corpora and representative devices before claiming production-scale quality.

## Reproducibility

Keep scenario IDs stable. Change expected/acceptable labels only with written rationale and review; preserve previous corpus/scenario revision in Git history. New ranking code must not edit its own expected labels to make tests pass. Add representative device/runtime and offline conditions when Android harness is available.
