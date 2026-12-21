# ADR-002: R1 prioritizes retrieval

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

The upstream app includes chat, tasks, reminders, collections, and proactive actions. Recora's initial user problem is finding intentionally saved content, and added workflows can obscure whether that problem is solved.

## Decision

R1 is FIND: local discovery, extraction, lexical and semantic retrieval, ranking, evidence, and original access. Defer task/action workflows, collaboration, and general assistant behavior.

## Alternatives

- Preserve all inherited feature priorities: rejected because task/chat surfaces compete with retrieval-first UX.
- Remove every non-R1 feature immediately: rejected because dependencies and data impact are not yet fully audited.

## Consequences

R1 gates use search success and benchmark outcomes, not screen count. Deferred code remains until dependency, migration, and removal safety are established.
