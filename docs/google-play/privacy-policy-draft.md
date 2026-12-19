# Liquid Privacy Policy

**Status: implementation draft — final legal review and Play listing reconciliation required before submission.**  
**Last updated:** 19 December 2026

Liquid is an Android application for phones, tablets and Android TV. This notice describes the data practices visible in the current application and its Cloudflare account/synchronization backend.

## Data we process

### Google account and Liquid account
When you choose to sign in, Google provides an account identifier and, where available, your verified email address and profile name. Liquid uses these details to create and authenticate your Liquid account. On Android phones and tablets, Google Play services manages short-lived authorization tokens; Liquid does not store a Google refresh token for this flow. Android TV uses the TV device authorization flow and stores its returned refresh token in the app's secure token store. The backend stores the Google identity association, account identifier, optional display name and session records. Refresh tokens stored by the backend are hashed.

### Device and synchronization data
When you connect a Liquid account, the service processes a device identifier, device name/model, platform, session timestamps and data you choose to synchronize. This can include favorites and favorite groups, playback progress, watched episode state, profile display name, and supported app preferences such as theme, player, subtitle, font, home layout and manually selected weather city/coordinates. Sync data is associated with your Liquid account so it can be shared across your devices.

### YouTube
YouTube access is optional and is requested separately only when you choose to connect YouTube. The app requests a separate, optional read-only YouTube authorization when you choose to connect YouTube. It uses the YouTube Data API to retrieve the region's most-popular videos and recent uploads from channels you subscribe to. Video metadata and thumbnails are displayed in Liquid; selecting a video opens its watch page in the official YouTube app (or the system's web handler if the app is unavailable). Liquid does not stream, download, or play YouTube video content. On Android phones and tablets, Google Play services manages YouTube access tokens and Liquid does not persist a YouTube refresh token. Android TV uses its device authorization flow and stores the returned refresh token in the secure token store. Retrieved video/subscription metadata and recent-video history are stored locally for no longer than 29 days. Thumbnail images are loaded without persistent app image caching. Disconnecting YouTube revokes Google OAuth access for Liquid (Google may revoke all scopes granted to this app, not only YouTube) and clears Liquid's saved YouTube video, subscription and history metadata. The separate Liquid account session is not deleted. This data is not part of Liquid's account synchronization payload. You can disconnect YouTube in Liquid or revoke the app's access in your Google Account settings.

### Weather and approximate location
The weather feature can estimate a coarse location from your public IP address using ipwho.is (with ip-api.com as a fallback), then request weather information from Open-Meteo using approximate coordinates. You may instead choose a city manually. Manual city and coordinates may be synchronized to your Liquid account when account sync is enabled. The app does not request Android precise or approximate location permission for this feature.

### Local media and app data
The app may access audio files you select or make available through Android media permissions for local playback. Local media files are not uploaded to Liquid's account backend by the synchronization feature. Other local settings and cached content may remain on your device after you delete your Liquid account.

### Podcasts and audiobooks
Podcast search terms are sent to Apple's iTunes Search service. Audiobook discovery requests may be sent to the LibriVox catalogue. When you subscribe to or refresh a feed, Liquid requests the RSS feed directly from its publisher; streaming or downloading an episode contacts the publisher or the media host specified by that feed. These providers may receive your IP address and request metadata. Podcast subscriptions, feed and episode metadata, listening progress, history and recommendation signals are stored in the app's local database and are not uploaded to Liquid's account-sync backend. Downloaded audio remains on your device.

### Accessibility service
The Google Play distribution does not include an AccessibilityService. A separately distributed full build may include an optional Android TV Home button service; that service is not part of the Play app described by this policy.

## How we use data
We use the data above to authenticate your account, synchronize the data you select across your devices, display your profile, provide optional YouTube-based rows, provide weather information, maintain security sessions, and troubleshoot service operation.

## Sharing and service providers
Liquid sends account and synchronization requests to its Cloudflare Worker and D1 database service over HTTPS. Cloudflare may process IP addresses and technical request metadata to deliver and secure the service. Optional Google sign-in and YouTube features communicate with Google. Weather features communicate with ipwho.is (with ip-api.com as a fallback) and Open-Meteo. Podcast discovery uses Apple iTunes Search and LibriVox; feed and episode requests go directly to publishers or media hosts, which may receive your IP address and request metadata. These providers process data under their own terms and privacy policies. Liquid does not sell personal data and does not use the data for advertising in the current application.

## Data retention and deletion
You can request deletion of your Liquid account from the profile screen in the app. Account deletion removes the account's synchronized entities, devices, sessions, identity association and account records from the Liquid backend. Cloudflare D1 point-in-time recovery history may retain deleted database records for up to 7 days on Workers Free or 30 days on Workers Paid; those restricted recovery points are not used in normal app operations and expire automatically. Local app files, locally cached media and locally stored settings may remain on your device; remove them by clearing app data or uninstalling the app. Google account permissions are separate from Liquid account deletion and can be reviewed or revoked in your Google Account security settings.

For users who cannot access the app, an external account-deletion request page and support contact must be published before this policy is finalized. **External account-deletion page: https://liqueed.magickamy.ir/account-deletion.html. Support email: magickamy@gmail.com. Users may also revoke YouTube authorization at https://security.google.com/settings/security/permissions.**

## Security
Data sent between the app and Liquid services is transmitted over HTTPS. Backend refresh tokens are stored as hashes. Access to account data is restricted by authenticated account sessions. No internet service can guarantee absolute security.

## Children
Liquid is not designed specifically for children and is not intended to knowingly collect personal information from children.

## Changes and contact
We may update this policy when the app's data practices change. The published policy must identify the developer and provide a monitored support contact.

**Developer:** Liquid  
**Support email:** magickamy@gmail.com  
**Privacy policy URL:** [PUBLISHER: add final public URL before submitting to Google Play]
