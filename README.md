# android-daily-project-checklist-app

MOFA Work: a simple Android checklist for projects, organised by date.

- **Dashboard:** Weekly (priority), Monthly and Yearly, sorted by each project's date. Projects after this year appear under "Next year onward".
- **Carry over:** unfinished projects move to today and show how many days late they are.
- **Day view:** the checklist for any date.
- **Projects:** a flow chart for each project, showing what was done, where it stands now and what comes next. Steps can run side by side. Finishing the current step moves the project on to the next one.
- **Backup:** export everything to a file, or restore it. Restoring replaces the current data. The file is plain, unencrypted text.
- **Linked steps:** a project step can be sent to a day's checklist. Finishing it in either place finishes it in both.
- **Updates:** dated notes on each step keep a history of what happened.
- **Urgent entries, search, morning reminder and a weekly backup reminder.**
- Slide left or right to move between Dashboard, Day and Projects.
- Entries stay on the phone unless you export them. The only permissions are for the reminder; there is no internet access.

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
