#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Run by .github/workflows/linux.yml in clean containers of several distributions (with the
# libraries from install.sh's hint installed): unpacks the universal package, installs it, checks
# that nothing is missing and that the app's self-test passes, then uninstalls it.
set -eu
cd /work
tar xzf SaveKey-linux-*.tar.gz -C /tmp
cd /tmp/SaveKey-linux-*/
. /etc/os-release && echo "== $PRETTY_NAME"

export HOME=/tmp/home && mkdir -p "$HOME"
out=$(sh install.sh)
echo "$out"
if echo "$out" | grep -q "missing"; then echo "FAIL: libraries are missing"; exit 1; fi

"$HOME/.local/bin/savekey" --version
"$HOME/.local/bin/savekey" --self-test

d="$HOME/.local/share/applications/io.github.soloincode.SaveKey.desktop"
exe=$(sed -n 's/^Exec="\([^"]*\)".*/\1/p' "$d")
[ -x "$exe" ] || { echo "FAIL: the menu entry does not start an installed program ($exe)"; exit 1; }
[ -f "$HOME/.local/share/icons/hicolor/scalable/apps/io.github.soloincode.SaveKey.svg" ]
# Quick unlock's polkit action ships in the app folder.
grep -q 'action id="io.github.soloincode.SaveKey.unlock"' "$HOME/.local/lib/savekey/lib/app/io.github.soloincode.SaveKey.policy"

sh install.sh --remove
if [ -e "$HOME/.local/lib/savekey" ] || [ -e "$HOME/.local/bin/savekey" ] || [ -e "$d" ]; then
    echo "FAIL: --remove left files behind"; exit 1
fi
echo "== OK"
