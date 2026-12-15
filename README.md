# SaveKey for Desktop

A KeePass (KDBX) password manager for Linux, Windows and macOS. It joins
[SaveKey for iPhone](https://github.com/Solo-in-Code/SaveKey-for-Iphone) and
[SaveKey for Android](https://github.com/Solo-in-Code/SaveKey-for-Android), and opens the same
database on every device; [InLines](https://github.com/Solo-in-Code/InLines) can keep that database
in step between your own devices.

Work in progress: nothing is released yet. [FEATURES.md](https://github.com/Solo-in-Code/SaveKey-for-Iphone/blob/main/FEATURES.md) shows what each SaveKey app
has, with SaveKey for iPhone as the reference.

- **Engine:** the KeePass engine of SaveKey for Android (`core/`, plain Kotlin), copied unchanged.
- **App:** Kotlin and Compose for Desktop, with its own Java runtime inside.
- **Linux:** a universal package for every distribution, like InLines.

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

The sandbox lets SaveKey reach only what its features need: the home folder (databases, key files,
and the browsers' manifests for browser integration), the network (website icons, off by default),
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
user name, Tab, password, Enter, into the window used before SaveKey:

- **Linux, Wayland:** through the desktop's Remote Desktop portal; GNOME and KDE ask once.
- **Linux, X11:** through the X server's XTEST extension.
- **Windows:** with `SendInput`, characters as Unicode, so any keyboard layout works.
- **macOS:** through System Events; macOS asks once for the Accessibility permission.

## Browser integration

Off by default (Settings › Browser integration). Turned on, SaveKey fills passwords in Firefox,
Chrome, Chromium, Brave, Edge and Vivaldi through the
[KeePassXC-Browser](https://keepassxc.org/download/#browser) extension, while SaveKey is open. The
extension only knows how to reach KeePassXC, so SaveKey speaks KeePassXC's protocol with its own
code (NaCl boxes: X25519 from Java, XSalsa20 and Poly1305 written here), and registers itself
under KeePassXC's name in each browser on the computer. If KeePassXC was registered there, its
registration is kept aside and put back when you turn browser integration off; the two can't
serve the browsers at the same time.

Each browser asks once, in SaveKey, before it can use a database. The permission is kept in the
database the way KeePassXC keeps it, so a database connected with KeePassXC works here too, and
Database settings › Browser connections lists the browsers and removes them. Nothing goes over the
network: the browser starts SaveKey's relay (`SaveKey --browser-proxy`), which talks to the open
app through a socket only your user can open.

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
