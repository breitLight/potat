# Potat

A remote for Apple TV on Android, built around the phone's own surfaces: resizable home screen widgets,
Quick Settings tiles, icon shortcuts and lock screen controls. It talks to the Apple TV directly over the
home network. No account, no ads, no tracking and no cloud service.

This repository holds the source of each released version. Development happens elsewhere, so the history
here has one commit per release.

Independent app, not made, endorsed or sponsored by Apple.

## Based on Apple TV Remote

Potat is a changed version of [Apple TV Remote](https://github.com/jrs8205/Apple-tv-remote) by jrs8205, which
provides the pairing, the protocol and the remote screen. Changed since December 2026: new name and design,
widgets, tiles, shortcuts, app launcher, shared links, voice commands, now playing, color looks and icons.
The LG television feature was removed. Protocol knowledge for now playing comes from
[pyatv](https://github.com/postlund/pyatv) (MIT).

## Building

`./gradlew :app:assembleRelease` with JDK 21 and Android SDK 37. The result is unsigned; to sign it, add a
`keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
Needs Android 14 or newer on the phone.

`./gradlew :app:testDebugUnitTest` runs the unit tests, against a simulated TV.

## Privacy

See [PRIVACY.md](PRIVACY.md).

## License

GPL-3.0, like the original. See [LICENSE](LICENSE).
