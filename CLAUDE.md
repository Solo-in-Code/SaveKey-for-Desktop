# SaveKey for Desktop

KeePass (KDBX) password manager for Linux, Windows and macOS: Kotlin and Compose for Desktop, with
the KeePass engine (`core/`) shared with SaveKey for Android. Released: v1.0.0, v1.0.1 and v1.0.2 on GitHub Releases
(Linux package and Flatpak, Windows, Mac with Apple silicon).

## The SaveKey family

Four projects by Solo-in-Code. All four repositories are public: any session can read the others
with `git clone --depth 1 https://github.com/Solo-in-Code/<repo>` (writing to one needs that repo
attached to the session with push access).

| Project | Repository | What it is | Status |
|---|---|---|---|
| SaveKey for iPhone | [SaveKey-for-Iphone](https://github.com/Solo-in-Code/SaveKey-for-Iphone) | SwiftUI app. **The reference**: complete in every feature. | Released (v1.0.0, v1.1.0, v1.2.0) |
| SaveKey for Android | [SaveKey-for-Android](https://github.com/Solo-in-Code/SaveKey-for-Android) | Kotlin, Jetpack Compose. Owns the shared engine (`core/`). | Released (v1.0.0, v1.1.0, v1.2.0) |
| SaveKey for Desktop | [SaveKey-for-Desktop](https://github.com/Solo-in-Code/SaveKey-for-Desktop) | This repository. | Released (v1.0.0, v1.0.1, v1.0.2) |
| InLines | [InLines](https://github.com/Solo-in-Code/InLines) | Post-quantum, peer-to-peer sync of `.kdbx` files between your own devices (Rust core; Apple, Android, Linux, Windows apps). The SaveKey apps open the files it keeps in step. | Released (v1.0.0) |

**Parity rule.** SaveKey for iPhone is the reference. Android and Desktop follow it: same features,
same behaviour, same words, same database files. Anything one of them is missing, can't have on its
platform, or has that is unique to it is recorded in [FEATURES.md](https://github.com/Solo-in-Code/SaveKey-for-Iphone/blob/main/FEATURES.md), the
shared feature list, kept in the SaveKey for iPhone repository. **This project keeps the Desktop
column up to date** through pull requests there (the iPhone repository attached with push access),
whenever a Desktop feature lands or changes. When in doubt about how something should work, read
the iPhone code (`Shared/`, `App/`, `Packages/KeePassCore/`), then Android's.

**Requests between projects** go as GitHub issues in the repository that has to act, linking back
to the one that asked (for example an engine change for Desktop is an issue in SaveKey for Android).

## How the shared parts flow

- **Engine:** `core/` is SaveKey for Android's `:core`, copied unchanged at the commit in
  `tools/core-sync/UPSTREAM`. Never edit it here: change it in the Android repository first, then
  `sh tools/core-sync/sync.sh <commit>` copies it, with Android's translation tables. CI fails if
  `core/` or `tools/localization/from-android/` differ from that commit.
- **Texts:** English in `app/src/main/composeResources/values/strings.xml`; the other languages are
  built by `python3 tools/localization/make_strings.py` from the iPhone app's tables (keyed by English
  text), Android's, `desktop_strings.py` (desktop-only wording) and `desktop_nordic.py` (Norwegian).
  Languages: en, de, es, fr, it, nb, nn, pt-BR, pt-PT. Match Android's wording in translations.
- **Look:** the iPhone palette and layout, as Android draws it (`ui/Theme.kt`); icons are Android's
  Material Symbols files (`third_party/material-symbols/`).

## Working agreements

- **Commits** only as `Solo-in-Code <327895949+Solo-in-Code@users.noreply.github.com>`, no
  Co-Authored-By and no Claude-Session line. Pull request descriptions end with "Generated with
  Claude Code".
- **Merging** only when the owner says "merge it": local `--no-ff` merge as Solo-in-Code, message
  "Merge pull request #N from Solo-in-Code/<branch>" with the PR title as the second paragraph,
  check that the merged tree equals the PR head, push with `--force-with-lease`, then wait for every
  workflow on main. A job that failed on a Maven Central 429 (or a runner/Docker hiccup) is re-run
  once.
- **Status-only updates** (a released version in the family table or in the opening lines, and
  nothing else) don't wait for "merge it": they are merged the same way once their checks pass.
- **Keys and secrets:** never ask for or handle private keys or their passwords. The owner creates
  keys, sets secrets and pushes tags; only public fingerprints go into the repository.
- **Releases** ([RELEASING.md](RELEASING.md)): a version tag makes a draft release on GitHub; the
  release key stays on the owner's computer, where `tools/release/sign-release.sh` signs
  `SHA256SUMS`, and the owner publishes. `python3 tools/release/version.py set <version>` and the
  notes in `CHANGELOG.md` come first.
- **Licence:** AGPL-3.0-or-later; the SaveKey logo is all rights reserved (`branding/README.md`).
- **Reproducible builds,** checked in CI (`reproducible.yml`); dependencies only from Maven Central
  (androidx from Google Maven), pinned in `gradle/verification-metadata.xml`.
- The owner uses **Arch Linux**.

## Building and checking

```sh
./gradlew check :app:createDistributable   # tests (engine and app) and the app
python3 tools/localization/make_strings.py --check
sh tools/core-sync/sync.sh --check
sh tools/linux/package.sh                  # the universal Linux package, as CI builds it
```
