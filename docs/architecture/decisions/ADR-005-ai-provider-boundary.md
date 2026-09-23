# ADR-005: Isolate AI behind capability contracts

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

Recora has Gemini, Groq, OpenAI-compatible, and local adapters behind an interface, but that interface centers chat and whole-item analysis. Product domain must remain independent of vendor SDKs and AI availability.

## Decision

Expose only operation-specific AI capabilities through provider-neutral contracts; keep provider adapters outside domain. No direct provider call from domain or UI. Local retrieval remains usable without any provider.

## Alternatives

- Call vendor SDKs from repositories/domain: rejected because vendor changes leak across architecture and privacy policy.
- Keep the current broad interface unchanged: rejected because R1 needs explicit capabilities, provenance, and minimum payload boundaries.

## Consequences

Existing adapters may be reused behind revised boundaries after payload/error tests. Capability set and provider roster are decided only when an R1 operation requires them.
