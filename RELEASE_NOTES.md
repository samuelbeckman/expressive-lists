# Expressive Lists 1.1.0 · Local-only Android release

This free edition keeps your lists on your device, with manual backup export and import. Saved lists work offline. Trakt movie and TV lookup, Open Library book lookup and new artwork downloads require an internet connection.

- Wider screens get a two-column list overview, a list browser alongside the open list, and two-pane Settings. Phone layouts stay compact.
- Updated group animations, clearer import and export feedback, and refinements to theme and preference controls.
- The launcher now says **Expressive Lists**.

## Update or install

Download **Expressive-Lists-1.1.0-Local.apk** on Android 8.0 or later. Open the APK and allow installation from that source if Android asks. Install it over GitHub 1.0.2 to keep your existing data. A normal update does not require export and import.

- Package: `app.expressivelists` · Version: `1.1.0` · Build: `32`
- SHA-256: `df1044fff59de960c755ae24fe9de7d630ef78f3f4a3f2c5e6497842621a41e7` (also in `SHA256SUMS.txt`)

## Moving between GitHub and Google Play

The [Google Play edition](https://play.google.com/store/apps/details?id=com.expressivelists) uses a different Android package and signer. They can coexist with separate libraries. Neither can update the other, regardless of version code. Within an edition, Android normally rejects updates to an older build.

Use **Settings → Export Data** in the original edition, then **Settings → Import Data** in the destination. A normal Expressive Lists import replaces the destination's current lists and settings, so back it up first. Verify the imported lists and artwork before removing anything. No data is transferred automatically. Automatic Cloud sync is exclusive to the Play edition, subject to rollout and availability.

[Project documentation](https://github.com/samuelbeckman/expressive-lists#readme) · [Privacy policy](https://www.samuelbeckman.com/expressive-lists-privacy)
