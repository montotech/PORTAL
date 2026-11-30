# Privacy

A plain summary of what the PORTAL app sends. The full [Android Ports privacy policy](https://www.androidports.games/privacy) (also linked in Settings › Help) is the one that applies.

PORTAL has no accounts, ads or third-party trackers. This is everything it sends, and where. (The servers are run by
Android Ports on Cloudflare; like any web server they see the IP address of each request.)

## Always (to show the catalog)

- **The catalog and its pictures** are downloaded from `catalog.androidports.games`. Nothing about you is sent beyond
  the request itself.
- **Port releases**: to find a port's APK and see if an update is out, the app asks `api.androidports.games` (or
  GitHub) for that port's GitHub releases, and downloads the APK from GitHub.
- **Downloads** of ports that are hosted elsewhere go through `dl.androidports.games`, which counts downloads per port.

## Only when you do something

- **Submit a Port**: the game name, link, device and notes you type.
- **Compatibility reports and ratings**: what you enter, plus the device it's about. A rating keeps an anonymous id on
  your device so you can change it later.
- **Sharing your log**: only when you share it yourself (Settings › Advanced › Share logs). It contains the device model, Android
  version and what the app did, and goes wherever you send it.

## Anonymous Statistics (on by default, Settings › Advanced)

When a port you installed from its GitHub release turns out to be a given Android app, PORTAL shares that link: the
port, the app's package name, and the release file and version. It helps every copy of PORTAL recognise that port. No
details about you or your device are sent. Turn it off in **Settings › Advanced › Anonymous Statistics**.

## On your device only

Your saved ports, Library, settings, the list of your installed apps (used to find installed ports) and the index of
your game files folder stay on your device. Your game files are never uploaded.
