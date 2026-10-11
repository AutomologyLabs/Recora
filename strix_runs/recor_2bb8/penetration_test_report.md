# Security Penetration Test Report

**Generated:** 2026-10-11 12:44:44 UTC

# Executive Summary

The scan could not assess its authorized target. `/workspace/Recor` is the only authorized target (a live bind mount of the user's real directory `/home/ak/Documents/Projects/AML/Recor`), and it is not readable from this environment: every open/read/readdir of the directory is denied by the container's LSM regardless of privilege, so no source file, no route or handler, and no runtime service could ever be reached.

**Key findings** — none reportable as vulnerabilities: no code, manifest, or running service was accessible, therefore no vulnerability was confirmed and no threat model could be derived. The single outcome is an access blocker (recorded as an open follow-up item in coverage).

**Business impact of the blocker**: an assessment of the Recor codebase has not taken place. Without remediation of the mount, the project remains unassessed; please treat this deliverable as "engagement not yet started", not as "target found clean".

**Required to proceed**: an operator must make the target readable to the assessment container — either relabel the bind mount for the container (e.g. `container_file_t` / `security-opt label=disable`) or expose the repository at a readable path (or a copy/tarball). Once the mount is readable, re-running this scan with the same scope will perform the full static + dynamic assessment of `/workspace/Recor`.

# Methodology

**Framework**: OWASP WSTG-aligned assessment, white-box mode (source code provided) — intended phases: (1) repository/attack-surface mapping, (2) source-aware static triage, (3) dynamic validation of started services, (4) reporting with inline fixes.

**Engagement type**: White-box, single target `/workspace/Recor` (bind mount of `/home/ak/Documents/Projects/AML/Recor`; `.git` mounted read-only).

**Scope and constraints**: local codebase only; no URL/web target was provided, so all testing depends on reading the mounted source and starting any locally runnable services.

**Access attempts performed (all denied)**:
1. Unprivileged and `sudo` (root) reads: `ls`, `find`, `git status`, `stat`, O_PATH open — directory contents unreaddable at both privilege levels.
2. Root confirmed effective (`sudo -n id` = uid 0) but the directory's `root:root 0755` labels still denied traversal-into-contents, ruling out plain DAC as the cause.
3. SELinux investigation: process context `container_t:s0:c263,c795`; mount context `unconfined_u:object_r:user_home_t:s0`; `chcon` rejected even as root; `/sys/fs/selinux` is an empty masked tmpfs, so policy could not be inspected or relaxed from inside the container.
4. Container-escape avenues checked for a legitimate same-host vantage point: no Docker/containerd socket, no block devices, no way to reach PID 1's mount namespace — all absent.
5. Sandbox-wide search for any alternate copy or archive of the repository under `/workspace`, `/home`, `/root`, `/tmp`, `/opt`, `/srv`, `/var/tmp`, `/app` — none exists.

**Coverage recorded**: one open (`needs_follow_up`) entry for the target mount itself; no surface could be assessed, so no further coverage rows exist.

# Technical Analysis

**Severity model**: not applicable — zero findings were filed because zero code or endpoints were observable. There is no severity distribution to report; the run's sole technical result is the access failure documented in `needs_follow_up` coverage.

**What was attempted (confirmed by evidence)**:
- `ls`, `find`, `stat`, O_PATH opens, `git status`, and `sudo`-elevated variants all fail to read `/workspace/Recor` or its `.git` mount.
- The denial is LSM-mediated, not permission-bits: DAC permissions (0755, root-owned) would have allowed traversal under uid 0, and `sudo` root is verified effective yet still denied. The mount's SELinux label (`user_home_t`) does not match this container's domain (`container_t:s0:c263,c795`), and the policy cannot be inspected or altered from inside (no `setenforce`, masked `/sys/fs/selinux`, `chcon` denied even as root).
- No alternate route to the code exists: no container-runtime socket, no block device, no host PID-1 mount-namespace access, and no duplicate/backup copy of the repository anywhere in the sandbox.

**Systemic themes**: this is an environment/deployment configuration gap (host-to-container bind-mount labeling), not a weakness in the Recor application itself. No conclusion about Recor's security posture can be drawn from this run.

# Recommendations

**Immediate**
1. Fix target availability before any reassessment: relabel the `/workspace/Recor` bind mount so the assessment container can read it (SELinux `container_file_t` on the exported tree, or launch the sandbox with `--security-opt label=disable`), or provide the repository at an accessible path or archive.
2. Re-run the scan with identical scope (`local_code: /workspace/Recor`) once the mount is readable; nothing from this run blocks or biases the follow-up.

**Short-term**
3. Keep the `.git` read-only restriction in place on any relabeled mount; read-only history is desirable for the assessment while preventing writes to the user's real repository.
4. Provide expected service start instructions (Dockerfile, `docker-compose.yml`, or README run commands) alongside the readable mount so dynamic validation can begin immediately in the re-run.

**Medium-term**
5. For future runs, expose user-hosted codebases via a dedicated read-only copy or volume instead of a live host mount, to avoid host-labeling conflicts with the assessment container.

**Retest & validation guidance**: after the mount fix, verify readability with a simple directory listing and a `git log` check from inside the sandbox before relaunching the full assessment.

