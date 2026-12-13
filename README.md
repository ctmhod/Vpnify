<p align="center"><img src="docs/icon.png" width="128" alt="Vpnify app icon"></p>

<h1 align="center">Vpnify</h1>

<p align="center"><a href="https://github.com/ctmhod/Vpnify/releases/latest">Download the latest APK</a></p>

<p align="center"><img src="docs/screenshot-settings.png" width="300" alt="Vpnify settings screen"></p>

Vpnify is a small Android app that does one thing: a VLESS or VMess VPN. Paste a server link, tap Connect.

## Features

- **One screen**: the server you are using, one big Connect button, and a test ping at the bottom.
- **Your servers**: a list of saved servers, with a pencil on each row to edit it without leaving the list.
- **Add a server**: scan a QR code with the camera, or paste a `vless://` or `vmess://` link.
- **Share a server**: a large QR code, the Android share sheet, or copy the link.
- **Test ping**: measures how long your server takes to answer, in milliseconds.
- **DNS field**: the resolver used inside the tunnel, editable, IPv4 or IPv6.
- **Stays connected**: the VPN interface is kept alive across a network change and re-pointed instead of rebuilt, with a 1400 MTU so packets are not dropped on mobile data.
- **Updates inside the app**: check for a new version and install it from Settings.
- **Plain design**: white, one blue accent, big type. Light, dark, or follow the system.
- **No permissions on launch**: the VPN permission is asked when you tap Connect, and the battery exemption after it. The notification permission is never requested.

## Download

Get the latest signed APK from the [Releases](https://github.com/ctmhod/Vpnify/releases) page, or from the [download page](https://ctmhod.github.io/Vpnify/).

This app is built for 64-bit ARM phones only (`arm64-v8a`), which is every Android phone made in the last several years. Each release has a single file, `Vpnify-vX.Y.Z.apk`, and a copy under the fixed name `Vpnify.apk` so the download page can always link to the newest one. Android 10 or newer is required.

## Build

The Xray-core binary and the tun2socks library are built from source and are not stored in this repository. Everything else builds with the Android Gradle plugin:

```
./gradlew :app:assembleRelease
```

The VPN engine, the link parser and the tunnel code are the same code used in [Routify](https://github.com/ctmhod/Routify), unchanged.

## Privacy

Vpnify keeps no record of the sites you visit. Your traffic goes to the server you chose, and whoever runs that server can see it, the same way any internet provider can. Connect only to a server you own or one run by someone you trust.

## Contact

- Issues: [github.com/ctmhod/Vpnify/issues](https://github.com/ctmhod/Vpnify/issues)
- Telegram: [@ctmhod](https://t.me/ctmhod)
