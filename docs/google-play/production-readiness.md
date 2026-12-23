# Google Play Production Readiness

This checklist is based on the current repository audit. Items marked **Console action** require the owner to complete them in Google Cloud Console or Play Console; this repository cannot submit those forms on the owner's behalf.

## Repository work

- [x] Add a dedicated `play` product flavor that excludes movie/series catalogues, their search/detail routes, IPTV routes, TV listings permission, and the standalone video player activity. The `full` flavor retains the existing feature set.
- [ ] Verify rights for all podcast feeds and artwork included in any curated/recommended catalogue; user-added RSS feeds and local media remain user-selected content.

- [x] Target SDK is 36 (Android 16).
- [x] GitHub Release workflow produces only the signed `full` APK.
- [x] Separate manual workflow builds a signed `play` AAB and stores it only as a private GitHub Actions artifact; it does not create a GitHub Release.
- [x] Android application ID is `com.magickamy.liquid`.
- [x] Android phones/tablets use Google Play services `AuthorizationClient`; Android TV retains the TV Device Authorization Flow.
- [x] Base sign-in requests `openid email profile`; YouTube `youtube.readonly` is requested separately after explicit user action.
- [ ] Create/register Android OAuth clients for `com.magickamy.liquid` with debug and Play App Signing SHA-1 fingerprints.
- [x] Account-scoped synchronization uses the existing Cloudflare Worker and D1 database.
- [x] Backend has an authenticated `DELETE /v1/me` route.
- [x] Client-side account deletion and server-side personal-data purge are implemented in this branch.
- [x] Play home exposes the account/profile dialog with sign-in, sync status, device management and in-app account deletion.
- [x] Play About screen links to the public privacy policy and external account-deletion request page.
- [x] TV Home-key AccessibilityService is narrowly scoped to key filtering and does not retrieve window content in the `full` flavor.
- [x] The Play flavor removes the Home-key AccessibilityService and the related video-player activity from its merged manifest.
- [ ] Verify all account deletion paths and server data purge with tests and a staging request.
- [ ] Validate D1 Time Travel retention in the final privacy policy: deleted rows leave the active database immediately, but recovery history can retain prior records for up to 7 days (Workers Free) or 30 days (Workers Paid). Ensure restore procedures do not reintroduce deleted accounts.
- [ ] Confirm the privacy policy URL and verify that the support mailbox (magickamy@gmail.com) is actively monitored. Public policy: https://liqueed.magickamy.ir/privacy.html.
- [x] Publish an external account deletion request page: https://liqueed.magickamy.ir/account-deletion.html. Requests are submitted by email and require manual identity verification and processing.
- [ ] Review app behavior on a clean Android phone and Android TV install.

## Data Safety inventory — verify against final release build

Known data handled by the code:
- Account identifiers: Google subject; verified email and profile name when provided.
- Device or other IDs: app-generated device ID, device model/name, platform and session metadata.
- App activity: favorites, favorite groups, playback position/duration/completion, watched episodes.
- App information and settings: selected theme, player/subtitle/font/home settings, profile display name, manual weather city and coordinates.
- Optional YouTube: read-only subscription/video requests; credentials and API metadata/history remain on device for up to 29 days, then expire or are cleared on disconnect. Thumbnail images are loaded without persistent app image caching.
- Approximate location: coarse IP-based location lookup for weather through ipwho.is (with ip-api.com fallback); manual city selection is also supported.
- Google profile information: account subject, email, display name and profile image URL; profile details are stored locally, while verified email/name are also used by the Liquid account backend.
- Local audio: Android media access for local playback; local media is not uploaded by account sync.
- Podcast and audiobook data: search terms go to Apple iTunes Search and audiobook discovery to LibriVox; feed refreshes and episode playback/downloads contact the feed publisher or media host. Podcast subscriptions, feed/episode metadata, listening progress, history and recommendation signals remain in the local podcast database and are not sent to Liquid account sync.

Do not submit this inventory unchanged without checking the final dependency manifest, network behavior, SDK disclosures, and actual production configuration. Confirm whether any third-party SDK or service collects diagnostics, crash data, analytics, or other identifiers.

## Google OAuth Console actions

1. Confirm the production project and OAuth brand are owned by the developer.
2. Verify every domain used by the home page, privacy policy, terms, and authorized origins/redirects in Search Console.
3. Keep the OAuth audience External. Move Testing to Production only after platform clients and required verification evidence are ready.
4. Create an Android OAuth client for package `com.magickamy.liquid` and register the debug and Google Play App Signing SHA-1 fingerprints. Keep the existing TV and Limited Input client for Android TV.
5. Do not expose or request the TV client secret for the Android AuthorizationClient flow.
4. Remove the obsolete `drive.file` scope from Data Access.
5. Keep `openid`, `email`, and `profile`; add `youtube.readonly` only for the optional YouTube feature.
6. Submit YouTube scope verification if Google classifies it as sensitive for this project. Include a short screen recording showing the separate user-initiated YouTube connection and read-only feature.
7. Test both basic account sign-in and optional YouTube authorization with a non-test account after verification/publication.

## Google Play Console actions

1. Run **Build Google Play AAB** manually on the reviewed branch and upload the signed `play` AAB artifact to Play Console.
2. Complete App access, Ads, Content rating, Target audience, Data Safety and Data deletion sections accurately.
3. Confirm the Play AAB merged manifest does not declare an AccessibilityService. Do not declare the Play build as an accessibility tool.
4. Add the public privacy policy URL and external account deletion URL.
5. Complete store listing assets and descriptions, then use Internal testing before requesting Production access.
6. Review pre-launch report, crashes, ANRs, device compatibility and Android TV listing/quality requirements.
7. Submit the production release only after all policy declarations and review assets are ready.

## External actions that cannot be completed from this repository

- Confirm that every third-party media source and displayed artwork is licensed for the intended territories and use. Google Play prohibits apps that infringe copyright or encourage unauthorized streaming/downloads.

- Google Cloud OAuth brand/domain verification and scope submission.
- Google Play Console declarations, store listing, app upload and production submission.
- Merge and deploy the latest bilingual privacy/deletion-page corrections from LANDING PR #2; the currently live pages need the final provider, YouTube revocation, and backup-retention disclosures.
- Production Cloudflare Worker deployment; the current Worker deployment must be reviewed and then explicitly deployed after the tested code is ready.
