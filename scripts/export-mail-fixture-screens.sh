#!/usr/bin/env bash
# Called only after instrumentation on a fresh CI emulator; these fixed cache
# paths are written by OrbitMailboxActionsTest from synthetic fixtures only.
set -euo pipefail
out=app/build/synthetic-mail-screens
mkdir -p "$out"
for name in inbox reader compose agenda calendar; do
  file="orbit-synthetic-${name}.png"
  adb pull "/data/local/tmp/$file" "$out/$file"
  test "$(od -An -t x1 -N 8 "$out/$file" | tr -d ' \n')" = "89504e470d0a1a0a"
done
echo "Synthetic Android mail UI screenshots verified."
