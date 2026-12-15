#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Installs SaveKey for the current user, on any Linux distribution:
#
#   sh install.sh             into ~/.local (the app, its menu entry and its icon)
#   sh install.sh --remove    uninstall (your databases and settings are kept)
#   PREFIX=/opt/savekey-root sudo -E sh install.sh    somewhere else, for example for every user
#
# SaveKey brings its own Java runtime. From the system it needs only the X11, font and OpenGL
# libraries that every desktop has; this script tells you the command that installs any that are
# missing on your distribution.
set -eu
cd "$(dirname "$0")"
P="${PREFIX:-$HOME/.local}"
ID_APP=io.github.soloincode.SaveKey
APP="$P/lib/savekey"
# Quick unlock's system prompt: polkit reads actions only from this folder.
POLICY="/usr/share/polkit-1/actions/$ID_APP.policy"

remove_files() {
    rm -rf "$APP"
    rm -f "$P/bin/savekey" \
          "$P/share/applications/$ID_APP.desktop" \
          "$P/share/metainfo/$ID_APP.metainfo.xml" \
          "$P/share/icons/hicolor/scalable/apps/$ID_APP.svg"
}

# Browser integration: SaveKey's manifests go, and KeePassXC's, if SaveKey kept them aside, come back.
remove_browsers() {
    cfg="${XDG_CONFIG_HOME:-$HOME/.config}"
    kept="$cfg/savekey/browser/kept-aside"
    for pair in "firefox:$HOME/.mozilla/native-messaging-hosts" "librewolf:$HOME/.librewolf/native-messaging-hosts" \
        "google-chrome:$cfg/google-chrome/NativeMessagingHosts" "chromium:$cfg/chromium/NativeMessagingHosts" \
        "brave:$cfg/BraveSoftware/Brave-Browser/NativeMessagingHosts" "microsoft-edge:$cfg/microsoft-edge/NativeMessagingHosts" \
        "vivaldi:$cfg/vivaldi/NativeMessagingHosts"; do
        f="${pair#*:}/org.keepassxc.keepassxc_browser.json"
        if [ -f "$f" ] && grep -q "SaveKey: fills passwords" "$f"; then
            if [ -f "$kept/${pair%%:*}.json" ]; then mv "$kept/${pair%%:*}.json" "$f"; else rm -f "$f"; fi
        fi
    done
    rm -rf "$cfg/savekey/browser"
}

if [ "${1:-}" = "--remove" ]; then
    remove_files
    remove_browsers
    echo "SaveKey removed from $P. Your databases and settings are kept."
    if [ -f "$POLICY" ]; then
        if [ -w "$(dirname "$POLICY")" ]; then rm -f "$POLICY"
        else echo "Quick unlock's system prompt is still installed; remove it with:  sudo rm $POLICY"; fi
    fi
    exit 0
fi

remove_files
mkdir -p "$P/lib" "$P/bin"
cp -a app "$APP"
ln -s "../lib/savekey/bin/SaveKey" "$P/bin/savekey"
install -Dm644 "share/metainfo/$ID_APP.metainfo.xml" "$P/share/metainfo/$ID_APP.metainfo.xml"
install -Dm644 "share/icons/hicolor/scalable/apps/$ID_APP.svg" "$P/share/icons/hicolor/scalable/apps/$ID_APP.svg"
mkdir -p "$P/share/applications"
# The menu entry starts the app by its full path, so it works even if ~/.local/bin is not in PATH.
sed "s|^Exec=savekey |Exec=\"$APP/bin/SaveKey\" |" "share/applications/$ID_APP.desktop" \
    > "$P/share/applications/$ID_APP.desktop"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database -q "$P/share/applications" || true
command -v gtk-update-icon-cache >/dev/null 2>&1 && gtk-update-icon-cache -q -t "$P/share/icons/hicolor" || true
echo "Installed SaveKey: $P/bin/savekey (also in your applications menu)"

# Quick unlock (optional) needs SaveKey's polkit action, which only an administrator can install.
if [ -f "$APP/lib/app/$ID_APP.policy" ] && [ -d "$(dirname "$POLICY")" ] && [ "$(cat "$APP/lib/app/$ID_APP.policy")" != "$(cat "$POLICY" 2>/dev/null)" ]; then
    if [ -w "$(dirname "$POLICY")" ]; then
        install -m644 "$APP/lib/app/$ID_APP.policy" "$POLICY"
        echo "Installed quick unlock's system prompt: $POLICY"
    else
        echo
        echo "For quick unlock (optional), install SaveKey's system prompt once:"
        echo "  sudo install -Dm644 '$APP/lib/app/$ID_APP.policy' $POLICY"
    fi
fi

# Libraries the app needs from the system.
. /etc/os-release 2>/dev/null || true
family="${ID:-} ${ID_LIKE:-}"
deps_hint() {
    case "$family" in
        *arch*|*manjaro*|*endeavouros*)
            echo "  sudo pacman -S --needed libx11 libxext libxi libxrender libxtst freetype2 harfbuzz fontconfig libglvnd" ;;
        *debian*|*ubuntu*)
            echo "  sudo apt install libx11-6 libxext6 libxi6 libxrender1 libxtst6 libfreetype6 libharfbuzz0b libfontconfig1 libgl1 libegl1" ;;
        *fedora*|*rhel*|*centos*)
            echo "  sudo dnf install libX11 libXext libXi libXrender libXtst freetype harfbuzz fontconfig libglvnd-glx libglvnd-egl" ;;
        *suse*)
            echo "  sudo zypper install libX11-6 libXext6 libXi6 libXrender1 libXtst6 libfreetype6 libharfbuzz0 fontconfig libglvnd" ;;
        *alpine*)
            echo "  SaveKey needs glibc; on Alpine use the Flatpak (SaveKey-$(uname -m).flatpak)." ;;
        *)
            echo "  Install libX11, libXext, libXi, libXrender, libXtst, FreeType, HarfBuzz, Fontconfig, libGL"
            echo "  and libEGL with your package manager, or use the Flatpak (SaveKey-$(uname -m).flatpak)." ;;
    esac
}
# (The runtime finds its own libraries in its folders, so ldd looks there too.)
missing=$(for lib in "$APP"/lib/app/libskiko-*.so "$APP/lib/runtime/lib/libawt_xawt.so" "$APP/lib/runtime/lib/libfontmanager.so"; do
    [ -e "$lib" ] || continue
    LD_LIBRARY_PATH="$APP/lib/runtime/lib:$APP/lib/runtime/lib/server" ldd "$lib" 2>/dev/null | grep 'not found' || true
done | sed 's/^[[:space:]]*//; s/ =>.*//' | sort -u)
if [ -n "$missing" ] || ! "$APP/bin/SaveKey" --version >/dev/null 2>&1; then
    echo
    echo "SaveKey needs libraries that are missing on this computer:"
    [ -n "$missing" ] && echo "$missing" | sed 's/^/  /'
    echo "Install them with:"
    deps_hint
fi
