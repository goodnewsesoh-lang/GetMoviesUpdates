# Get Movies Updates

Android app that gathers movie and series updates for posting.

## Get the app
1. Open the **Actions** tab and the latest **Build APK** run with a green tick.
2. Under **Artifacts**, download **GetMoviesUpdates-APK**, unzip it and install `app-release.apk`.

## Repository secrets
- `SIGNING_PASSPHRASE` (required): protects the signing key. Do not change it after the first build.
- `TMDB_API_KEY`: trending and upcoming titles. The key ends up inside the APK.

The first build creates `signing/app.jks.enc`. Keep that file, or updates will not install over the old app.
