# Shopping List for Nextcloud — Android

**The official Android app** for the [Shopping List server app](https://github.com/otherworld-dev/Shopping-List)
for Nextcloud — from the team that builds the server. A fast, shared, offline-first shopping list that
syncs through your own Nextcloud server: no third-party cloud, no accounts, no trackers.

- 🌐 **Website** — <https://shoppinglist.otherworld.dev>
- ▶️ **Google Play** — <https://play.google.com/store/apps/details?id=dev.otherworld.shoppinglist>
- 🤖 **F-Droid** — <https://f-droid.org/packages/dev.otherworld.shoppinglist/>

> An independent app made by Otherworld, and the **official** client for the Shopping List server app.
> Not affiliated with or endorsed by Nextcloud GmbH; "Nextcloud" is a trademark of its owner.

## Features

- Shared lists that update live from your Nextcloud
- Items grouped into colour-coded shop areas (aisles)
- Smart input — parses quantities, picks the area, merges duplicates
- Paste a whole list (bullets, checkboxes, `2x`, `[ 10 ]`, ticked `[x]` lines all understood); copy it back out as text
- Scan a written or printed list with the camera, check it, and add it to a new or existing list (read by your own Nextcloud, when it has an AI set up that can). Items that are crossed out may still be imported, so remove any you don't want before adding
- Move items between lists; load your language's keyword pack for auto-sorting
- Works offline; syncs when you're back online
- Drag to reorder; share with Nextcloud users, groups, or a public link

## Requirements

- Android 8.0+ (minSdk 26)
- A Nextcloud server (v30–35) with the [Shopping List server app](https://apps.nextcloud.com/apps/shopping_list) installed

## Install

As the official app, it's available through:

- **[Google Play](https://play.google.com/store/apps/details?id=dev.otherworld.shoppinglist)** — the easiest way to install and stay updated (a small price supports development; the app is equally free to build from source)
- **[F-Droid](https://f-droid.org/packages/dev.otherworld.shoppinglist/)** — free, built from this source by F-Droid

Each store signs the app with its own key, so Android will not update a copy installed from one
with a build from the other. The same applies to the 0.2.0 APK from the
[Releases](https://github.com/otherworld-dev/Shopping-List-Android/releases) page and to a build of
your own. To change over, upload any lists marked "On this phone" to your account first as they are
removed with the app, then uninstall it and install it again from the store you want to use.

More at **<https://shoppinglist.otherworld.dev>**.

## Build

```sh
./gradlew assembleRelease
```

Release signing is read from a `keystore.properties` file at the repo root (git-ignored); without it,
the release build is produced unsigned (as F-Droid builds it).

## Translations

The app is translated on [Crowdin](https://crowdin.com/project/shopping-list-for-nextcloud), in the
same project as the Nextcloud app, so translators can cover both in one place. See the server app's
[TRANSLATING.md](https://github.com/otherworld-dev/Shopping-List/blob/dev/TRANSLATING.md) for how it
works. Anything not yet translated shows in English, and on Android 13 or later you can pick the
app's language in the system settings, separately from the phone's.

Crowdin only watches the server app's repo, so it translates a copy of this app's
`app/src/main/res/values/strings.xml` kept there under `android/`.
`scripts/sync-translations.sh push` copies the English text across after it changes, and
`scripts/sync-translations.sh pull` brings the translations back before a release (see
[RELEASING.md](RELEASING.md)).

## Privacy

The app collects nothing. Your data lives only on your device and the Nextcloud server you choose.
See the [privacy policy](https://shoppinglist.otherworld.dev/privacy.html).

## License

Copyright © 2026 Otherworld Dev Ltd.

Licensed under the **GNU Affero General Public License v3.0 or later** (AGPL-3.0-or-later).
See [LICENSE](LICENSE) for the full text.
