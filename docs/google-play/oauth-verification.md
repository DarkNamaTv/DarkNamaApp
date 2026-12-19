# Google OAuth production verification preparation

## OAuth clients and platform flows
Liquid uses separate OAuth clients for each platform:
- Android phones/tablets: Google Play services Identity Authorization API (`AuthorizationClient`). Create an **Android** OAuth client for package `com.magickamy.liquid`, registering the SHA-1 fingerprints for the debug signing certificate and the Google Play App Signing certificate. Add the upload-key fingerprint too only if testing a locally signed release.
- Android TV / limited-input devices: keep the existing **TV and Limited Input** OAuth client and Device Authorization Flow. This client remains configured through the existing GitHub Actions `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` secrets. Google documents this client type as a separate platform flow; its client secret is part of the device-flow exchange, not a confidential mobile-app secret.

Do not reuse the TV client as the Android client. Google Play services identifies the Android OAuth client through the app package name and signing certificate.

## Current application scopes
- Base sign-in: `openid email profile`.
- Optional YouTube connection: `https://www.googleapis.com/auth/youtube.readonly`, requested only after the user chooses Connect YouTube. The mobile YouTube authorization also requests `openid email profile` so Liquid can identify the selected Google account for account-scoped revocation; the ordinary sign-in flow never requests YouTube access.
- Drive scope: removed from the application implementation; remove the obsolete `drive.file` entry from the Cloud Console Data Access configuration.

On Android, Google Play services manages the short-lived access-token cache and the app obtains a fresh access token through `AuthorizationClient`; Liquid does not store a Google refresh token for this flow. On Android TV, the device flow returns a refresh token which the app stores in its secure token store.

**Revocation behavior:** Google's Android `AuthorizationClient.revokeAccess()` revokes all OAuth scopes previously granted to the user for the app, not only the scope named in the request. The Liquid account session is separate and remains active; a future Google authorization action may ask the user to grant basic scopes again.

## Brand verification
Before submitting:
- Confirm the OAuth app name is Liquid and the logo matches the production app.
- Use a developer-controlled home page and privacy-policy URL.
- Verify every domain shown under Authorized domains in Search Console.
- Ensure support email and developer contact details are monitored and accurate.
- Keep the audience External. Move Testing to Production only when the consent screen, Android client, legal URLs and test evidence are ready.

## YouTube scope review
Google may classify `youtube.readonly` as a sensitive scope. If the Console requests verification:
- Explain that it is optional and user-initiated.
- Explain that it is read-only and used only to show region-popular videos and recent uploads from the user's subscriptions.
- Show that basic Google sign-in does not request the YouTube scope.
- Record a short phone video showing the Android authorization screen, user consent, then the YouTube rows. Record the TV device-code flow separately if it is included in the submission.
- Include test instructions and the published privacy-policy URL.

Do not claim that OAuth verification is complete until Google approves the submission. Moving the consent screen to Production does not itself approve sensitive scopes.