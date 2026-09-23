# ADR-007: Gate search changes with a retrieval benchmark

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

Search quality is user-visible and ranking changes can trade exact matches for concept matches. Subjective spot-checking cannot expose regressions across content types.

## Decision

Maintain a versioned corpus and at least 30 retrieval scenarios; compare lexical, semantic, and hybrid results and retain per-scenario outputs before accepting meaningful search changes.

## Alternatives

- Ship based on manual impressions: rejected because results are not repeatable or comparable.
- Optimize aggregate score only: rejected because it can hide failures on specific user queries.

## Consequences

Benchmark labels require review and rationale. Product thresholds and human time-to-find/abandonment study design remain open for Phase 13.
