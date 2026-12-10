# Orbit Mail Android — engineering handoff / 工程交接
Updated 2026-12-10. This is a source-level handoff, not a release receipt. Re-read the live PR head, CI and production evidence before acting.

## Project
Kotlin/Jetpack Compose Android client for Orbit Mail, with native mail/admin surfaces, explicit website fallbacks, and a separate optional private research console. Preserve existing mail, file transfer, quota, contact and authentication functions. Research is read-only/simulation, not an order execution client. Public docs must never expose private research records, SSH details, tokens or personal data.

## Resume
- Existing stable 0.9.42 remains immutable. Integrated 0.9.43 candidate (versionCode 60): [Draft PR #27](https://github.com/initial2024/orbit-admin-android/pull/27), baseline 9c9292b7da455e0552084c37d90d867a9833226e before this handoff/fix. Do not start another competing PR or use older README milestones as live state.
- Last read-only backend capability job passed; unsigned latest build was running when inspected. This does not establish signed/device acceptance.
- Relevant Kotlin files: RepiPrivatePanel.kt (four tabs, paged history), RepiCampaignPanel.kt (research display), RepiNativeApi.kt (strict HTTPS, memory session, cancellation), RepiHistoryBudget.kt, MainActivity.kt (lifecycle). Tests under app/src/test and app/src/androidTest. Existing signing workflow and stable candidate verification under .github/workflows.
- This patch distinguishes failed password reauthentication from protected API session rejection; no fresh authorization is granted on failure. The server remains authoritative. Verify a failed password or TOTP does not destroy a valid ordinary session, protected API 401 does clear it, cancellation/lock invalidates pending operations, and sensitive action still requires step-up.
- Remaining: real seven-day revocable device enrollment with server support, private backend budget endpoint deployment, automatic training of newly imported/collected eligible data, concise UI and actual device tests. Never implement device trust by saving OTP, extending an ordinary bearer cookie or skipping step-up.
- Preserve 8h ordinary server session and local lock. FCM unchanged; do not re-enable automatically. No backend/DNS mutation as part of Android-only change.

## Release
Use original permanent signer; verify package identity, certificate continuity, versionCode, signed-device evidence and existing protected release workflow. No stable label until signed APK, same-signature upgrade, native research login/reauth, quotas, device lock, mail and no-trade boundaries are validated. A debug or unsigned artifact is not a final APK. Do not bypass branch protection or manufacture acceptance. Update this document after each verified milestone; link exact commits, run IDs, deployment receipts, rollback and blockers, never secret values.

## Prompt for another AI
Read this file, the live Draft PR #27 and its current CI. Continue from the latest verified source, not the historical README. Keep existing features, fix actual blockers, make small reviewed changes, and distinguish CI, staging, deployment and signed-device acceptance. Ask for owner approval only when a protected production action requires it. Do not expose keys or modify unrelated infrastructure.

## Direct host update (2026-12-10)
Project index: https://github.com/initial2024/supabse. App ordinary research already uses private HTTPS, not Actions. This update distinguishes host observation time from inventory summary update and provider balance; unknown remains unknown. Prior candidate 9b6959a4 passed Debug, unsigned preflight and Keystore CI. This new revision needs its own CI and signed-device validation. AI direct API is a separate backend candidate, not an owner session or an app credential. No production mutation.

## Inventory queue UI
The native task tab now parses the optional server auto-research queue and shows real stored dataset count, pending work, completed/failed/cancelled counts and next eligibility (not a guaranteed start time). Missing queue remains unknown; no additional API call, schedule activation or quota consumption. Older servers remain supported. Requires CI and production/device validation.

## Reserved automation navigation (2026-12-10)
- Added an authenticated REPI fifth tab, 自动化交易, as a local-only informational surface. No trade API, order entry, account/key capture, background work, or enabled control is present. No server response may activate execution in this build. Existing research, jobs, market and quota tabs remain unchanged.
- Future work may reuse the same entry and layout, but real execution must receive a separate explicit authorization and independently reviewed security/risk gates; it cannot become live merely by changing an arbitrary backend flag. Prior a73879598 passed all three CI workflows (Keystore attempt 2); new candidate requires its own CI and device validation. No release/signing or production changes.

## Research dashboard freshness and compact results (2026-12-10)
- Campaign view differentiates live-read age, prior process-lock evidence and stale/clock-invalid receipts. More than 120 seconds or future observation time cannot claim current execution. The active view updates freshness locally and optional refresh repeats every 30 seconds while idle. Results are expanded and paged, with localized policy labels and fold-count caveat. No trading or additional provider requests; no new backend contract. Prior 4618946a passed 3/3 CI; this candidate requires fresh verification.

## Offline research receipt client
Authenticated GET-only planned path `/api/research/offline-status`, strict v1 schema parser, separate paginated status card in long-term research. The existing origin, session cancellation, lock and no-redirect protections are retained. 404 clearly indicates unimplemented server endpoint; no fake data, no provider request or trade execution. Backend HTTP route is not yet deployed or implemented by this client change. New CI required.

## Chat-style research report and App-first migration
User clarified results should match the ChatGPT report (KPI cards, three-series return chart, numeric results table and evidence-based conclusions), not the prior plain native list. Compose implementation uses actual authenticated receipts only, common zero axis and global scale, sortable paginated results, no fabricated charts, no aggregate portfolio return or execution. Report is first in the long-term research tab. Retire only the REPI research web UI after native functional parity, authenticated end-to-end and device acceptance; keep backend API, existing web authentication fallback and unrelated Orbit/AVE services until verified. No web removal or production change in this candidate.

## Private local research report import
The protected signed-in panel can select a local status-v1 JSON (256 KiB maximum, UTF-8, single object) and display the same report with explicit unverified local provenance. Separate in-memory state, session epoch bound, cleared on panel exit/logout/lock; no upload, no network request by the importer, no file persistence or public report reuse. Host refresh and local file are distinct tabs; malformed imports preserve previous report. CI and device tests required.

## 0.9.44 candidate: native research sync and mail reader
Preserve original 0.9.43 signed candidate. New foreground authenticated read on entering the research tab, repeated after 60 seconds idle, no background polling/provider calls; retain last authenticated in-memory snapshot on transient errors, clear on expired session/lock. Optional folded JSON fallback. More prominent research header, KPI cards, and shared native ordinary/admin inbox row redesign; bounded link extraction preserves late verification candidates and signed URL order, displays destination and review confirmation; OTP and link can coexist. No production deployment or permission change. Original permanent signer retained. New 0.9.44 code61 requires CI and signed-device testing. Host status API is still undeployed, so app changes cannot make it reachable.
