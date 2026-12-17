<p align="center"><img src="docs/icon.png" width="128" alt="Vpnify app icon"></p>

<h1 align="center">Vpnify</h1>

<p align="center"><a href="https://ctmhod.github.io/Vpnify/">Download the latest APK</a></p>

Vpnify is a small Android app that does one thing: a VLESS or VMess VPN. Paste a server link, tap Connect.

## Screenshots

| Main | Servers | Add a server |
| --- | --- | --- |
| <img src="docs/screenshots/01-main.png" width="240" alt="The main screen: the server in use, the Connect button and the ping"> | <img src="docs/screenshots/02-servers.png" width="240" alt="The saved servers sheet"> | <img src="docs/screenshots/03-add-server.png" width="240" alt="Add a server: scan a QR code or paste a link"> |
| **Paste a link** | **Settings** | |
| <img src="docs/screenshots/04-paste.png" width="240" alt="Pasting a vless:// or vmess:// link"> | <img src="docs/screenshots/05-settings.png" width="240" alt="Settings: connect automatically, DNS server and theme, with the About rows under them"> | |

## Install

Get the latest signed APK from the [download page](https://ctmhod.github.io/Vpnify/) or from [Releases](https://github.com/ctmhod/Vpnify/releases). Android 10 or newer.

Each release has a single file, `Vpnify.apk`, so the download page can always link to the newest one. That one file carries the native libraries for 64-bit ARM, 32-bit ARM and x86_64 phones (`arm64-v8a`, `armeabi-v7a`, `x86_64`), so it installs on any of them.

## Features

- **One screen**: the server you are using, one big Connect button, and a test ping while connected.
- **Your servers**: a list of saved servers, with a pencil on the card and on each row to edit without leaving the list.
- **Add a server**: scan a QR code with the camera, or paste a `vless://` or `vmess://` link.
- **Share a server**: a large QR code, the Android share sheet, or copy the link.
- **Routify's engine, unchanged**: one warm connection to the server with multiplexing, so a download does not stop the page you open next, and a 1500-byte tunnel that carries IPv4 only and leaves QUIC alone.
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
