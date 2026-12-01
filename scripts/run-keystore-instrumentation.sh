#!/usr/bin/env bash
set -euo pipefail
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
  if gradle --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest >"$log" 2>&1; then
    cat "$log"
    # Resolve dependencies first. Never retry an instrumentation assertion.
    gradle --offline --no-daemon :app:connectedDebugAndroidTest
    exit 0
  fi
  cat "$log"
  if ! grep -q "Received status code 429" "$log" || [ "$attempt" = 3 ]; then
    exit 1
  fi
  sleep "$((attempt * 20))"
done
exit 1
