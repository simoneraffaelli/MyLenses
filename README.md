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

Device tests run on API 28 and 37 on manual dispatch and on PRs to `develop` or `main` touching device tests, persistence, curiosity sync, reminders, Compose UI, app entry points, value resources or the app build script. See [the workflow](.github/workflows/android-smoke.yml) for the full path list. Run `./gradlew :app:connectedDebugAndroidTest` on a fresh emulator. On API 33+, CI first runs an isolated test with notification permission revoked. The regular suite grants permission. The persistence tests use isolated databases and preferences.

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

### Languages

The app follows the device language preferences. English is the default. The other
languages are Italian, Russian, Polish, Spanish, French, Dutch, German, Ukrainian,
Portuguese, Hindi, Hungarian, Czech and Greek. Keep the locale filters in
`app/build.gradle.kts` in sync with the resource directories. The bundle includes
these languages together so a language change works offline. Delivery to Italy
is a separate choice and prices stay in euros.

### Home curiosities

Native Android resources supply all UI labels and two offline facts (cur-4, cur-6) before the first sync. On foreground entry the app schedules unique network-constrained work when the last successful check is at least 24 hours old, the clock moved backwards or the local copy needs repair. GET `https://api.mylenses.app/v2/content/curiosities` carries no market, credentials, device information or App Check header and follows no redirects. Store access remains separate.

A 200 response contains a complete multilingual snapshot, schema 2, increasing integer revision and ETag `"cur-v2-<revision>"`. The client accepts up to 100 unique IDs, 320 UTF-16 units per translation and 1536 KiB decompressed. Only an explicit disabled snapshot can be empty. A matching 304 updates the check time. DataStore commits the body and revision together. Repair omits If-None-Match. Invalid or stale responses never replace a good snapshot. Transient errors receive at most four attempts with exponential backoff. Separate foreground requests pause for one hour after failure.

The dashboard publishes Italian, English and a map of optional translations for
the other twelve supported languages. The device language determines which text
appears. A missing translation uses English even if a bundled translation exists.
The complete snapshot works offline and a language switch needs no new request.
A cached schema 1 publication stays usable on upgrade with local translations for
unchanged original facts. The first v2 request omits the old validator and can
enrich the same revision if the IDs, order and both source texts still match.
An empty publication stays empty.

Compose observes updates without restarting the process. Changing language keeps the same IDs and artwork. Already queued workers retain their class and unique name. No translation manifest, Firebase messaging subscription or language downloads are needed. Check an offline upgrade from builds 108/109, then go online, publish, withdraw, restore with a higher revision and verify the store still requires its own access checks.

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

The receiver handles system events and app-owned pending intents. Room reserves the delivery day before posting the notification. A definite rejection releases the reservation. If the process stops after the reservation or delivery is uncertain, that day's alert may be missed. Recovery keeps the reservation to avoid duplicates and schedules the next day.

### Data upgrades and recovery

Room 101 introduced the stock and duration state. Room 104 keeps the lens, pair and stock state tables. It uses one `lens_state` row for available lenses and the last duration for each eye. Adding a pair consumes two lenses, down to zero. Editing and deactivating a pair leave stock unchanged. Room commits each operation in one transaction.

| Starting point | Upgrade |
| --- | --- |
| New install | Create schema 104 with zero stock and unset durations. |
| Exported v1 | Verify the schema identity, then follow 1 → 100 → 101 → 102 → 103 → 104. The exported 1 and 100 schemas have identical tables. |
| v100 | Create the state table and continue to 104. |
| v101 | Add calendar dates, silence flags and last reminder days to the lens table. Existing rows start unmuted. Preserve the start day as displayed in the device time zone at upgrade because old records carry no original zone. |
| v102 | Preserve the closing day visible at upgrade. Subsequent closures record the local day alongside the original instant. |
| v103 | Drop only the obsolete resources table. |
| Other schemas | Stop opening the database. Preserve it for recovery. |

On first open, Room imports the old stock count. The active pair (or most recent historical pair) supplies both durations because earlier builds could save the left duration for both eyes. If there are no pairs, use the stored defaults. The state row prevents a restart from overwriting newer values. The old dictionary cache and sync timestamp are retired on upgrade.

For a release rollback, ship a corrective build that still reads schema 104 and the `curiosities`, `reminders` and `ui` DataStores. Older builds can erase Room data on downgrade and cannot read the migrated settings. Check the actual release history before publishing, especially if any production build used another schema identity.

### Updates and release preparation

Before merging a version bump into `develop`, compare `versionCode` in `app/build.gradle.kts` with the highest code already uploaded to Play Console, including test tracks. Use a higher code for the new release. Run the upgrade smoke test above with the previous release before rolling out to production.

Dependabot checks Gradle (including the catalog and wrapper) and GitHub Actions on Mondays at 09:00 Europe/Rome. Each ecosystem can open up to three version update PRs against `develop`. Review the wrapper checksum when upgrading Gradle.

Run **Prepare unsigned release** manually in Actions to build an unsigned AAB with its SHA-256 checksum and draft notes. This skips Crashlytics mapping upload. The artifact expires after seven days. Signing and distribution remain manual.

GitHub requires the Dependabot configuration and manually dispatched workflows on the default branch before those features become available.

### Release signing

For Google Play, follow the [one-time setup and release guide](docs/google-play.md). The manual workflow signs a single internal build and promotes that version in two separate steps. Merging a PR never publishes a release.

Debug builds and tests require no signing credentials. Release builds are unsigned unless `app/signing/signing.properties` exists. To sign locally, copy `app/signing.properties.example` to that path and fill in the four values. Use the existing upload keystore for Play updates. Keep the properties file and keystore outside version control.

### Release logging

For local release builds set `MYLENSES_LOGGLY_TOKEN` in your user-level Gradle properties or environment. For Google Play use the [play-build environment secret](docs/google-play.md#github). Use a dedicated Loggly customer token for ingestion only. It will be present in the release APK.

Release builds with a token forward predefined Timber warnings and errors to Loggly. Reports contain an event code, app and device details and, when available, the exception type and source locations. Avoid logging user data, URLs and response bodies. Crashlytics remains enabled in release even without a Loggly token. Debug builds log locally.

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
