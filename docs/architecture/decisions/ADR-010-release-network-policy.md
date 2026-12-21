# ADR-010: Release network policy

**Date:** 2026-09-27

**Status:** superseded (2026-11-05)

**Superseded by:** ADR-009 (Recora is local-only) and its follow-up cleanup,
which collapsed the debug and release network security configs into one
HTTPS-only policy in `main/res/xml`.

**Deciders:** Product direction with product-owner confirmation

## Context

A permissive network security config (localhost/cleartext exemptions) shipped in release builds because a single config in `src/main` applies to both build types. Local AI runtimes (Ollama, LM Studio, LocalAI) need HTTP to loopback destinations, but arbitrary cleartext to internet hostnames is an unacceptable default.

## Decision

- `src/release/res/xml/network_security_config.xml`: base config blocks cleartext everywhere; loopback destinations only (localhost, 127.0.0.1, ::1, 10.0.2.2) permit cleartext so same-device AI runtimes keep working.
- `src/debug/res/xml/network_security_config.xml`: permissive config retained for development convenience.
- Non-loopback HTTP (for example, a LAN Ollama server): blocked by the platform policy. Android's static network config cannot enumerate user-entered IP addresses, so the app surfaces a clear warning explaining the limitation and the supported alternatives (HTTPS, on-device runtime, `adb reverse` bridging) instead of a dead end. This is a documented deviation from per-endpoint runtime consent, which the platform does not allow.

## Consequences

Release builds cannot talk cleartext to internet or LAN hosts even with user consent; the warning dialog explains it. Loopback runtimes remain fully functional. Compose tooling stays out of release (debugImplementation only); R8 strips log calls in release.

## Superseded (2026-11-05)

Once ADR-009 removed the cloud providers, no feature needed cleartext at
all, not even to loopback. The separate debug and release configs were
collapsed into one HTTPS-only policy in `main/res/xml`, so every build type
gets the same rules and no cleartext exemption remains.
