# Current project handoff

## Stable 2.1.11 release

The developer reported installed private 2.1.11 / 1565 worked and requested
release; specific phone scenarios were not reported. The public baseline is
v2.1.10 / 1560. Current source `b50aab047120b8d9b33494accd96b1c1f2509fb4` adds the separately requested compact
Reasoning UI; it has not been phone-tested. Private 1566 is a fallback, not the
public baseline. The earlier 1567 APK predates the UI and is obsolete.

[Release notes](docs/fork/RELEASE-v2.1.11.md), [RU/EN updater text](docs/fork/UPDATE-NOTES-v2.1.11.json),
[validation](docs/fork/VALIDATION-v2.1.11.md) and
[reproduction](docs/fork/REPRODUCIBILITY-v2.1.11.md) record the local results and
limitations. See the [release page](https://github.com/HezeAI/termux-jobs/releases/tag/v2.1.11)
for CI and public download verification. The original neighboring-chat
interruption cause remains unknown; the exact refusal path and phone close and
restart behavior remain unconfirmed. See the [2.1.10 release validation](docs/fork/VALIDATION-v2.1.10.md)
and [private close/restart verification](docs/fork/VALIDATION-2.1.11-test3.md).
Preserve old APKs, tags, update.json and Components. Do not install an APK or
stop existing user sessions within this task.

## Historical evidence and outstanding phone scenarios

Previous releases and private-build checks are recorded in the
[2.1.10 validation](docs/fork/VALIDATION-v2.1.10.md),
[2.1.9 validation](docs/fork/VALIDATION-v2.1.9.md),
[2.1.9 test3](docs/fork/VALIDATION-2.1.9-test3.md) and
[2.1.9 test7](docs/fork/VALIDATION-2.1.9-test7.md) reports. Their results
are historical and do not establish readiness of the current APK.

Earlier phone scenarios remain open where relevant: clean Ubuntu AI setup,
directory selection, provider sign-in and subagent details; CLI updater behavior
from agent menus; Antigravity sign-in; instruction, skill and preparation flows;
chat rendering, timeline animation, action details, child history and Codex
settings persistence. Check their relevance against the current source and
existing evidence before scheduling additional tests.

## Open issues and boundaries

- The older X11 notification recovery and active-desktop preservation scenarios
  still need device checks. The historical Arch X11 process had no confirmed
  test-session owner. See the [notification report](docs/fork/VALIDATION-X11-NOTIFICATIONS.md).
- Image accumulation and Codex disconnects remain open in the
  [media investigation](docs/fork/MEDIA-CONTEXT-INVESTIGATION.md).
- Android handoff and Keystore, parts of export/restore, live Gemini API/Vertex,
  and legacy/manual paths have coverage gaps in the
  [audit matrix](docs/fork/SECURITY-AUDIT-STAGE2.md).
- The historical exit to Android Home during long scrolling has no confirmed
  cause or resolution. See the [original report](docs/fork/VALIDATION-2.1.5-test7.md).
  Check the relevance of older phone and GPU scenarios before acting on them.
- Preserve working environments, processes, chats, and authentication, as well
  as prior APKs, published tags, update.json, and Components. Voice input was
  removed. MCP and plugins are outside scope.

For earlier work, see the [primary handoff archive](docs/fork/history/HANDOFF-through-2026-11-09.md),
[legacy handoff archive](docs/fork/history/HANDOFF-legacy-through-2026-11-09.md),
and [investigation history](docs/fork/history/INVESTIGATION-NOTES-through-2026-11-09.md).
Archive statuses and permissions apply only to their original tasks and dates.
