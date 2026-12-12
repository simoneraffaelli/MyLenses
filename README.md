# My Lenses
Another repository for the app that tracks your contact lenses, lol. Here's play store link:
<a href='https://play.google.com/store/apps/details?id=com.raffinato.contactlensreminder&pcampaignid=MKT-Other-global-all-co-prtnr-py-PartBadge-Mar2515-1'><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/images/generic/en_badge_web_generic.png'/></a>

## Building the Android app

Use JDK 17, Android SDK 37 and the checked-in Gradle wrapper. Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` or use `gradlew.bat` on Windows.

The project uses Kotlin DSL. Edit `gradle/libs.versions.toml` for libraries and project plugins. The Firebase BoM manages Firebase SDK versions. The settings plugin and Gradle wrapper keep their own versions.

Only WaveView, AndroidTopSheet and DatePickerTimeline resolve from JitPack. Their AAR and POM checksums are recorded in `gradle/verification-metadata.xml`. When upgrading one, verify the artifact before changing its checksums. WaveView has no tagged release.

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

  