# ADR-003: Keep core retrieval local-first

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

Saved screenshots, files, notes, and URLs are private. Existing provider processing can transmit full media, while retrieval must continue when network or AI is unavailable.

## Decision

Store source references and derived indexes locally. Core metadata and lexical retrieval must operate offline. Cloud processing is optional, operation-specific, minimum-payload, observable, revocable, and explicitly consented.

## Alternatives

- Mandatory cloud analysis: rejected because it violates local-first privacy and availability.
- Cloud sync as primary store: rejected because synchronization is outside R1 and adds account/data governance requirements.

## Consequences

Local extraction and indexing quality become core engineering work. Optional providers need consent and payload tests; offline behavior must be benchmarked. Exact local model choices remain open.
