# My Lenses
Another repository for the app that tracks your contact lenses, lol. Here's play store link:
<a href='https://play.google.com/store/apps/details?id=com.raffinato.contactlensreminder&pcampaignid=MKT-Other-global-all-co-prtnr-py-PartBadge-Mar2515-1'><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png'/></a>

## Building the Android app

Use JDK 17, Android SDK 37 and the checked-in Gradle wrapper. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` or use `gradlew.bat` on Windows.

Run the `debug` variant from Android Studio to install **My Lenses Debug** (`sr.app.mylenses`) alongside the Play Store app (`com.raffinato.contactlensreminder`). The two apps have separate data and permissions. Both IDs have matching Android clients in `app/google-services.json`.

The project uses Kotlin DSL. Edit `gradle/libs.versions.toml` for libraries and project plugins. The Firebase BoM manages Firebase SDK versions. The settings plugin and Gradle wrapper keep their own versions.

App dependencies resolve from Google Maven and Maven Central. Keep dependency verification in `gradle/verification-metadata.xml` enabled when updating the catalog.

### Continuous integration

Open feature and fix PRs against `develop`. For a release, open a PR from `develop` to `main`. Android CI runs on PRs targeting either branch and on manual dispatch. Direct pushes and merges do not trigger a separate build.

CI validates the wrapper, runs the build and tests above, then runs `./gradlew :app:bundleRelease -x :app:uploadCrashlyticsMappingFileRelease`. This includes R8 and release lint checks. CI checks the integrity of the unsigned AAB and flags changed or untracked Room schemas in `app/schemas`. Only upload mappings for builds that are distributed. Download the debug APK and reports from the Actions run for seven days. Reports are collected even after a failed test.

New lint warnings fail the build. Fix the issue before updating `app/lint-baseline.xml`. To remove resolved entries, run `./gradlew :app:updateLintBaseline` and review the diff for unexpected additions. Dependabot handles remote version checks separately.

Device tests run on API 28 and 37 on manual dispatch and on PRs to `develop` or `main` touching device tests, persistence, translation sync, reminders, Compose UI, app entry points, value resources or the app build script. See [the workflow](.github/workflows/android-smoke.yml) for the full path list. Run `./gradlew :app:connectedDebugAndroidTest` on a fresh emulator. On API 33+, CI first runs an isolated test with notification permission revoked. The regular suite grants permission. The persistence tests use isolated databases and preferences.

### Screen state

Home, lens editing, stocks, charts and reminder settings each have a screen-scoped ViewModel. The single activity hosts a Compose UI. Navigation 3 manages tabs and modal sheets. Screens collect StateFlow with `collectAsStateWithLifecycle()` and each entry owns its ViewModel store. Room holds committed lens and stock data. The editor and stock sheet use SavedStateHandle for drafts, so recreating a screen keeps edits and explicitly closing it discards them. Adding a pair consumes two lenses once. Editing and deactivating a pair check the original ID. The editor rejects new future dates and preserves existing opening days when travel moves the local date back. An empty stock field disables Save and Reset explicitly writes zero.

Lens lifetimes are fixed at 7, 14, 31, 60, 120, 180 and 365 days. The legacy `quarterly` key denotes four months (120 days). Only today or past opening dates can be selected. The countdown reaches zero on the expiry date. An add draft records the latest pair ID so that Room can reject a replay after a previous commit.

The charts include wear overlapping any of the last 90 local dates, including today. A lens worn until its expiration day counts as on time, regardless of the hour. The UI test exercises recreation with different dates and durations for each eye on a fresh test installation.

### Upgrade smoke test

Use a dedicated emulator with synthetic data. Build the previous and candidate APKs with the same application ID and signing key. Keep the candidate version code at least as high as the previous one.

1. Install the previous APK. Add two pairs with different opening days and durations for each eye. Record the current pair, history and remaining stock. Change the theme, motion preferences and reminder time.
2. Run `adb install -r candidate.apk` without clearing storage. Reopen the app and compare the saved values, the per-eye countdowns and the charts. Check both light and dark themes.
3. Edit the right eye, put the app in the background and run `adb shell am kill sr.app.mylenses` for debug or `adb shell am kill com.raffinato.contactlensreminder` for release. Return from Recents, check the draft and cancel it. Verify the saved pair and stock are unchanged.
4. On API 33 or later, verify that declining notification permission still allows access to Home and that reminder settings remain accessible.

### Translation sync

At startup, check for updates if the last successful sync was at least seven days ago, the clock moved backwards past that timestamp, or an installed dictionary needs repair. An update push bypasses the weekly check. Older manifest revisions cannot replace a verified newer translation. Only a complete successful sync removes obsolete language metadata, retaining the cached files. Sync runs silently and the UI loads new translations on the next process start.

| Event | Policy |
| --- | --- |
| No connection | WorkManager waits for connectivity. |
| Timeout, temporary I/O error, HTTP 408, 429 or 5xx | Up to four attempts per work request with exponential backoff starting at 30 seconds (30, 60, 120 seconds). |
| Other HTTP errors, invalid manifest or invalid translations | Reject the response and keep the last valid file. No retry for this error alone. |
| Partial failure | Keep completed files. On retry, skip verified versions. |
| Cancellation | Propagate cancellation. Leave incomplete versions pending and preserve the previous success timestamp. |
| Missing or corrupt cache | Read bundled translations and fetch a replacement even if Room has the same version. |
| Changed URL, unchanged revision | Keep the cached file readable. Leave the URL empty and `sync_date` unset in Room until the replacement is verified. |
| Repeated push | Coalesce pending pushes with KEEP. A push after a fetch starts can request a follow-up without interrupting the active fetch. |

Each dictionary is a JSON object of strings. The app validates it and writes the labels and server revision together using AtomicFile. A newer cached revision survives both manifest omissions and interrupted Room updates. Missing keys fall back to the bundled locale and then bundled English. Room's `sync_date` stores the installed server version (`last_updated`), so the device clock does not affect version comparisons. A legacy timestamp that differs from the server version causes one refresh. DataStore records the device time only after the entire sync succeeds.

### Lens reminders

Open the gear on the home screen to select a daily local time (default 09:00). DataStore persists the time. Android may defer the inexact alarm to save battery. If storage fails during reconciliation, a separate inexact retry is scheduled after 15 minutes. A successful refresh cancels the general retry. A failed Silence write has its own retry keyed to the original pair and expiration. If reading the time fails, tap the retry button in Settings.

| Event | Behavior |
| --- | --- |
| Same expiration date | One notification for both eyes. |
| Different dates | Each lens starts its own daily reminders on its expiration date. |
| Already expired when added | Use the next available local slot. Never replay a backlog. |
| Silence | Mute the lens or both lenses in the displayed notification. Leave the pair, history and stock unchanged. |
| Edit | Reset silence only for an eye whose expiration date changed. At most one reminder per eye per local day. |
| Replace or end a pair | Remove obsolete notifications and reject actions from the old pair. |
| Reboot, update, clock or time zone change, app resume | Reconcile the current pair, remove legacy alarms and arm one new wake-up. A delayed slot can be delivered later on the same day. |
| Delivery after midnight | Allow up to one hour from the previous scheduled time, only for eyes already due at that time. Count the notification against the actual delivery day. |
| Daylight saving | Keep wall time. Move through a spring gap and use the earlier offset in an autumn overlap. |
| Notifications disabled | Cancel reminders and check again on permission changes or when the app resumes. |

The receiver handles system events and app-owned pending intents. Room reserves the delivery day before posting the notification. A definite rejection releases the reservation. If the process stops after the reservation or delivery is uncertain, that day's alert may be missed. Recovery keeps the reservation to avoid duplicates and schedules the next day. Translation sync runs silently.

### Data upgrades and recovery

Room 101 introduced the stock and duration state. Room 103 keeps the lens, pair and resource tables. It uses one `lens_state` row for available lenses and the last duration for each eye. Adding a pair consumes two lenses, down to zero. Editing and deactivating a pair leave stock unchanged. Room commits each operation in one transaction.

| Starting point | Upgrade |
| --- | --- |
| New install | Create schema 103 with zero stock and unset durations. |
| Exported v1 | Verify the schema identity, then follow 1 → 100 → 101 → 102 → 103. The exported 1 and 100 schemas have identical tables. |
| v100 | Create the state table and continue to 103. |
| v101 | Add calendar dates, silence flags and last reminder days to the lens table. Existing rows start unmuted. Preserve the start day as displayed in the device time zone at upgrade because old records carry no original zone. |
| v102 | Preserve the closing day visible at upgrade. Subsequent closures record the local day alongside the original instant. |
| Other schemas | Stop opening the database. Preserve it for recovery. |

On first open, Room imports the old stock count. The active pair (or most recent historical pair) supplies both durations because earlier builds could save the left duration for both eyes. If there are no pairs, use the stored defaults. The state row prevents a restart from overwriting newer values. Preferences DataStore migrates only `lastUpdateCheckKey`. Each store removes only its own legacy keys after writing its data.

For a release rollback, ship a corrective build that still reads schema 103 and the `sync`, `reminders` and `ui` DataStores. Older builds can erase Room data on downgrade and cannot read the migrated settings. Check the actual release history before publishing, especially if any production build used another schema identity.

### Updates and release preparation

Before merging a version bump into `develop`, compare `versionCode` in `app/build.gradle.kts` with the highest code already uploaded to Play Console, including test tracks. Use a higher code for the new release. Run the upgrade smoke test above with the previous release before rolling out to production.

Dependabot checks Gradle (including the catalog and wrapper) and GitHub Actions on Mondays at 09:00 Europe/Rome. Each ecosystem can open up to three version update PRs against `develop`. Review the wrapper checksum when upgrading Gradle.

Run **Prepare unsigned release** manually in Actions to build an unsigned AAB with its SHA-256 checksum and draft notes. This skips Crashlytics mapping upload. The artifact expires after seven days. Signing and distribution remain manual.

GitHub requires the Dependabot configuration and manually dispatched workflows on the default branch before those features become available.

### Release signing

For Google Play, follow the [one-time setup and release guide](docs/google-play.md). The manual workflow signs a single internal build and promotes that version in two separate steps. Merging a PR never publishes a release.

Debug builds and tests require no signing credentials. Release builds are unsigned unless `app/signing/signing.properties` exists. To sign locally, copy `app/signing.properties.example` to that path and fill in the four values. Use the existing upload keystore for Play updates. Keep the properties file and keystore outside version control.

### Release logging

To enable Loggly for release builds, set `MYLENSES_LOGGLY_TOKEN` in your user-level Gradle properties or environment. Use a client ingestion token only. It will be present in the release APK. With no token, Crashlytics stays enabled and Loggly is skipped. Debug builds use local logging.

# Contributing
If you want to contribute to this project just fork the project, make your modifications and then open a pull request. All should be configured the right way, just let me know if you can't :)
To report an issue send me an email or open a new issue in the "Issues" section here on Github.

# Credits
### Resources
* [Contact Lens Icon](https://thenounproject.com/icon/contact-lens-2469828/), Created by Linseed Studio
* [DM Sans](app/src/main/assets/licenses/DM-Sans-OFL.txt), SIL Open Font License 1.1

# Other Infos
Here is the "official" website I made for the app that needs to be updated:
* https://mylenses.app

If you want offer me a coffee: http://paypal.me/SimoneRaffaelli *wink*
