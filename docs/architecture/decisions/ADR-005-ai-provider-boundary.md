# ADR-005: Isolate AI behind capability contracts

**Date:** 2026-09-23

**Status:** superseded (2026-11-05)

**Superseded by:** the local-only decision recorded in ADR-009

**Deciders:** Product direction in approved Recora build brief

## Context

Recora had Gemini, Groq, OpenAI-compatible, and local adapters behind an
interface, but that interface centers chat and whole-item analysis. Product
domain must remain independent of vendor SDKs and AI availability.

## Decision

Expose only operation-specific AI capabilities through provider-neutral contracts; keep provider adapters outside domain. No direct provider call from domain or UI. Local retrieval remains usable without any provider.

## Alternatives

- Call vendor SDKs from repositories/domain: rejected because vendor changes leak across architecture and privacy policy.
- Keep the current broad interface unchanged: rejected because R1 needs explicit capabilities, provenance, and minimum payload boundaries.

## Consequences

Existing adapters may be reused behind revised boundaries after payload/error tests. Capability set and provider roster are decided only when an R1 operation requires them.

## Superseded (2026-11-05)

Recora is a local-only app: the cloud adapters, the provider interface and
the provider factory were removed together with their SDKs, API-key storage
and settings UI. Only the on-device engine remains
(`com.recora.app.ai.ondevice.OnDeviceEnricher`), reached through
`com.recora.app.ai.MemoryAnalysisService`. A provider framework with a
single implementation would only add indirection, so the boundary is now
the capability itself: enrichment runs on the phone or it does not run.
