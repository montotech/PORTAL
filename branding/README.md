# Branding

`PORTAL_icon.png` is the PORTAL logo (1024×1024, transparent). It's here so forks have a starting point for their own
logo.

The PORTAL name and logo identify the official app from Android Ports. A fork must change both before it's shared: a
different name, and a logo that isn't mistaken for this one (a new shape, not just new colours).

The app icon itself is an Android adaptive icon:
- foreground: `app/src/main/res/mipmap-*/ic_launcher_foreground.png` (the logo at 70% of the canvas, so it fits every
  launcher shape),
- monochrome (Android 13+ themed icons): `app/src/main/res/mipmap-*/ic_launcher_monochrome.png`,
- background: the gradient in `app/src/main/res/drawable/ic_launcher_gradient.xml`.
