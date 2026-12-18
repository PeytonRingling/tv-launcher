#!/usr/bin/env bash
# Makes TV Launcher the Home screen on a (Hisense) Google TV.
#   TV=192.168.x.x ./set-default-launcher.sh                  # soft: set as home activity only
#   TV=192.168.x.x ./set-default-launcher.sh --restore-buttons  # enable Google TV Home and reselect TV Launcher
#   TV=192.168.x.x ./set-default-launcher.sh --disable-stock  # also disable Google TV's launcher (most reliable on Hisense)
#     Note: with Google TV's launcher disabled, most remote app buttons (YouTube, Prime, sometimes Netflix) stop working.
#     See docs/REMOTE_KEYS.md.
# Undo with ./restore-stock-launcher.sh
cd "$(dirname "$0")"; . ./_common.sh
case "${1:-}" in
  ""|--disable-stock|--restore-buttons) ;;
  *) echo "Usage: $0 [--restore-buttons|--disable-stock]" >&2; exit 2 ;;
esac
ME=com.peyton.tvlauncher/.MainActivity
installed com.peyton.tvlauncher || { echo "Install the TV Launcher APK first."; exit 1; }
echo "Current home: $(sh_ cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1)" | tee -a launcher-backup.txt
if [ "$1" = "--restore-buttons" ]; then
  stock=com.google.android.apps.tv.launcherx
  installed "$stock" || { echo "Google TV Home is missing on this TV."; exit 1; }
  sh_ pm enable --user 0 "$stock"
  sh_ pm list packages -e --user 0 "$stock" | grep -qx "package:$stock" || {
    echo "Could not enable Google TV Home."; exit 1;
  }
fi
sh_ cmd package set-home-activity "$ME"
if [ "$1" = "--restore-buttons" ] || [ "$1" = "--disable-stock" ]; then
  home=$(sh_ cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1)
  case "$home" in
    com.peyton.tvlauncher/*) ;;
    *) echo "Could not verify TV Launcher as Home. No Google packages were disabled." >&2; exit 1 ;;
  esac
fi
if [ "$1" = "--restore-buttons" ]; then
  echo "TV Launcher is Home. Test the branded buttons on the remote."
  exit 0
fi
if [ "$1" = "--disable-stock" ]; then
  # Order matters: our launcher must already be installed and set, or the TV has no home screen.
  sh_ pm disable-user --user 0 com.google.android.apps.tv.launcherx
  sh_ pm disable-user --user 0 com.google.android.tungsten.setupwraith   # otherwise it re-grabs HOME on Google TV
fi
sh_ input keyevent KEYCODE_HOME
echo "Press Home on the remote. If a 'Select a Home app' prompt appears pick TV Launcher → Always."
