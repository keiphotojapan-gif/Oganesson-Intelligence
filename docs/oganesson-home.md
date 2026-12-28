# 0.2.0 Alpha 12 — Oganesson Home

## Scope
A selectable default Android home application, not an OS replacement or privileged SystemUI module. MainActivity remains the settings entry. LauncherActivity handles MAIN + HOME + DEFAULT and uses RoleManager. The user can preview without selecting it, or switch back to the stock launcher in Android home settings. Package visibility is limited to launchable activities. LauncherApps lists and starts current-profile activities; callbacks refresh the catalog. No hidden/work-profile access is added.

## Home UI
- Dark original wallpaper, with a user-selected photo through ACTION_OPEN_DOCUMENT and a persistable URI grant (no broad storage permission).
- Actual app icons and labels, searchable app drawer, long-press pin/unpin, up to 12 home items. First eight eligible apps are seeded only if no pin preference exists. Three pinned apps appear in the dock alongside Og. Layout saved by component ID.
- Black semantic palette, one actual Backdrop glass dock sampling the launcher's Compose content; ordinary icon and text content layers. No rainbow border or camera connector.
- A normal, explicit Og button opens the existing AssistantSurface, including audio input, camera anchor, prism motion, typing and recognition recovery. No AI inference has been connected yet.

## Optics
PixelCopy(Window, Rect, Bitmap, callback, Handler) captures only the launcher's own window before adding AssistantSurface. The capture is scaled to a maximum 2000 pixels on the longest edge, aligned to display coordinates and rejected for incompatible window geometry. Bounded retries handle a not-yet-drawn window. Same bitmap sampling, AGSL refraction/dispersion and Kyant Backdrop lens as Motion Lab; no cross-app screenshot permission for the home path. Only the image held in memory for the current overlay and a fixed diagnostic code are used. Home input and normal clock/catalog updates are held while the overlay is visible, so the one-frame background remains aligned; not a continuous screen recorder. If capture fails, local optical fallback remains, and settings expose the failure. Real device shader output must be verified separately.

## Integration and privacy
The HOME role and the default assistant role are independent. The Og dock works without selecting the assistant role. The previous system assistant service stays available for other apps; its assist-screenshot permission/consent rules remain unchanged. Hardware assistant gestures still use the standard session, not the direct launcher dock path. No root, AccessibilityService, hidden system calls, MediaProjection, or recording outside user-initiated mic input. The exported HOME activity cannot start mic from untrusted intent extras. An in-process five-second request token is used only by the explicit settings launch button. Pausing Home stops speech and removes the assistant. Android owns status/navigation bars and privacy indicators.

## References
- https://developer.android.com/reference/android/app/role/RoleManager
- https://developer.android.com/reference/android/content/Intent#CATEGORY_HOME
- https://developer.android.com/reference/android/content/pm/LauncherApps
- https://developer.android.com/reference/android/view/PixelCopy
- https://developer.android.com/reference/android/content/Intent#ACTION_OPEN_DOCUMENT
- https://kyant.gitbook.io/backdrop/tutorials/glass-bottom-bar
- https://kyant.gitbook.io/backdrop/api/backdrops
- https://developer.apple.com/design/human-interface-guidelines/materials

## Acceptance
CI compile, strict lint, unit tests and debug APK signature. Device: preview and HOME role, return home from apps, restore stock launcher, launch real icons, package additions/removals, search, pin persistence, wallpaper picker/reset, status and navigation, no permission prompt for own home image, visible displacement of home icons/wallpaper through compact and expanded prism, mic, typing, close/back, lifecycle and rotation. Widget hosting, folders, drag rearrangement, icon packs, work/private profiles and OEM-specific recents animations are not part of this initial launcher.
