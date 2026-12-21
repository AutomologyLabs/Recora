# ADR-001: Recora is a new product based on the upstream Recora code

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

Recora's Android implementation comes from an existing open-source project,
the upstream Recora repository (MIT licensed). That code provides useful app
plumbing, but its product identity, repository history, UX, and R1 scope do
not define this product. Recora requires a clean product boundary while
retaining software provenance and required licensing.

## Decision

Create Recora as a fresh repository and product identity, selectively
adapting audited upstream implementation. Preserve the MIT copyright and
attribution; do not inherit the upstream Git history or misrepresent
provenance. In the docs, "upstream" always means the imported code from the
upstream Recora repository, and "Recora" means this product.

## Alternatives

- Rename the upstream repository in place: rejected because it carries
  upstream history and does not establish an independent Recora boundary.
- Rebuild from scratch: rejected because useful Android implementation
  exists and must be assessed before replacement.

## Consequences

Recora gets its own scope, namespace, docs, benchmark, and release criteria.
Reuse decisions require source evidence; legacy data transfer and final
application ID remain explicit migration/release decisions.
