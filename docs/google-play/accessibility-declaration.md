# Google Play — AccessibilityService declaration

Use this wording only if it still matches the submitted build.

## Intended use
Liquid is an Android TV launcher/media application. On supported TVs, some firmware ignores the standard third-party HOME-app selection. The optional service filters only the remote's HOME key so a short press can open Liquid. Holding HOME opens Android Settings.

## Data access
- The service requests key-event filtering only.
- It does not request window-content retrieval.
- It does not subscribe to accessibility event types.
- It does not inspect screen text, UI hierarchy, or user input other than the HOME key.
- It does not collect, store, or transmit accessibility event data.
- The user must enable the service manually in Android Accessibility settings.
- Users can disable it at any time in the same system settings.

## User disclosure
The app displays a separate in-app disclosure before directing the user to Accessibility settings. The disclosure explains the exact HOME-key behavior, the absence of screen-content access, and how to disable the service.

## Play Console classification
Do not declare Liquid as an accessibility tool and do not set `isAccessibilityTool=true`. Its primary purpose is media/launcher functionality, not assisting users with disabilities. Submit the non-accessibility-tool declaration and the required prominent disclosure/consent evidence.

## Review evidence
Record a short video on an Android TV showing:
1. The disclosure in Liquid before opening system Accessibility settings.
2. The user manually enabling the Liquid Home button service.
3. A short HOME press opening Liquid.
4. A long HOME press opening Android Settings.
5. The service being disabled again from Accessibility settings.
