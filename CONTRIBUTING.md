# Contributing to PORTAL

Thanks for helping. A few things make it easier:

## Reporting a bug

Open an issue with the **Bug report** form. The most useful thing you can attach is the app's log: in PORTAL go to
**Settings › Advanced › Share logs** right after the problem happens. It lists the device, Android version and what the
app was doing, and nothing personal.

Something wrong with a port itself (a broken link, wrong details, a port that's missing)? That's the catalog, not the
app: use **Submit a Port** in the app or [androidports.games](https://www.androidports.games).

## Pull requests

- Keep each pull request to one change, and say what it fixes or adds and how you tested it (device, Android version).
- The app is controller-first: anything new has to work with a D-pad and A/B, not just touch. Try it with a
  controller, and with Potato Mode on.
- Code is Kotlin and Jetpack Compose. Follow the style around you; comments explain *why*, in plain language.
- Run `./gradlew :core:test` before sending. The build check on each pull request runs it too.
- New screens and features should keep working offline (from the cached catalog).

By sending a pull request you agree that your contribution is licensed under the GPL-3.0, like the rest of PORTAL.
