# Component inventory

The decision about release network policy that used to live in this file is
now [ADR-010](../architecture/decisions/ADR-010-release-network-policy.md).

## Android component inventory

| Component | Type | Exported | Exposure and validation |
|---|---|---|---|
| `MainActivity` | Activity | yes | Launcher; deep links `recora://detail`, `recora://post-capture-edit` with typed Int args; share intent extras sanitized and length-capped; navigate routes validated against an allowlist |
| `QuickSaveActivity` | Activity | no | Share alias target; ACTION_SEND only; share-sheet setting gate; text sanitized |
| `OpenInAppActivity` | Activity | no | Share alias target; ACTION_SEND only; text sanitized |
| `ShareCalendarActivity` | Activity | yes | ACTION_SEND text/calendar only; subject/text sanitized |
| `ProcessTextActivity` | Activity | yes | PROCESS_TEXT contract only; text sanitized; READONLY-flag fallback removed |
| `ShortcutOverlayActivity` | Activity | no | Private trampoline; only app-owned quick settings tile starts it. Static launcher shortcut routes through MainActivity. |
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
