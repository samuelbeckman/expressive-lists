# Expressive Lists

A free Android app for organising books, movies, TV shows, recipes, places and your own collections. Lists, notes, ratings and settings stay on your device. This edition has no accounts, purchases, or cloud sync. Searches and artwork downloads use Trakt for movies and television and Open Library for books.

Keep or move your lists with a local JSON backup, or import lists from Listy. Export a backup before switching between builds signed with different certificates.

## Build from source

Install JDK 21 and Android SDK Platform 36. Set `ANDROID_HOME` to the SDK directory. To build a local review APK with optional Development lookup, inject your own authorized `TRAKT_DEV_CLIENT_ID` and run:

```sh
EXPRESSIVE_PUBLIC_REVIEW=1 ./gradlew :app:assembleDebug :app:testReleaseUnitTest :app:lintRelease
```

Release builds require an approved `TRAKT_PRODUCTION_CLIENT_ID`, an HTTPS `EXPRESSIVE_PUBLIC_PRIVACY_URL`, a contact email as `EXPRESSIVE_OPEN_LIBRARY_CONTACT`, and `EXPRESSIVE_SIGNING_PROPERTIES` pointing to a protected external file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Review APKs signed with the development key are for testing.

## Credits

Expressive Lists uses Trakt but is not endorsed or certified by Trakt. Book data and covers are accessed through Open Library and the Internet Archive. Artwork remains the property of its respective rights holders. See [third-party notices](NOTICE.md).

For provider setup, see the [Trakt app registration guide](https://developer.trakt.tv/docs/create-an-app), [Trakt API Use Policy](https://developer.trakt.tv/docs/api-use-policy), and [Open Library API guidance](https://openlibrary.org/developers/api). Keep your local configuration and signing material outside Git. The published [privacy policy](https://www.samuelbeckman.com/expressive-lists-privacy) describes the public build's network requests.

## Licensing

The project source is published for inspection. No open-source licence has been granted for the project source. See the third-party notices for separately licensed components.
