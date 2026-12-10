# Orbit Mail for Android

**Current engineering entry point (2026-12-10):** [Engineering handoff](docs/ENGINEERING_HANDOFF.md) · [0.9.43 integrated Draft PR #27](https://github.com/initial2024/orbit-admin-android/pull/27). Older milestones below are historical, not the current release status.

Public Android mail client for the existing [Orbit Mail service](https://inbox.kango99w.de/).

**Status: v0.9.1-dev is a Compose-native test client; not a production release.** Production has an earlier signed-device reader, but native password/TOTP enrollment and new sanitized HTML-only mail support remain pending [backend PR #620](https://github.com/initial2024/kango99w-temp-mail/pull/620).

## v0.9.1-dev native account/login and readable mail milestone

- The initial Inbox/Mailboxes experience is Kotlin/Jetpack Compose; no automatic WebView account sign-in. A native HTTPS password/TOTP request uses a non-exportable Keystore P-256 key to receive a **revocable, account-owned, read-only** mail grant. Password and 2FA remain in transient app state; the device stores only grant ID/expiry and its private signing key.
- Signed native HTTPS reads can list the account's ordinary mailboxes, sender/subject and message detail, across app restarts without website cookies; device revocation returns to the native login form. Android 35 instrumentation covers real Keystore signing, persisted grants and negative cases.
- Native message detail supports bounded plain text or **sanitized HTML-only text**; the backend strips remote images/scripts/styles/unsafe link attributes before display. High-confidence verification codes can be copied from native Compose.
- Existing user-grant scope is `account_mail_read`. **Native mailbox creation, HTML attachments, transfers, admin APIs, cross-device sync and background push are not completed**. These require separately reviewed scopes, quota/Turnstile enforcement, encryption and user-data protections; never silently treat a read-only grant as write/admin permission.
- **Production caveat:** the native login endpoint and HTML-only extension are currently in Draft Worker PR #620 and are not live. Do not claim account password/TOTP native enrollment, emails or device persistence have passed real-account phone end-to-end acceptance until the protected Worker release and a device test succeed.
- The ZIP is a preview bundle containing the debug APK, checksum and installation notes. CI debug signing is not a stable distribution identity; reinstalling may clear local grants.

### Historical implementation notes (v0.8.1 and earlier)

The sections below describe previous versions and are not the current authentication architecture.

## Orbit Mail v0.8.1-dev: revocable native device-mail API (experimental)

- App-side P-256 private key is generated in **Android Keystore**. A user-triggered pairing flow sends an SPKI public key and proof-of-possession signature to the first-party website; the website checks its existing account session and verifies password/TOTP step-up through the **separate, disabled-by-default** Worker API in [site Draft PR #616](https://github.com/initial2024/kango99w-temp-mail/pull/616).
- When a device is truly paired and server API is enabled, native Android HTTPS GET sends signed timestamp+nonce headers, **without website cookies**. Compose renders account-owned mailbox list, sender/subject list and bounded plain-text detail. Reopening the app can operate without creating a hidden public-mail WebView.
- Site-only fallback stays explicit for pairing/login, anonymous or protected mailbox, HTML/attachments, file transfer and administrator actions. Ordinary device pairing does not confer admin privileges.
- **Not production-ready:** Worker/D1 migration 0076 is not released; API flag OFF, GitHub CI is not proof of real-phone login persistence. Server grants expire after 30 days and can be revoked from the website. Clearing only local Keystore credentials does not revoke server records; account security center should revoke lost devices.
- Debug APK signing is ephemeral in CI; do not uninstall a previous build without backing up local state. Native mail API and device binding still need real-device end-to-end checks.


### v0.8.1 security and navigation validation

- First-party WebView is no longer automatically instantiated on ordinary native Inbox/Mailbox tab selection. It is created only following a user-selected website login or site-only operation; a device-bound signed native session can render without it.
- Website mailbox snapshots cannot overwrite data obtained from a bound native device. Mailbox rows always route through the same native selector; account-owned mailbox creation is explicitly website-only until safe signed mutation endpoints exist.
- Native requests use a generation counter: a response started before a device swap, mailbox switch, local lock or Activity destruction cannot re-populate sensitive screens. A failure never leaves stale mail visible.
- Android Keystore ECDSA DER signatures are converted to raw P1363 and tested using actual JVM-generated P-256 signatures, including negative malformed-encoding tests.
- Native enrollment and account-only mail read are feature-gated behind the still-disabled site Draft PR #616. These tests do **not** demonstrate production deployment, guaranteed 2FA persistence, native file/admin APIs or working background FCM.

### GitHub direct APK publication

The [Preview release workflow](.github/workflows/android-preview-release.yml) tests/builds a debug APK and checksum, then publishes a **GitHub prerelease APK asset** under an immutable commit-tagged URL. On the named feature branch only, a workflow-file change marked `[publish-debug]` triggers a test prerelease; on `main` a manual `workflow_dispatch` with explicit acknowledgment is required. Ordinary PR Actions artifacts remain ZIP and may require GitHub login. Neither method gives a production-signed APK. Persistent signing credentials must be privately configured before upgrades can be expected to retain app data.

## Android v0.7.0-dev: Compose-first client, no automatic web page on tab switch

- The five main tabs (Inbox, Mailboxes, Transfer, Admin, Settings) now open native Compose surfaces by default.
- Transfer and Admin show honest native entry panels. Their legacy website documents are **not created** until a user explicitly selects a site-only operation; returning from website mode restores the native screen.
- Explicit website fallback routes to the correct public, transfer, or admin WebView scope. Ordinary mailbox switching still uses the existing authorized in-place first-party bridge without reloading.
- The trusted website remains the source of mail data; real native API + revocable device-bound session, admin/transfer APIs, background FCM and website body integration still need separate server implementation and device validation. **No fake file uploads, admin operation successes, or claims that WebView has been eliminated altogether.**
- New policy and source-contract tests verify native-first routing, no web load on tab selection, and exact-origin fallback.

## Android v0.6.1-dev: prevent implicit web re-login on native navigation

- The native mailbox **View** action selects the already-authorized mailbox using the existing first-party in-place command instead of loading a different public website URL.
- A missing/not-yet-deployed native text reader no longer automatically switches to the WebView or opens a new `#orbit-message-...` navigation. Compose shows a clear unavailable state and offers an **explicit** full-website fallback.
- Regression tests assert that both operations avoid `loadUrl`. Existing website-controlled account/admin sessions and all privileged authorization checks remain unchanged.
- **No device-bound native API account session has been implemented yet.** See [native device session design gate](docs/native-device-session-v1.md). This build still relies on first-party WebView for authenticated data, admin and transfer; do not market it as one-time login, no-WebView, or a production release.

## Authentication

- AndroidX BiometricPrompt (stable `1.1.0`) unlocks the local screen using a **strong biometric or Android device credential**.
- The website continues to enforce the **same password, TOTP 2FA, recovery codes, trusted-device setting, and server-side sessions** as the existing web administrator UI. The APK does not create a second 2FA system.
- Local unlock is not server login. It does not bypass a TOTP challenge. The website sets its normal cookies in the app-private WebView profile.
- App UI locks again when the activity is no longer visible. WebView state is preserved during an ordinary in-app lock; a process kill/restart may reload the website.
- If Android has no secure lock configured, the app fails closed and directs users to device security settings.

## Android size optimization

v0.3.1 removes the full Compose material-icons-extended dependency and uses nine small local vector drawables instead. This avoids tens of megabytes of unused debug DEX resources while keeping the same mail-first navigation.

## v0.4.1: Native-first, single-session-safe navigation

The app now displays a native Compose mailbox landing even when the authenticated snapshot has not loaded. The user explicitly opens the first-party site for account/password/2FA authentication, then the trusted first-party read-only snapshot returns them to the native list. The app no longer silently places a website UI beneath the intended native mailbox landing.

Switching native Inbox/Mailboxes (or going back from native Settings) does not reload the same public-mail HTML document. The server continues to manage account and administrator identities as two **separate sessions**, and neither is upgraded by device biometric unlocking.

## Android v0.4 native inbox preview

Public mail now has native Compose **read-only mailbox and message preview lists**, populated with a bounded, strictly validated snapshot from the currently authenticated first-party website. The native app never copies cookies or API credentials. Message reading remains on the original website, selected only if the ID is in its already-authorized list. Admin mail and attachments remain web-based; real background push is not available.

## Android v0.3 mail-first layout

Native Compose navigation now organizes the app as **收件箱 / 邮箱 / 文件 / 管理 / 设置** with a mailbox-focused top bar and a compact Settings panel. Inbox, account-owned mailbox lists, OTP links and files still come from the existing **trusted website WebView**, not from a second authentication system or duplicate native mail database. The web URL `?orbit_app=android` only enables compact presentation and safe scroll targets.

This build is **not** a fully native message reader and does not add SMTP sending. Server-side push for delivery after the app is killed is still unimplemented.

## Existing website functions

The APK displays the current server-hosted administrator website; no second frontend, mailbox database or 2FA flow is created. Six native shortcuts open **总览, 邮箱, 域名, 记录, 安全, 更多** and bottom controls provide **返回, 前进, 刷新**. All administrator mailbox, code/link extraction, domain, and security features are the original website implementations. A user-confirmed **清理本机** command clears only this APK's cookies/site storage (it does not revoke server sessions). A separate compact adaptive launcher icon follows the teal/cyan orbital mailbox design. See [docs/feature-map.md](docs/feature-map.md).

On leaving the app for the document picker, the app relocks. The selected file is not delivered into the web form until the local unlock succeeds again. Native attachment downloads are disabled in this experimental build.

## Mobile design and safety

Kotlin + Jetpack Compose for the native shell, Android WebView for the existing administrator UI. External HTTPS links open in the system browser only when explicitly clicked; other schemes/automatic external redirects are blocked. File upload uses the Android document picker without storage permission. Attachments **download is intentionally not available** in this initial build. No JavaScript-native bridge or embedded Cloudflare/API secrets.

See [SECURITY.md](SECURITY.md) and [docs/security-model.md](docs/security-model.md) for limitations and release gates.

## Build a debug APK

JDK 17, Android SDK API 36, Android Gradle Plugin 8.11.1 and Gradle 8.13 are used. The project's workflow sets these up on GitHub runners.

```bash
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

**Debug APK upgrade warning:** GitHub-hosted builds use ephemeral debug-signing keys. If Android refuses to install an updated test build over a previous debug version, uninstall the previous test build first; that clears the APK's local login session. Production signing must later use privately controlled persistent keys.

After CI passes, use the **Android debug build** Actions workflow artifact `orbit-admin-unsigned-debug` for an installable **debug/test APK only**. It is not production-signed. Review the source and perform real-device security checks before distributing it. Never upload signing keys, TOTP seeds, admin passwords, or cookie values to a public repository.

## Android v0.5 native mailbox creation/management

Compose supports create-random / custom local-prefix forms, allowlisted-domain selection, mailbox switching, copy address, local filtering and refresh. Commands use `WebViewCompat.postWebMessage` targeting only the currently open first-party page. **Only the website's existing verified action handlers execute network requests**. Turnstile, quotas, account ownership, protected mailbox passwords and 2FA are never bypassed. Destructive delete and protected-mailbox unlock remain in the full website. Companion site PR #611 must be deployed before native actions work. No browser cookies or administrator API keys are exposed to native code.

## v0.6.0-dev: native mailbox UI and session-preserving web scopes

- Independent, retained WebView documents for public Inbox/Mailboxes, Admin and Transfer. Ordinary account/admin cookies remain website-owned and independent; **no app/browser cookie transfer** or implicit 2FA bypass. Switching tabs does not reload an unrelated website document or erase a React mailbox state.
- Inbox UI follows a mail-client pattern: mailbox selection, search, sender initials/avatar, subject and receive time, and full-row tapping; native mailbox creation and address copying remain.
- Select an existing message with a bounded first-party action. The site reuses its previously authorized per-mailbox message fetch, then emits only a text-only, max 8KB preview to memory-only Compose. No HTML rendering, download, cookies or tokens in the native detail bridge. Native app validates exact origin/main frame and the pending message/mailbox IDs, clears detail on lock and navigation.
- Rich HTML/attachments, password-protected mailbox unlock and administrator operations stay in existing authenticated web UI.
- Requires companion website PR #614 to be deployed for native body display; otherwise offers the original website fallback. FCM server remains separate Draft PR #612, not live. Real-device and regression tests are required before production-grade claims.
