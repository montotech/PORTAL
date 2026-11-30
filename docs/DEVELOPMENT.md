# Developing PORTAL

Everything you need to build, fork or contribute to PORTAL. To just use the app, see the [README](../README.md).

## Building

Requirements: Android Studio (current stable) with JDK 17, Android SDK 35.

1. Clone the repo and open the folder in Android Studio (**File › Open**). Let Gradle sync.
2. Run the `app` configuration on a device or emulator.
3. Tests (no device needed): `./gradlew :core:test`

A debug build works with no setup. The first launch downloads the catalog from `catalog.androidports.games`; after
that it also works offline.

Release builds are signed with the key described in `keystore.properties` at the project root. Copy
`keystore.properties.example` to `keystore.properties` and fill it in (that file and `*.jks` keys are git-ignored).
Without it, release builds fall back to the debug key, which is fine for testing but must never be used for a build you
share.

## Project layout

- `core/`: plain Kotlin, no Android. Catalog models and download (`CatalogRepository`), search and filters, and the
  game files matching (recipes, fingerprints). Unit tests live here.
- `app/`: the Android app (Jetpack Compose). Screens are in `app/src/main/kotlin/games/androidports/app/ui`.
- `baselineprofile/`: generates the startup profile shipped with release builds.

## Services the app talks to

The official app uses these servers run by Android Ports:

- `catalog.androidports.games`: the catalog (ports, devices, compatibility reports) and its pictures, read-only.
- `api.androidports.games`: optional writes (submitting a port, compatibility reports, ratings, anonymous
  statistics) and a GitHub release lookup that avoids GitHub's hourly limit.

Both are set in `app/build.gradle.kts` (`CATALOG_URL`, `API_URL`). See [PRIVACY.md](PRIVACY.md) for what the app sends.

## Forks

Forks are welcome under the GPL-3.0. To keep people from confusing a fork with the official app, a fork must:

1. **Use its own name and logo.** "PORTAL" and the PORTAL logo identify the official app. You'll find the logo in
   [`branding/`](../branding/) as a starting point to change into your own.
2. **Change the application ID** (`applicationId` in `app/build.gradle.kts`, currently `games.portallauncher.app`), so
   your build installs alongside the official one instead of clashing with it.
3. **Sign with your own key.**

Forks may keep using the public catalog. Please keep submissions and reports to real use, since they go into the Android
Ports database. If you change what the app sends, point `API_URL` at your own server.

## Contributing

Bug reports, ideas and pull requests are welcome: see [CONTRIBUTING.md](../.github/CONTRIBUTING.md). For a security issue,
please email **contact@androidports.games** instead of opening a public issue (see [SECURITY.md](../.github/SECURITY.md)).
