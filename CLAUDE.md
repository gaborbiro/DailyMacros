# DailyMacros – Claude Code Project Guide

## Project overview

Native Android app (Daily Macros). A small Firebase Cloud Functions backend (`functions/`) proxies OpenAI calls and enforces spending caps — the app has no other backend, no Docker, no web server. Android development tasks are build, test, and lint via Gradle; the proxy is a Node function deployed with the Firebase CLI (see `functions/README.md`).

## Build commands

| Task | Command |
|---|---|
| Build debug APK | `./gradlew assembleDebug` |
| Build release AAB | `./gradlew bundleRelease` |
| Run unit tests | `./gradlew testDebugUnitTest` |
| Lint | `./gradlew lintDebug` |
| Update version catalog | `./gradlew versionCatalogUpdate` |
| Deploy OpenAI proxy | `firebase deploy --only functions` (from repo root; see `functions/README.md`) |

## CI/CD and releases

The same headings are used in the CLAUDE.md of the developer's other projects (google-photos-cleaner, Investments).

**Workflows** (`.github/workflows/`)

| Workflow | Runs on | Does |
|---|---|---|
| `android.yml` (Android CI) | PR to master, push to master | Unit tests + `assembleDebug`. Every run publishes a **prerelease** with the debug APK: `build-<shortSha>` for master, `pr-<PR#>-<shortSha>` for same-repo PRs (testers install these) |
| `release.yml` (Release) | by hand, on master | The release. Picks the next patch or minor version, commits "Release x.y.z" to master, then on that commit: unit tests, signed `bundleRelease`, GitHub Release `v<version>` (the "Latest" one, tagging the commit), upload to Google Play **internal** track |
| `deploy-ai-proxy.yml` | by hand | `firebase deploy` of the OpenAI proxy / subscription functions and/or Firestore rules. Live for all users: never automatic |
| `deploy-landing-page.yml` | by hand, from any branch | Deploys https://dailymacros.dev (Firebase Hosting) and its functions. With `channel` set, hosting goes to a 30-day preview URL instead (functions still deploy live) |
| `repair-subscription.yml` | by hand | Support tool: re-verifies one user's Play subscription by `uid` or client ID |

**Versioning.** `baseVersion` at the top of `app/build.gradle.kts` is the version name (`1.14.1`) and the release
tag `v<baseVersion>`. Nobody edits it: the Release workflow sets it (the next patch or minor above every `v*` tag)
and commits "Release x.y.z". Only a major version (`2.0.0`) is set by hand, then released as it is. The versionCode
is the git commit count (`git rev-list --count HEAD`, hence `fetch-depth: 0`), so it rises by itself. Debug builds
get versionCode `Int.MAX_VALUE` and a name like `1.14.1(…)-<sha>`. The workflow refuses a version whose tag is
already on another commit. Tags: `v<version>` = release; `build-<sha>` / `pr-<n>-<sha>` = prereleases.

**Release ceremony** (everything the developer does to ship)
1. Merge what you want to release to master.
2. Actions → **Release** → Run workflow (on master) → "the next patch version" (usual) or "the next minor version".
3. If a job fails: **Re-run failed jobs** on that run (not a new run): it keeps the version already chosen.
4. `git pull` master (the "Release x.y.z" commit).
5. Play Console: test the internal-track build, then promote it to production by hand.
6. If the backend changed: Actions → **Deploy AI proxy & subscriptions** (functions, rules or both). If the
   website changed: Actions → **Deploy landing page** (leave `channel` empty for live).
7. Play Console listing / Data safety form: update by hand when behaviour or disclosures changed
   (`docs/maintenance.md`, `PRIVACY.md`).

The `release` branch is no longer used by any workflow (until 2026-12 a push to it released).

**Secrets** (GitHub → Settings → Secrets and variables → Actions)
- `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`: release signing.
- `PLAY_SERVICE_ACCOUNT_JSON`: Play upload. `FIREBASE_SERVICE_ACCOUNT_JSON`: Firebase deploys.
- `SHAKE_API_KEY` (release), `SHAKE_API_KEY_DEBUG` (debug builds). `ADMIN_REPAIR_KEY`: repair-subscription.

**Details**
- Release signing uses env vars: `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` (base64 keystore from `RELEASE_KEYSTORE_BASE64` secret in CI).
- Debug keystore is committed at `signing/keystore.jks` (password: `keystore`).
- The OpenAI key is **not** embedded in the app or CI. It lives only as a Firebase secret (`OPENAI_KEY`) used by the `functions/` proxy; keyless app builds reach OpenAI through that proxy (authenticated with an anonymous Firebase token). The hidden "Personalise AI" feature lets a user supply their own key at runtime for a direct call. See `functions/README.md`.
- Shake tester feedback (`app/.../feedback/ShakeFeedback.kt`) reads its App API key from `SHAKE_API_KEY` in `local.properties`, falling back to the `SHAKE_API_KEY` env var (CI) into `BuildConfig.SHAKE_API_KEY`. Local builds without a key still build and run, with Shake switched off. CI requires it: the first step of `android.yml` / `release.yml` fails when its secret is missing — `SHAKE_API_KEY` (release) and `SHAKE_API_KEY_DEBUG` (debug builds, separate Shake app for the `.debug` package). At runtime Shake is gated by the `shake_enabled` Remote Config flag: on by default in the console while every user is a tester; a condition on the `client_id` custom signal switches it on for individual users. Real-time Remote Config applies console changes mid-session.
- Do not introduce secrets into source control.

## Git

- Push only your own working branches. Never push to `master`, `main` or `release`: only the developer does.
- Open pull requests only when asked.

## Project-Specific Architecture Notes

Standard layered architecture (see global rules at c:\Users\GaborBiro\.claude\CLAUDE.md)
