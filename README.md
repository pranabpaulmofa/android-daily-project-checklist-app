# android-daily-project-checklist-app

MOFA Work: a simple Android checklist for projects, organised by date.

- **Dashboard:** Weekly (priority), Monthly and Yearly, sorted by each project's date. Projects after this year appear under "Next year onward".
- **Carry over:** unfinished projects move to today and show how many days late they are.
- **Day view:** the checklist for any date.
- **Backup:** export the list to a file, or restore it. Restoring replaces the current list. The file is plain, unencrypted text.
- Entries stay on the phone unless you export them. The app asks for no permissions and has no internet access.

Weeks run Sunday to Saturday (`FIRST_DAY_OF_WEEK` in `Periods.java`). Needs Android 8 or newer.

## Build

Needs JDK 17 or newer, Gradle 8.9 or newer (8.x), and the Android SDK (platform 34). Android Studio also works.

    gradle testReleaseUnitTest    # tests
    gradle assembleRelease        # APK in app/build/outputs/apk/release/

## Signing

The key is not in this repository. To build an update that installs over the existing app, put `mofa-work.keystore` in `app/` and create `signing.properties` in the top folder:

    storeFile=mofa-work.keystore
    storePassword=...
    keyAlias=...
    keyPassword=...

Without that file, the release APK is built unsigned.
