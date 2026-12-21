# Maintenance and release notes

## Building, Signing and Shipping

- Actions → **Release** → Run workflow on master, choosing the next patch or minor version. It sets `baseVersion` in `app/build.gradle.kts`, commits "Release x.y.z", creates the Git tag and GitHub Release `v{version}` and uploads to the Play internal track (see the [release workflow](../.github/workflows/release.yml)). The versionCode is the git commit count and needs no edit. The full ceremony is in `CLAUDE.md`, "CI/CD and releases".

```sh
./gradlew versionCatalogUpdate
```

## Pending doc/text updates for hidden features

Some features are currently hidden, so their data handling was deliberately
left out of the user-facing privacy text. When a feature below is unhidden or
shipped, make the listed changes so the disclosures stay accurate.

### Personalise AI (bring-your-own OpenAI key)

- `PRIVACY.md`, "Data sent to OpenAI" section: change the opening of the routing
  paragraph from "These requests are routed…" back to "By default these
  requests are routed…", and re-add the paragraph explaining that supplying a
  personal key sends requests directly to OpenAI, bypassing the developer's
  proxy, and that the key is stored encrypted on-device and never backed up
  off the device.
- `PRIVACY.md`, "Optional cloud backup" section: re-add "Your encrypted API key
  is never included in any backup."
- Play Console Data safety form: note the direct-to-OpenAI path for BYO-key users.

### Weekly insights

- `PRIVACY.md`, "Data sent to OpenAI" section: change the intro to "When you add
  a meal, or request weekly insights, the app sends…" and re-add the bullet that
  your recent food diary (~2 weeks of entries) and nutritional targets are sent
  to OpenAI for insights.
- `features/settings/.../res/values/strings.xml`, `settings_privacy_disclosure`:
  re-add "and, for weekly insights, your recent food diary" to the sentence
  about what is sent to OpenAI.
- Play Console Data safety form: confirm recent-diary + targets are covered.

### Auto photo detection (scan camera folder)

Unlike the other two, this feature needs a manifest permission, so enabling it
requires a **new app release** — a Remote Config flip alone is not enough.

- `app/src/main/AndroidManifest.xml`: re-add the two media permissions (currently
  removed, see the comment there):
  ```xml
  <uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />
  <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
  ```
- `PRIVACY.md`, "Permissions" section: expand the `READ_MEDIA_IMAGES` bullet to
  note that, when auto-detection is enabled, the app scans new photos in your
  Camera folder to suggest them as candidate meals (and that those photos are
  only analysed when the feature is used).
- Play Console → "Photo and video permissions" declaration: justify the broad
  `READ_MEDIA_IMAGES` access (continuous camera-folder scan). Removed for now
  because the visible app only uses the Android Photo Picker + share sheet.
- Play Console Data safety form: cover the camera-folder scan use.


