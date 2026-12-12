# Continuous integration

Two workflows live in `.github/workflows/` and share `.github/actions/setup-build`.

## CI (`ci.yml`)

Runs on every pull request, push to `master` and `v2`, merge queue, and `workflow_dispatch`.

| Job | Command | Artifact |
|---|---|---|
| Format | `./gradlew spotlessCheck` | — |
| Unit tests | `./gradlew test --continue` | Test reports (on failure) |
| Lint | `./gradlew lint :app:lintPlaystoreDebug --continue` | Lint reports |
| Debug build | `./gradlew :app:assembleFossDebug :app:assemblePlaystoreDebug` | FOSS debug APK |
| `CI` | Gate requiring all four jobs above to succeed | — |

**Branch protection:** require only the `CI` gate job (stays stable if jobs are renamed/added, and
treats skipped or cancelled jobs as failures).

### Design decisions

- **No `sdkmanager` setup action:** Uses the SDK and accepted licenses preinstalled on the runner;
  AGP downloads required platforms and build tools automatically.
- **Pinned runner (`ubuntu-24.04`):** Never `ubuntu-latest`, so SDK changes are tested explicitly
  via PR. Update manually in both workflows.
- **Commit-SHA pinned actions** with version comments; Dependabot (`.github/dependabot.yml`) updates
  action pins and Gradle dependencies weekly.
- **Cache policy:** Only pushes on `master` and `v2` write the Gradle cache; PRs read it read-only
  to protect cache quota.
- **Lint covers both flavors here only:** the app sets `checkReleaseBuilds = false`, so a release
  build skips `lintVital`. `lint` analyzes the `fossDebug` variant of the app, hence the extra
  `:app:lintPlaystoreDebug`.
- **Concurrency:** New pushes cancel previous PR runs; `master` and `v2` runs always finish.
- **Fork-safe:** No secrets required, so fork PRs run identical checks.

## Release (`release.yml`)

Triggered manually (`workflow_dispatch`) on the branch or tag to release. Runs `ci.yml` first, then
builds both flavors in parallel jobs, since R8 takes most of the time and runs once for each:

| Job | Command | Artifact |
|---|---|---|
| `foss` | `:app:assembleFossRelease` | `metadator-foss-apk` |
| `playstore` | `:app:bundlePlaystoreRelease` | `metadator-playstore-bundle` (`.aab`) |

Only the `playstore` job is given `google-services.json`.

Builds pass `--no-build-cache --no-configuration-cache` so stamped metadata (git revision,
Crashlytics mapping ID) always reflects the exact release commit.

### Secrets

| Secret | Value |
|---|---|
| `SIGNING_KEY_STORE_BASE64` | Base64-encoded keystore (`base64 -w0 metadator_keystore.jks`) |
| `SIGNING_STORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | Key alias |
| `SIGNING_KEY_PASSWORD` | Key password |
| `GOOGLE_SERVICES_JSON_BASE64` | Optional; base64-encoded `app/google-services.json` |

Set all secrets via GitHub CLI using `scripts/set-release-secrets.ps1` (validates the password with
`keytool` and reads the alias automatically):

```powershell
./scripts/set-release-secrets.ps1 C:\keys\metadator_keystore.jks 'the password'
# Optional flags: -GoogleServicesJson app\google-services.json, -KeyPassword ..., -PrintOnly
```

- Fails fast if any signing secret is missing, and verifies that the APK and the `.aab` are signed
  (Gradle otherwise succeeds with unsigned outputs).
- Without `GOOGLE_SERVICES_JSON_BASE64`, warns and builds the Play bundle without Firebase.

## Changing a workflow

- Workflow edits are tested by their own PR (Dependabot and scheduled jobs read only the default
  branch).
- Add any new check job to `needs` of the `CI` gate job so it blocks merges.
