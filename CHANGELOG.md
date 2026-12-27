<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
# Changelog

What changes in each SaveKey for Desktop release. The newest is at the top; each release page on
GitHub shows its section from here.

## Unreleased

- Removing a database from the list also deletes its backup copy (the version before its last save,
  kept in SaveKey's own folder), as on iPhone, so no hidden copy stays behind that could still open
  with an old master password. The database file itself stays. Copies left by databases removed or
  moved with 1.0.1 or earlier are deleted when SaveKey starts.
- The engine is SaveKey for Android's latest. Website icons now follow the engine's rules, the same
  as on iPhone and Android. One difference: an icon address with a space in it is skipped, as there,
  instead of being tried.
- Import keeps what it used to lose, as on iPhone:
  - Bitwarden bank accounts, driver's licences, passports and any newer item types, with their details as fields.
  - Bitwarden organisation exports, with their collections as groups.
  - Proton Pass's newer CSV: cards, identities and notes, several web addresses, and a vault's whole name.
  - LastPass cards that were kept as notes.
  - Safari's export ZIP, cards included, and CSV files saved as UTF-16.
  - A custom field no longer overwrites the card or the one-time password. A card's PIN exported as a field comes back as the card's PIN.
  - A quote inside a value (`c"pw`) stays a character.
  - Passkeys can't be imported: SaveKey says how many, so they aren't deleted by mistake.
- Export keeps what it used to leave out:
  - An entry with only a one-time password is a login, also in the CSV, and keeps its code.
  - A card's user name, password, web addresses and one-time password are kept as fields.

## 1.0.1

- Logins on two pages, like Google's: an entry can be set to "Username and password on two pages"
  (its editor, Auto-type). Fill then types the username and Enter, and becomes Fill password for
  the next page. After Fill username and Fill password on the same entry, SaveKey offers to set it.
- An entry's own KeePass sequence can be set in its editor (Auto-type › Own sequence).
- More fill, beside Fill: the username or the password alone. Settings › Auto-type can press Enter after
  each (off by default).
- The group and entry lists are a little lighter: group names in Light, entry titles in Medium.
- Drop-down menus in the app's look: the rows' colour and rounded corners.
- The Flatpak opens on GNOME: in 1.0.0 it stopped before its window appeared (Java 27's GTK look
  failed inside the sandbox).

## 1.0.0

The first release of SaveKey for Desktop: the KeePass password manager of SaveKey for iPhone and
Android, on Linux, Windows and Mac. The same database opens on every device.

- KeePass databases (KDBX 3.1 and 4.x): open, edit and create, with a master password, a key file
  or both. The engine is SaveKey for Android's.
- Quick unlock, if you turn it on: your keyring with your password or fingerprint on Linux (in
  the Flatpak too), Windows Hello on Windows, Touch ID or your Mac's password on a Mac.
- Fill: types an entry's user name and password (its KeePass auto-type sequence) into the app you
  were in. Ctrl+Shift+V, or ⌘⇧V on a Mac.
- One-time codes (TOTP, HOTP, Steam), payment cards and secure notes; the password and passphrase
  generator.
- Entry history with restore, attachments, tags, expiry dates, custom fields; duplicate and move
  entries and groups.
- Changes from other devices are merged as KeePassXC does, so databases in synced folders
  (InLines, Syncthing, rclone…) stay whole, conflict copies included. The previous version is
  backed up before each save.
- Import from other password managers (Bitwarden JSON and CSV, Apple Passwords, Chrome, Edge,
  Brave, Firefox, 1Password, LastPass, Proton Pass): into a new database from the start screen, or
  into an open one from its settings.
- Website icons, if you turn them on, fetched over post-quantum TLS.
- Keyboard shortcuts in KeePassXC's style.
- Nine languages: English, German, Spanish, French, Italian, Norwegian (Bokmål and Nynorsk) and
  Portuguese (Brazil and Portugal).

### Linux
- One package for every distribution, x86-64 or ARM64: unpack it and run `install.sh`. Or the
  Flatpak bundle. Both are reproducible: building this version's source gives the same files.

### Windows
- Windows 10 and 11 (x86-64): unpack the zip anywhere and run `SaveKey.exe`.

### Mac
- Macs with Apple silicon. SaveKey isn't signed by Apple yet: the first time, allow it in System
  Settings › Privacy & Security (**Open Anyway**).
