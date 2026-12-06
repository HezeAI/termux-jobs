# Termux Job’s design preview 0.2.0

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

The private build presents the Termux Job’s workspace from a full source copy.
It uses the native sidebar, chat timeline, dialog components and settings
cards. The launcher opens a preview activity on its own package. The sidebar
contains terminal sessions, saved agent chats, servers and application tools.
Sample pages cover project files and Git changes, instructions, skills, context
and approvals, CLI and app updates, session forms, desktop and environment
settings, libraries, backups and data controls. There are 40 routed views.
Several deeper forms use simplified samples.

The graphite and mint palette applies to the sidebar, chat and shared cards
and dialogs. The sidebar, message arrivals and page transitions use native
Android animations. The seven replacement vectors use pinned Lucide icons and
the APK includes the license notices. Other web design references informed
spacing and interaction choices. The preview uses the existing Android Views
toolkit.

## Artifact and compatibility

- Artifact `build/apk/Termux-Jobs-Full-Design-Preview-v0.2.0-arm64.apk`
- Package `com.termux.jobs.designpreview`, version 0.2.0 (2), ARM64, min API 26
  and target API 28
- SHA-256 `6783a465c6b70bb7f26bfab308baba9eaf7c9c6babf42040abfc2e622c80f2ba`
- Signer SHA-256
  `2ba3b384343b133c34f5d29191eea81b9de2c98e676c8386eaf2f7baab37fe4c`
- The package and signer differ from the working `com.termux` APK. The
  example files, profiles and CLI states are local fixtures. The app has
  no permissions, shared UID, services, receivers or providers. Opening
  example controls leaves shells, agents, SSH, X11 and working data untouched.

## Checks

**Checked anew.** Release compilation, resource linking and signing used the
existing local build tools on the isolated source stage. The final file passed
the signature, manifest, ZIP integrity and alignment checks. Inspection
confirmed 14,738 DEX definitions with the required runtime types present and
remaining optional references reviewed by the repository checker. All three
ARM64 native ELFs have 16 KiB load-segment alignment and match the working
APK's native bytes. The APK declares no debug flag. The package entry inventory
and source delta show the preview assets and license, with no project signing,
credential or history files. The working APK retained its original SHA-256.

The staged RU/EN catalogs and both launcher labels passed the locale check.
The route scan found a destination for each of the 40 rendered views.
A Robolectric API 26 test launched the preview, opened 20 nested routes and
returned to the chat after each route.
Independent review identified API 26 handling, unreachable nested dialogs and
incorrect profile selection in the CLI preview. The recheck confirmed fixes
and the reviewer reported no remaining material findings within the mock scope.
The initial legacy package Lint task emitted AndroidX and Kotlin toolchain
diagnostics. Compilation and packaging are reported independently of Lint.
Modern Lint 7.4.2 completed analysis of app, terminal-emulator, terminal-view,
termux-shared and x11 with zero errors and 309 warnings. The first Lint runs
flagged vibration calls in the inactive terminal code after permission
removal. The preview disables the device bell in its private source stage.
The final report retains the compile SDK support warning.

**Reused.** The build reused the installed project-local SDK, libraries,
original runtime assets and private preview signing identity. The final-file
checks ran again after packaging. The working data tree was outside the
preview's application ID.

**Not checked.** Android device installation, visual layout and animation,
keyboard and TalkBack on the device were outside the available checks.

## Local evidence

- Package checks (local evidence: `.verification/source/preview-final.json`; not included in the public source)
- Runtime inventory (local evidence: `.verification/source/preview-runtime.json`; not included in the public source)
- Route inventory (local evidence: `.verification/source/preview-routes.txt`; not included in the public source)
- API 26 navigation test (local evidence: `.verification/source/preview-navigation-test.xml`; not included in the public source)
- Modern Lint summary (local evidence: `.verification/source/preview-modern-lint.json`; not included in the public source)
- Source delta (local evidence: `.verification/source/design-preview-source.patch`; not included in the public source)
- Lucide source identities (local evidence: `.verification/source/ui-preview/icon-sources.json`; not included in the public source)
