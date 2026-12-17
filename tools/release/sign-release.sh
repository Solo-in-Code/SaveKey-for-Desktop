#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Signs a release on the owner's own computer, so the release key is never on GitHub
# (RELEASING.md). After the Release workflow made the draft for vVERSION:
#
#   sh tools/release/sign-release.sh 1.0.0
#
#   1. downloads the draft's files and checks each one against the draft's SHA256SUMS;
#   2. signs SHA256SUMS with SaveKey for Desktop's release key (gpg asks for its passphrase), and
#      checks the signature with the public key in packaging/release-key.asc only, as anyone
#      downloading SaveKey will;
#   3. uploads SHA256SUMS.asc to the draft.
#
# Then check the draft on GitHub and press Publish.
#
#   sh tools/release/sign-release.sh fingerprint
#
# prints the fingerprint of the key in packaging/release-key.asc.
#
# Needs gh (signed in: gh auth login) and gpg with the release key.
# Arch Linux: sudo pacman -S github-cli gnupg
set -eu
cd "$(dirname "$0")/../.."

REPO=Solo-in-Code/SaveKey-for-Desktop
public_key="$PWD/packaging/release-key.asc"

die() { echo "$*" >&2; exit 1; }

command -v gpg >/dev/null 2>&1 || die "Install GnuPG (Arch Linux: sudo pacman -S gnupg)."
[ -s "$public_key" ] || die "packaging/release-key.asc isn't there yet: make the release key first (RELEASING.md, Once)."
# The fingerprint of the one key in that file (the first fpr line is the primary key's).
fingerprint=$(gpg --show-keys --with-colons "$public_key" |
    awk -F: '$1 == "pub" { keys++ } $1 == "fpr" && !fpr { fpr = $10 } END { if (keys != 1) exit 1; print fpr }') ||
    die "packaging/release-key.asc must hold exactly one public key."

if [ "${1:-}" = fingerprint ]; then
    echo "$fingerprint"
    exit 0
fi

[ $# -eq 1 ] || die "Usage: sh tools/release/sign-release.sh VERSION   (for example 1.0.0)"
version=${1#v}
tag="v$version"
command -v gh >/dev/null 2>&1 || die "Install GitHub's gh and sign in (Arch Linux: sudo pacman -S github-cli, then gh auth login)."
gpg --list-secret-keys "$fingerprint" >/dev/null 2>&1 ||
    die "This computer's GnuPG doesn't have the release key $fingerprint (the one in packaging/release-key.asc)."
if command -v sha256sum >/dev/null 2>&1; then sha() { sha256sum "$@"; }; else sha() { shasum -a 256 "$@"; }; fi

draft=$(gh release view "$tag" --repo "$REPO" --json isDraft --jq .isDraft) ||
    die "There's no release $tag on GitHub: has the Release workflow finished?"
[ "$draft" = true ] || die "$tag is published already: this script signs drafts only."

work="$PWD/release-signing/$tag"
[ ! -e "$work" ] || die "$work is there already, from an earlier try: delete it first (rm -r release-signing/$tag)."
mkdir -p "$work"
echo "1. Downloading the draft $tag ..."
gh release download "$tag" --repo "$REPO" --dir "$work"
cd "$work"
[ -s SHA256SUMS ] || die "The draft has no SHA256SUMS."
rm -f SHA256SUMS.asc # from an earlier signing of this draft: signed again below
for f in *; do
    [ "$f" = SHA256SUMS ] && continue
    awk -v f="$f" '$2 == f { found = 1 } END { exit !found }' SHA256SUMS ||
        die "$f is on the draft but not in its SHA256SUMS: stop here."
done
sha -c SHA256SUMS || die "A download doesn't match the draft's SHA256SUMS: stop here."

echo
echo "2. Signing SHA256SUMS with the release key $fingerprint (gpg asks for its passphrase) ..."
gpg --local-user "$fingerprint" --armor --detach-sign --output SHA256SUMS.asc SHA256SUMS
# Checked with nothing but the public key in the repository, in a keyring of its own.
keyring=$(mktemp -d)
trap 'gpgconf --homedir "$keyring" --kill all >/dev/null 2>&1 || true; rm -rf "$keyring"' EXIT
gpg --homedir "$keyring" --quiet --import "$public_key" 2>/dev/null
status=$(gpg --homedir "$keyring" --status-fd 1 --verify SHA256SUMS.asc SHA256SUMS 2>/dev/null) ||
    die "The new signature doesn't check out: nothing uploaded."
# VALIDSIG gives the signing key's fingerprint, and last the primary key's.
echo "$status" | awk -v fpr="$fingerprint" '$2 == "VALIDSIG" && ($3 == fpr || $NF == fpr) { ok = 1 } END { exit !ok }' ||
    die "SHA256SUMS.asc isn't signed by $fingerprint: nothing uploaded."
echo "   Good signature by $fingerprint."

echo
echo "3. Uploading SHA256SUMS.asc to the draft ..."
gh release upload "$tag" --repo "$REPO" --clobber SHA256SUMS.asc
echo
echo "Done. Check the draft at https://github.com/$REPO/releases and press Publish."
