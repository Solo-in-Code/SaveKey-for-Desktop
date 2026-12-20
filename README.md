# SaveKey for Desktop

A KeePass (KDBX) password manager for Linux, Windows and macOS. It joins
[SaveKey for iPhone](https://github.com/Solo-in-Code/SaveKey-for-Iphone) and
[SaveKey for Android](https://github.com/Solo-in-Code/SaveKey-for-Android), and opens the same
database on every device; [InLines](https://github.com/Solo-in-Code/InLines) can keep that database
in step between your own devices.

Releases go on the [Releases page](https://github.com/Solo-in-Code/SaveKey-for-Desktop/releases), from
1.0.0 on: see [Install](#install). Every push also makes [test builds](#test-builds-from-github).
[FEATURES.md](https://github.com/Solo-in-Code/SaveKey-for-Iphone/blob/main/FEATURES.md) shows what each
SaveKey app has, with SaveKey for iPhone as the reference.

- **Engine:** the KeePass engine of SaveKey for Android (`core/`, plain Kotlin), copied unchanged.
- **App:** Kotlin and Compose for Desktop, with its own Java runtime inside.
- **Linux:** a universal package for every distribution, like InLines.

## Install

Each release on the [Releases page](https://github.com/Solo-in-Code/SaveKey-for-Desktop/releases) has a
download for every system:

- **Linux,** any distribution: `SaveKey-<version>-linux-x86_64.tar.gz` (or `-aarch64` for ARM64).
  Unpack it and run `install.sh`, as below for test builds:

  ```sh
  tar xzf SaveKey-*-linux-x86_64.tar.gz && cd SaveKey-linux-x86_64 && sh install.sh
  ```

  Or the Flatpak: `flatpak install --user SaveKey-<version>-x86_64.flatpak` (see [Flatpak](#flatpak)).
- **Windows 10 and 11:** unpack `SaveKey-<version>-windows-x86_64.zip` anywhere and run `SaveKey.exe`
  in its `SaveKey` folder. SaveKey isn't signed by Microsoft yet: the first time, if Windows says it
  protected your PC, choose **More info › Run anyway**.
- **Mac** with Apple silicon: unzip `SaveKey-<version>-macos-aarch64.zip` and move SaveKey to
  Applications. SaveKey isn't signed by Apple yet, so the first time macOS won't open it: open
  **System Settings › Privacy & Security**, press **Open Anyway** next to SaveKey, and confirm.

### Checking a download

`SHA256SUMS` lists every file's SHA-256, and `SHA256SUMS.asc` is its signature with SaveKey for
Desktop's release key, made on the maintainer's own computer ([RELEASING.md](RELEASING.md)). The key
is [`packaging/release-key.asc`](packaging/release-key.asc), "SaveKey for Desktop releases",
fingerprint `0427 2196 A378 BAEA 4EBC  218B 2333 3944 E135 2D3F` (each release's notes show it too). With GnuPG:

```sh
gpg --import release-key.asc
gpg --verify SHA256SUMS.asc SHA256SUMS     # Good signature from "SaveKey for Desktop releases"
sha256sum -c --ignore-missing SHA256SUMS   # each file you downloaded: OK
```

On Windows, `Get-FileHash SaveKey-<version>-windows-x86_64.zip` in PowerShell shows the SHA-256 to
compare with its line in `SHA256SUMS`; on a Mac, `shasum -a 256 SaveKey-<version>-macos-aarch64.zip`.
The Linux package and Flatpak are also reproducible: building the release's source gives the same
files, byte for byte (see [Build it yourself](#build-it-yourself)).

## Test builds from GitHub

Every push builds the Linux app on GitHub (Actions › **Linux**). Download
**`savekey-linux-x86_64`** (or **`savekey-linux-aarch64`**), then:

```sh
tar xzf SaveKey-linux-x86_64.tar.gz && cd SaveKey-linux-x86_64 && sh install.sh
```

It installs into `~/.local`, with an entry in your applications menu; `sh install.sh --remove`
uninstalls it (your databases and settings are kept). The package brings its own Java runtime, so
it runs on any x86-64 or ARM64 distribution with glibc. From the system it needs only the X11, font
and OpenGL libraries that every desktop has; if one is missing, `install.sh` prints the command for
your distribution. Every build is installed and run in clean Arch, Debian, Ubuntu, Fedora and
openSUSE systems before it counts.

### Windows and macOS

Every push also builds a test version for Windows and for Macs with Apple silicon (Actions ›
**Windows and macOS**), checked by the app's self-test on that system. They aren't installers and
aren't signed yet, so the system warns before the first start:

- **Windows:** download **`savekey-windows-x86_64`**, unzip it and run `SaveKey.exe`. If Windows
  says it protected your PC: **More info › Run anyway**.
- **macOS:** download **`savekey-macos-aarch64`**, unzip it twice (GitHub zips the zip) to get
  `SaveKey.app`, then in Terminal `xattr -dr com.apple.quarantine SaveKey.app` once, and open it.

### Flatpak

The same app, from the same package, as a Flatpak bundle: **`SaveKey-x86_64.flatpak`** (or
**`SaveKey-aarch64.flatpak`**) in the same download. It uses the Freedesktop runtime from Flathub,
which `flatpak` offers to install with it:

```sh
flatpak install --user SaveKey-x86_64.flatpak
```

The sandbox lets SaveKey reach only what its features need: the home folder (databases and key
files), the network (website icons, off by default),
the keyring and polkit (quick unlock), X11 and Wayland (the window and auto-type). Quick unlock's
polkit action has to be installed on the computer once, as with the package: SaveKey shows the
`sudo` command. The bundle is reproducible too (`tools/flatpak/build.sh`); Flathub can come later.

Quick unlock (optional) keeps a database's master key (never the password) with the system, and
asks the system who you are before using it:

- **Linux:** in your keyring (GNOME Keyring or KWallet, through `secret-tool`), asking for your
  system password, or fingerprint, through polkit. polkit reads SaveKey's small policy file only
  from `/usr/share/polkit-1/actions`, so `install.sh` prints the one `sudo` command that copies it
  there (and installs it itself when run as root).
- **Windows:** encrypted for your Windows account (DPAPI), asking for Windows Hello (face,
  fingerprint or PIN), through the Windows PowerShell every Windows 10 and 11 has.
- **macOS:** in your login keychain (`security`), asking for Touch ID or your Mac's password
  (LocalAuthentication, through `osascript`).

## Auto-type

The Fill button (or Ctrl+Shift+V, ⌘⇧V on a Mac) types an entry's KeePass sequence, by default
user name, Tab, password, Enter, into the window used before SaveKey. Each entry's editor says how
(Auto-type):

- **Username and password on one page:** the sequence above (or the group's own).
- **On two pages,** like Google's login: Fill types the user name and Enter, then becomes **Fill
  password** for the next page. After Fill username and Fill password on the same entry, SaveKey
  offers to remember this.
- **Own sequence:** a KeePass sequence, which KeePass and KeePassXC follow too.

**More fill** beside Fill types the user name or the password alone; Settings › Auto-type can press Enter
after each (off by default). How each system types:

- **Linux, Wayland:** through the desktop's Remote Desktop portal; GNOME and KDE ask once.
- **Linux, X11:** through the X server's XTEST extension.
- **Windows:** with `SendInput`, characters as Unicode, so any keyboard layout works.
- **macOS:** with SaveKey's own small helper (`tools/macos/savekey-type.swift`, built into the app),
  characters as Unicode. SaveKey steps aside as ⌘H does, so the app you were in comes back, and
  stops if another app comes to the front. It needs SaveKey allowed in System Settings › Privacy &
  Security: under System & App Protection Override from macOS 27.3 (the whole Mac, or chosen apps
  such as Safari), under Accessibility before.

## Build it yourself

You need JDK 21 to run Gradle. The package bundles the JDK named in
[`tools/jdk-version.txt`](tools/jdk-version.txt) (Eclipse Temurin); point `SAVEKEY_RUNTIME_JDK` at it.

```sh
./gradlew check                                   # build and run the tests
./gradlew :app:run                                # start the app
SAVEKEY_RUNTIME_JDK=/path/to/jdk-27 ./gradlew :app:createDistributable
sh tools/linux/package.sh                         # dist/SaveKey-linux-<arch>.tar.gz
```

The package is reproducible: the same source and the same JDK give the same archive, byte for
byte. GitHub checks it on every push (Actions › **Reproducible build**). Dependencies are checked
against [`gradle/verification-metadata.xml`](gradle/verification-metadata.xml); after changing
one, run `./gradlew --write-verification-metadata sha256 help check`.

## Languages

English, German, Spanish, French, Italian, Norwegian (Bokmål, Nynorsk) and Portuguese (Brazil,
Portugal), with the iPhone app's words: see [tools/localization](tools/localization/README.md).

## The KeePass engine

`core/` is SaveKey for Android's engine (KDBX 3.1 and 4.x, AES-256 and ChaCha20, Argon2 and
AES-KDF, merging, one-time codes, the password generator), copied from the commit in
[`tools/core-sync/UPSTREAM`](tools/core-sync/UPSTREAM). It is never edited here: changes go into
the Android repo first, where its tests and the iPhone ↔ Android check run, and then
`sh tools/core-sync/sync.sh <commit>` copies them, together with Android's translation tables
(`tools/localization/from-android/`). CI fails if either differs from that commit.

## Licence

SaveKey for Desktop is free software under the GNU Affero General Public License, version 3 or
later ([LICENSE](LICENSE)). The SaveKey logo is not covered by that licence: all rights reserved
(see [branding/README.md](branding/README.md)).

Entry and group icons are [Material Symbols](https://github.com/google/material-design-icons)
(Apache License 2.0, see [`third_party/material-symbols/`](third_party/material-symbols/)), the same
ones SaveKey for Android uses, matched one by one to the iPhone app's icons.
