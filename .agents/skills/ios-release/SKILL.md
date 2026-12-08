---
name: ios-release
description: >-
  End-to-end iOS App Store Connect release workflow for ETTCounter using asc CLI:
  verifies version and build readiness, generates localized ja/en-US metadata under
  ./metadata/version/<version>/, stages a PREPARE_FOR_SUBMISSION draft with
  asc release stage, and optionally submits for review after explicit confirmation.
  Use when asked to prepare, stage, draft, update metadata for, or submit an
  ETTCounter iOS App Store release.
---

# ETTCounter iOS Release Workflow

## Overview

Automates the App Store Connect release flow for the `ETTCounter` iOS app (`com.kinn.ETTCounter`) using the `asc` CLI, from build verification and `ja` / `en-US` release-notes preparation to staging a draft (`PREPARE_FOR_SUBMISSION`) and submitting for review.

## Project Constants

- **App Name**: `ETTCounter`
- **App ID**: `6841725526`
- **Bundle ID**: `com.kinn.ETTCounter`
- **Platform**: `IOS`
- **`asc` Profile**: `kinn` (always pass `--profile kinn` on `asc` commands)
- **App Store Locales**: `ja` (primary), `en-US`
- **Xcode Version File**: [project.xcproj](../../../ios/ETTCounter/ETTCounter.xcodeproj/project.xcproj) (`MARKETING_VERSION`)
- **Canonical Metadata Root**: [metadata](../../../metadata)

## Dependencies

Load and follow these installed skills where applicable rather than reimplementing their details:
- `asc-cli-usage` — `asc` CLI flag, output, and auth conventions.
- `asc-id-resolver` — Resolving app, build, and version IDs.
- `asc-build-lifecycle` — Waiting on build processing (`VALID` state) and checking builds.
- `asc-whats-new-writer` — Tone, length limits (170-char hook, ≤ 4000 chars), and localization of `whatsNew`.
- `asc-metadata-sync` — Canonical `./metadata` layout, validation, and dry-run/apply rules.
- `asc-release-flow` — Staging (`asc release stage`) and submitting (`asc review submit`) rules.
- `asc-submission-health` — Diagnosing readiness blockers, rejections, or stuck submissions.

## Workflow

### 1. Check Version and Target Build

1. Read `MARKETING_VERSION` in [project.xcproj](../../../ios/ETTCounter/ETTCounter.xcodeproj/project.xcproj) and list existing App Store Connect versions:
   ```bash
   asc --profile kinn versions list --app "6841725526" --paginate --output table
   ```
2. List recent iOS builds to find the target `BUILD_ID` (or verify the user-specified build number):
   ```bash
   asc --profile kinn builds list --app "6841725526" --sort -uploadedDate --limit 10 --output table
   ```
3. If the target build is still processing (`PROCESSING`), wait until it becomes `VALID`:
   ```bash
   asc --profile kinn builds wait --build-id "<BUILD_ID>"
   ```
4. If no build exists yet for the target version:
   - Check Xcode Cloud status with `asc --profile kinn xcode-cloud status` (the repo's `.github/workflows/release.yml` fast-forwards `main` → `production` to trigger Xcode Cloud builds), or ask the user whether to trigger an Xcode Cloud build (`asc --profile kinn xcode-cloud run`) or build/upload locally (`asc --profile kinn publish appstore`).
5. Confirm before continuing:
   - `processingState` is `VALID`
   - `expired` is `false`
   - `usesNonExemptEncryption` is `false` (`exempt`, matching `INFOPLIST_KEY_ITSAppUsesNonExemptEncryption: NO`)

### 2. Prepare and Validate Canonical Metadata

1. Check iOS-specific changes since the previous released tag so `whatsNew` reflects only user-facing changes actually present in the iOS app (do not include Android/Meta Quest-only changes unless they also apply to iOS):
   ```bash
   git log <prev_tag>..HEAD --oneline -- ios/
   ```
2. Check whether `./metadata/app-info/` matches App Store Connect, and copy the previous version's `metadata/version/<prev_version>/{ja,en-US}.json` to `metadata/version/<version>/{ja,en-US}.json`.
3. Update `whatsNew` in both `ja.json` and `en-US.json` (and other version fields only if requested). Keep screenshots untouched unless the user explicitly asks to update screenshots (App Store Connect carries over screenshots from the prior version, and `asc release stage` applies `localizations` only by default).
4. Validate local metadata before touching App Store Connect:
   ```bash
   asc metadata validate --dir "./metadata" --output table
   ```
   Ensure `Errors: 0` before proceeding.

### 3. Dry-Run and Stage the Release Draft

1. Always preview with `--dry-run` first:
   ```bash
   asc --profile kinn release stage \
     --app "6841725526" \
     --version "<VERSION>" \
     --build-id "<BUILD_ID>" \
     --metadata-dir "./metadata" \
     --dry-run \
     --output json --pretty
   ```
2. Verify the dry-run plan creates/updates `<VERSION>` on `IOS` and targets `<BUILD_ID>`.
3. Execute staging with `--confirm` (this creates/updates the `PREPARE_FOR_SUBMISSION` draft, applies `ja`/`en-US` metadata, attaches the build, and runs readiness validation without submitting for review):
   ```bash
   asc --profile kinn release stage \
     --app "6841725526" \
     --version "<VERSION>" \
     --build-id "<BUILD_ID>" \
     --metadata-dir "./metadata" \
     --confirm \
     --output json --pretty
   ```
4. Check `validate_readiness` output:
   - `errors: 0, blocking: 0` is expected (advisories like `build.upload_requirement.sdk_unverified` and `privacy.publish_state.unverified` are non-blocking `info` checks).
   - If any blocking error appears, stop and follow `asc-submission-health`.

### 4. Verify the Draft and Clean Up Checkpoints

1. Verify the created/updated version state, attached build, and localizations:
   ```bash
   asc --profile kinn versions view --version-id "<VERSION_ID>" --include-build --output json
   asc --profile kinn localizations list --version "<VERSION_ID>" --output table
   ```
2. If `asc release stage` created a temporary `.asc/release/checkpoints/` directory in the repo root and staging finished with `"status": "ok"`, remove `.asc/` if it contains only that completed checkpoint so the git working tree stays clean.

### 5. Submit for Review (Only When Explicitly Requested)

Never run `asc review submit` unless the user explicitly asks to submit for App Store review (creating a draft stops at Step 4).

1. Dry-run first:
   ```bash
   asc --profile kinn review submit \
     --app "6841725526" \
     --version "<VERSION>" \
     --build-id "<BUILD_ID>" \
     --dry-run \
     --output table
   ```
2. Confirm with the user, then submit:
   ```bash
   asc --profile kinn review submit \
     --app "6841725526" \
     --version "<VERSION>" \
     --build-id "<BUILD_ID>" \
     --confirm
   ```
3. Report the app ID, version ID, build ID, submission ID, and monitoring command:
   ```bash
   asc --profile kinn review submissions list --app "6841725526" --paginate --output table
   ```

## Common Mistakes

- **Omitting `--profile kinn`**: If the default keychain profile belongs to another app, `ensure_version` fails with `403 This request is forbidden for security reasons: The API key in use does not allow this request`. Always pass `--profile kinn`.
- **Using `--build` instead of `--build-id` on `asc release stage`**: The required flag in `asc release stage` is `--build-id` (whereas `asc review submit` accepts `--build-id`, `--build-number`, or `--latest`).
- **Passing `--metadata-dir "./metadata/version/<version>"`**: `asc release stage` expects the metadata root `--metadata-dir "./metadata"`, which contains `app-info/` and `version/<version>/`.
- **Mixing Meta Quest / Android changes into iOS `whatsNew`**: Always check `git log <prev_tag>..HEAD -- ios/` so iOS release notes accurately describe iOS changes only.
