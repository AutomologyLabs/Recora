# ADR-004: Evaluate hybrid retrieval against baselines

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

Remembered concepts may not match OCR text or filenames exactly, while exact codes and names benefit from deterministic matching. No inherited vector retrieval was found.

## Decision

Build and measure lexical and semantic retrieval separately before combining candidates in a hybrid ranker. Set weights only from the R1 benchmark; show only evidence produced by real signals.

## Alternatives

- Lexical-only: retained as required baseline and offline fallback, but insufficient as the sole target for concept-based recall.
- LLM-only search: rejected because it is nondeterministic, can require network, and current tool implementation is substring filtering rather than semantic retrieval.

## Consequences

Embedding model, vector store, score normalization, and thresholds remain open until benchmark and device evidence. Search changes must preserve per-scenario comparisons.
