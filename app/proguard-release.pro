# Production R8 rules. The separate instrumented compact variant retains
# its explicit test-APK Kotlin and NativeDeviceClient entrypoints.
# Keep credential exception names for actionable owner-side diagnostics.
-keepnames class androidx.credentials.exceptions.**
