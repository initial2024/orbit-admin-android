#!/usr/bin/env bash
set -euo pipefail
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
args=()
if [[ -n "${ORBIT_INSTRUMENTATION_CLASS:-}" ]]; then
  args+=("-Pandroid.testInstrumentationRunnerArguments.class=$ORBIT_INSTRUMENTATION_CLASS")
fi
# Resolve both APK and UTP runtime dependencies. Offline assembly alone does
# not populate the UTP configurations. Do not retry any executed test failure.
for attempt in 1 2 3; do
  set +e
  gradle --no-daemon --no-configuration-cache :app:connectedDebugAndroidTest "${args[@]}" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  set -e
  if [ "$status" -eq 0 ]; then exit 0; fi
  if [ "$attempt" = 3 ] || ! grep -Eqi 'Received status code 429|HTTP 429' "$log" ||
     grep -Eqi 'Starting [0-9]+ tests|Tests on .* failed|There were failing tests|FAILED TESTS|INSTRUMENTATION_STATUS_CODE|> Task :app:connectedDebugAndroidTest FAILED' "$log"; then
    exit "$status"
  fi
  sleep "$((attempt * 20))"
done
exit 1
