# My Lenses
Another repository for the app that tracks your contact lenses, lol. Here's play store link:
<a href='https://play.google.com/store/apps/details?id=com.raffinato.contactlensreminder&pcampaignid=MKT-Other-global-all-co-prtnr-py-PartBadge-Mar2515-1'><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png'/></a>

## Building the Android app

Use JDK 17, Android SDK 37 and the checked-in Gradle wrapper. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` or use `gradlew.bat` on Windows.

The project uses Kotlin DSL. Edit `gradle/libs.versions.toml` for libraries and project plugins. The Firebase BoM manages Firebase SDK versions. The settings plugin and Gradle wrapper keep their own versions.

Only WaveView, AndroidTopSheet and DatePickerTimeline resolve from JitPack. Their AAR and POM checksums are recorded in `gradle/verification-metadata.xml`. When upgrading one, verify the artifact before changing its checksums. WaveView has no tagged release.

### Continuous integration

Android CI runs on PRs and pushes to `2026-update` and `main`. It validates the wrapper, runs the build and tests above, then runs `./gradlew :app:minifyReleaseWithR8` and checks for changed or untracked Room schemas in `app/schemas`. Download the debug APK and reports from the Actions run for seven days. Reports are collected even after a failed test.

New lint warnings fail the build. Fix the issue before updating `app/lint-baseline.xml`. To remove resolved entries, run `./gradlew :app:updateLintBaseline` and review the diff for unexpected additions. Dependabot handles remote version checks separately.

The smoke test opens the new lenses dialog and returns home on API 28 and 37. It runs after pushes to both branches, on PRs changing the test or its workflow, and on manual dispatch. For a local run, use a fresh emulator and run `./gradlew :app:connectedDebugAndroidTest`. The test grants notification permission on Android 13 and above.

### Updates and release preparation

Dependabot checks Gradle (including the catalog and wrapper) and GitHub Actions on Mondays at 09:00 Europe/Rome. Each ecosystem can open up to three version update PRs against `2026-update`. Review the wrapper checksum when upgrading Gradle. Update both target branches in `.github/dependabot.yml` when development moves back to `main`.

Run **Prepare unsigned release** manually in Actions to build an unsigned AAB with its SHA-256 checksum and draft notes. This skips Crashlytics mapping upload. The artifact expires after seven days. Signing and distribution remain manual.

GitHub requires the Dependabot configuration and manually dispatched workflows on the default branch before those features become available.

### Release signing

Debug builds and tests require no signing credentials. Release builds are unsigned unless `app/signing/signing.properties` exists. To sign locally, copy `app/signing.properties.example` to that path and fill in the four values. Use the existing upload keystore for Play updates. Keep the properties file and keystore outside version control.

### Release logging

To enable Loggly for release builds, set `MYLENSES_LOGGLY_TOKEN` in your user-level Gradle properties or environment. Use a client ingestion token only. It will be present in the release APK. With no token, Crashlytics stays enabled and Loggly is skipped. Debug builds use local logging.

# Contributing
If you want to contribute to this project just fork the project, make your modifications and then open a pull request. All should be configured the right way, just let me know if you can't :)
To report an issue send me an email or open a new issue in the "Issues" section here on Github.

# Credits
### Resources
* [Contact Lens Icon](https://thenounproject.com/icon/contact-lens-2469828/), Created by Linseed Studio
* [No Item In Box](https://lottiefiles.com/animations/no-item-in-box-gyikLmxSKa), Creted by Shreyam Maity
* [Business People And Charts](https://lottiefiles.com/animations/business-people-and-charts-NNwRnYI6Rb), Created by Baked Media
* [Hi Wink](https://lottiefiles.com/animations/hi-wink-E5hTqcTp2k), Created By Vaishak Shetty K
  
# Other Infos
Here is the "official" website I made for the app that needs to be updated:
* https://mylenses.app

If you want offer me a coffee: http://paypal.me/SimoneRaffaelli *wink*

  
