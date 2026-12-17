<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
# Releasing SaveKey for Desktop

GitHub Actions builds a release from a version tag and puts it on a **draft** release page. The
release key never goes to GitHub: on your own computer, `tools/release/sign-release.sh` checks the
draft's files, signs their checksum list and uploads the signature to the draft. Then you publish
it. Nothing is published by itself.

The draft has:

| File | For |
|---|---|
| `SaveKey-1.0.0-linux-x86_64.tar.gz`, `SaveKey-1.0.0-linux-aarch64.tar.gz` | Linux, any distribution: unpack and run `install.sh` |
| `SaveKey-1.0.0-x86_64.flatpak`, `SaveKey-1.0.0-aarch64.flatpak` | Linux, as a Flatpak |
| `SaveKey-1.0.0-windows-x86_64.zip` | Windows 10 and 11 |
| `SaveKey-1.0.0-macos-aarch64.zip` | Macs with Apple silicon |
| `SHA256SUMS` | every file's SHA-256 (the signing script adds `SHA256SUMS.asc`) |

They come from the workflows that check every push, run again on the tag: Linux (installed and run
in five distributions, and in the Flatpak sandbox), Windows and macOS (the app's self-test on each)
and the reproducible build. The draft is made only if the Linux package and Flatpak are byte for
byte the ones the two reproducible builds made.

Windows and Mac downloads aren't signed by Microsoft or Apple, so the first start asks: on Windows
**More info › Run anyway**, on a Mac **System Settings › Privacy & Security › Open Anyway**. Apple's
signature needs a paid Apple Developer account, and Microsoft's a code-signing certificate: both
can come later.

## The release key

| Key | Signs | Expires |
|---|---|---|
| **SaveKey for Desktop release key** (OpenPGP, Ed25519), fingerprint `0427 2196 A378 BAEA 4EBC  218B 2333 3944 E135 2D3F`; its public half is `packaging/release-key.asc` | `SHA256SUMS`, so anyone can check that every download comes from you | On 16 December 2028: extend it before then (below) |

SaveKey for Desktop has a key of its own: not SaveKey for Android's, and not the Solo-in-Code
release key of InLines and SeedLock. Only you keep its private half.

## Once: make the release key

Done on 17 December 2026 (the key above). The steps stay here in case a new key is ever needed.

On your own computer. Arch Linux: `sudo pacman -S gnupg github-cli`, then `gh auth login`.

1. **Make it.** gpg asks for a passphrase: a long one, saved in your password manager.

   ```sh
   gpg --quick-gen-key "SaveKey for Desktop releases" ed25519 sign 2y
   ```

   The name is public: everyone who checks a download sees it.

2. **Its fingerprint** is the line of 40 letters and digits that this shows. Below, `FINGERPRINT`
   stands for it.

   ```sh
   gpg --list-keys "SaveKey for Desktop releases"
   ```

3. **Back it up**, outside the SaveKey folder, in two safe places (for example an encrypted USB
   stick and your password manager):

   ```sh
   gpg --armor --export-secret-keys FINGERPRINT > savekey-desktop-release.key.asc
   ```

   Keep `~/.gnupg/openpgp-revocs.d/FINGERPRINT.rev` with it: gpg made it, and if the key is ever
   stolen, publishing it tells everyone to stop trusting the key. If the key is lost, the next
   release needs a new key with a new fingerprint. If it is stolen, someone could sign fake
   downloads. (`.gitignore` leaves out `*.key.asc`, in case a copy lands in the folder.)

4. **Publish its public half:**

   ```sh
   gpg --armor --export-options export-minimal --export FINGERPRINT > release-key.asc
   ```

   With `FINGERPRINT` there, the file holds this one key; without it, gpg exports every public key
   it has. It goes into the repository as `packaging/release-key.asc`, and its fingerprint into the README
   (Checking a download). It's public, so a session can add both, or upload it on the website (in
   the `packaging` folder: **Add file › Upload files**). You can also upload it at
   [keys.openpgp.org/upload](https://keys.openpgp.org/upload).

   Then `sh tools/release/sign-release.sh fingerprint` prints the fingerprint the repository holds:
   it must be yours. Every release's notes show it, and the signing script signs only with that key.
   CI checks that the file holds one key, the one the README shows.

## Each release

1. **Optional trial:** *Actions › Release › Run workflow*, on main or a branch. Everything is built
   and kept as the artifact `savekey-release-trial`; nothing is published.
2. **Set the version** (a session can do steps 2 to 4):

   ```sh
   python3 tools/release/version.py set 1.0.1
   ```

   It sets `savekey.version` in `gradle.properties` and adds the release, dated today, to the Linux
   metainfo (software centres show that list). For 1.0.0 it only dates the release already there.
3. **Write the notes** in `CHANGELOG.md`, under `## 1.0.1`: they are the text of the release page.
4. **Open a pull request,** let the checks pass, and merge.
5. **Tag the merge and push the tag:**

   ```sh
   git checkout main && git pull
   git tag v1.0.1 && git push origin v1.0.1
   ```

6. *Actions › Release* builds everything (about 40 minutes) and makes the draft. It stops at once if
   a version differs from the tag, `CHANGELOG.md` has no notes for it, or
   `packaging/release-key.asc` is missing. If a job failed only because GitHub's Mac never started,
   press **Re-run failed jobs**.
7. **Sign it on your computer:**

   ```sh
   sh tools/release/sign-release.sh 1.0.1
   ```

   It downloads the draft and checks every file against `SHA256SUMS`, signs `SHA256SUMS` (gpg asks
   for the passphrase), checks the signature with the public key in the repository, and uploads
   `SHA256SUMS.asc` to the draft. Its working folder, `release-signing/`, is never committed; delete
   it afterwards.
8. **Publish:** open the draft on the *Releases* page, check it, and press **Publish release**. A
   version with a dash (`1.1.0-beta.1`) is marked as a pre-release.

## Every two years: extend the release key

Before it expires (16 December 2028), on the computer that has it:

```sh
gpg --quick-set-expire 04272196A378BAEA4EBC218B23333944E1352D3F 2y
gpg --armor --export-options export-minimal --export 04272196A378BAEA4EBC218B23333944E1352D3F > release-key.asc
```

The new `release-key.asc` replaces `packaging/release-key.asc` (the fingerprint stays the same);
upload it to keys.openpgp.org again if it is there. Signatures made before keep checking as good.
