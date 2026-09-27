# Release security policy ADR and component inventory

## ADR-009: Release network policy and component exposure

**Date:** 2026-09-27
**Status:** accepted
**Deciders:** Product direction with product-owner confirmation

### Context

A permissive network security config (localhost/cleartext exemptions) shipped in release builds because a single config in `src/main` applies to both build types. Local AI runtimes (Ollama, LM Studio, LocalAI) need HTTP to loopback destinations, but arbitrary cleartext to internet hostnames is an unacceptable default.

### Decision

- `src/release/res/xml/network_security_config.xml`: base config blocks cleartext everywhere; loopback destinations only (localhost, 127.0.0.1, ::1, 10.0.2.2) permit cleartext so same-device AI runtimes keep working.
- `src/debug/res/xml/network_security_config.xml`: permissive config retained for development convenience.
- Non-loopback HTTP (for example, a LAN Ollama server): blocked by the platform policy. Android's static network config cannot enumerate user-entered IP addresses, so the app surfaces a clear warning explaining the limitation and the supported alternatives (HTTPS, on-device runtime, `adb reverse` bridging) instead of a dead end. This is a documented deviation from per-endpoint runtime consent, which the platform does not allow.

### Consequences

Release builds cannot talk cleartext to internet or LAN hosts even with user consent; the warning dialog explains it. Loopback runtimes remain fully functional. Compose tooling stays out of release (debugImplementation only); R8 strips log calls in release.

## Android component inventory

| Component | Type | Exported | Exposure and validation |
|---|---|---|---|
| `MainActivity` | Activity | yes | Launcher; deep links `recora://detail`, `recora://post-capture-edit` with typed Int args; share intent extras sanitized and length-capped; navigate routes validated against an allowlist |
| `QuickSaveActivity` | Activity | no | Share alias target; ACTION_SEND only; share-sheet setting gate; text sanitized |
| `OpenInAppActivity` | Activity | no | Share alias target; ACTION_SEND only; text sanitized |
| `ShareActivity` | Activity | no | ACTION_SEND only; text sanitized |
| `ShareCalendarActivity` | Activity | yes | ACTION_SEND text/calendar only; subject/text sanitized |
| `ProcessTextActivity` | Activity | yes | PROCESS_TEXT contract only; text sanitized; READONLY-flag fallback removed |
| `ShortcutOverlayActivity` | Activity | yes | Requires the `shortcut_action` extra (launcher shortcuts supply it); arbitrary explicit starts are ignored |
| `ShareQuickSave`, `ShareOpenInApp` | Activity alias | yes | Share-sheet MIME filters: `image/*` and `text/plain` only |
| `RecoraApplication` | Application | n/a | `allowBackup=false` |
| `OverlayService` | Service | no | `foregroundServiceType=microphone/shortService`; SYSTEM_ALERT_WINDOW gated by user opt-in; invisible handles pass through touches |
| `EdgeGestureService` | Service | no | shortService; user opt-in |
| `AddMemoryTileService` | Service | yes | BIND_QUICK_SETTINGS_TILE permission required by callers |
| `SystemForegroundService` | Service (WorkManager) | merged | dataSync type; platform-managed |
| `BootReceiver` | Receiver | no | BOOT_COMPLETED; restores only user-enabled services |
| `MemoryPulseWidgetReceiver`, `CaptureBarWidgetReceiver` | Receivers | no | APPWIDGET_UPDATE only |
| `FileProvider` | Provider | no | `grantUriPermissions=true`, scoped paths |

All external entry points sanitize untrusted text with `InputGuard` (100k char text cap, 2 KB URL cap, http/https-only URLs). Backup excludes `secure_settings` (credentials) and R8 strips log calls in release. The diagnostic log-export flow was removed in an earlier phase; no diagnostic export exists to redact.
