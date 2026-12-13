<p align="center"><img src="docs/icon.png" width="128" alt="Vpnify app icon"></p>

<h1 align="center">Vpnify</h1>

<p align="center"><a href="https://ctmhod.github.io/Vpnify/">Download the latest APK</a></p>

Vpnify is a small Android app that does one thing: a VLESS or VMess VPN. Paste a server link, tap Connect.

## Install

Get the latest signed APK from the [download page](https://ctmhod.github.io/Vpnify/) or from [Releases](https://github.com/ctmhod/Vpnify/releases). Android 10 or newer.

Each release has a single file, `Vpnify-vX.Y.Z.apk`, plus a copy under the fixed name `Vpnify.apk` so the download page can always link to the newest one. This build is for 64-bit ARM phones (`arm64-v8a`), which is every Android phone made in the last several years.

## Features

- **One screen**: the server you are using, one big Connect button, and a test ping while connected.
- **Your servers**: a list of saved servers, with a pencil on the card and on each row to edit without leaving the list.
- **Add a server**: scan a QR code with the camera, or paste a `vless://` or `vmess://` link.
- **Share a server**: a large QR code, the Android share sheet, or copy the link.
- **Stays connected**: the VPN interface is kept across a network change and re-pointed instead of rebuilt, with a 1400 MTU so packets are not dropped on mobile data.
- **Untrusted servers**: the certificate a server presents is read and pinned, so a link whose name does not match the certificate still connects.
- **Updates inside the app**: check for a new version and install it from Settings.
- **Plain design**: white, one blue accent, big type. Light, dark, or follow the system.
- **No permissions on launch**: the VPN permission is asked when you tap Connect, and the battery exemption after it. The notification permission is never requested.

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
