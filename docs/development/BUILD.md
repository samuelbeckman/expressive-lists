# Build Expressive Lists

This repository contains the free local-only Android edition. It has no accounts, billing or cloud sync.

## Requirements

- JDK 21.
- Android SDK Platform 36.
- Set `ANDROID_HOME` to the SDK directory.

## Local review build

To build a local review APK with optional Development lookup, supply your own authorised `TRAKT_DEV_CLIENT_ID` and run:

```sh
EXPRESSIVE_PUBLIC_REVIEW=1 ./gradlew :app:assembleDebug :app:testReleaseUnitTest :app:lintRelease
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Review APKs use a development signing certificate and are for testing.

## Distribution builds

Release builds require:

| Setting | Purpose |
| --- | --- |
| `TRAKT_PRODUCTION_CLIENT_ID` | Approved Trakt Production registration |
| `EXPRESSIVE_PUBLIC_PRIVACY_URL` | Public HTTPS privacy policy |
| `EXPRESSIVE_OPEN_LIBRARY_CONTACT` | Contact email for Open Library requests |
| `EXPRESSIVE_SIGNING_PROPERTIES` | Absolute path to signing properties outside the checkout |

The external signing file contains `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Keep signing material and local configuration outside Git.

```sh
EXPRESSIVE_GITHUB_EDITION=1 ./gradlew :app:assembleRelease
```

The GitHub release APK is written to `app/build/outputs/apk/release/app-release.apk`. Its application ID is `app.expressivelists` and its installed label is **Expressive Lists (GitHub)**. Use the dedicated GitHub release key for published GitHub updates and increase the GitHub version code. An independently signed APK uses a separate update channel.

Without `EXPRESSIVE_GITHUB_EDITION`, the local-only Play configuration keeps `com.expressivelists`. The app uses Android's document picker for JSON backups. The format is shared between the editions and each stores its own library.

## Provider setup

- [Trakt app registration](https://developer.trakt.tv/docs/create-an-app)
- [Trakt API Use Policy](https://developer.trakt.tv/docs/api-use-policy)
- [Open Library API guidance](https://openlibrary.org/developers/api)

Follow the providers' access, attribution and usage requirements when building and distributing your own version. Keep private keys and credentials out of the app and repository.

## Source use

The source is published for inspection. No open-source licence has been granted for the project source. Refer to [NOTICE.md](../../NOTICE.md) for separately licensed third-party components.
