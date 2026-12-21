# ADR-008: Defer task and action systems beyond R1

**Date:** 2026-09-23

**Status:** accepted

**Deciders:** Product direction in approved Recora build brief

## Context

The upstream app can extract tasks and events and includes reminders, calendar actions, and task views. These features create consequential behavior and do not prove that users can find saved material.

## Decision

Defer task management, autonomous reminders/actions, and calendar workflows from R1. R1 may expose original content and derived metadata, but no consequential action execution.

## Alternatives

- Keep inherited task-first flows: rejected because they expand scope beyond FIND.
- Delete all task-related code immediately: rejected until dependencies and stored-data migration/removal risks are understood.

## Consequences

R1 UX and schema work must not depend on task entities. Reconsider only in separately approved R2/R3 scope after R1 entry gates pass.
