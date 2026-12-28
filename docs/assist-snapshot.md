# Alpha 10 — standard assistant snapshot pipeline

The user chose option 1: use Android's standard VoiceInteractionSession. Root, MediaProjection, accessibility capture and persistent screen recording are out of scope.

- Motion Lab and system assistant share AssistantSurface, MotionView, GlassMotionFrame, GlassPanelHost, MotionGlass and RefractiveOptics. Both the lab's generated bitmap and the OS-authorized screenshot go through the same image-backed shader sampling and Kyant Backdrop lens. Lab shows the unwarped chart behind the lens for visual comparison; test-only procedural sampling removed.
- The Home launch button offers explicit opt-in. Existing OFF remains OFF until the user enables it. Request SHOW_WITH_SCREENSHOT on an explicit in-app launch. System gestures may supply different flags; no attempt to override system or app policy. AssistStructure remains disabled.
- Fresh show accepts at most one callback, with a 2.5-second deadline. Repeated show while visible cancels pending acceptance rather than acquiring the assistant's own UI. No image accepted after dismissing. Missing, disabled, timeout, and geometry-mismatch paths use local optical material. Images live only in memory; no image storage, logging, transmission or AI use. Only status enum stored.
- Snapshot is display-aligned, not continuously updated. Real background changes after invocation are not reflected until the next invocation. Cannot guarantee OEM screenshot support or GPU visual parity. Protected content and indicators stay intact. Separate bounded camera capsule, no vertical connector.

References:
https://developer.android.com/reference/android/service/voice/VoiceInteractionSession#onHandleScreenshot(android.graphics.Bitmap)
https://developer.android.com/reference/android/service/voice/VoiceInteractionService
https://kyant.gitbook.io/backdrop/api/backdrops
https://developer.android.com/reference/android/graphics/RuntimeShader

Validation: CI pure policy tests, compilation, unit tests, lint, APK signing. Device: opt-in and opt-out, system gesture and Home button, previous acquisition status, screenshot refused, rotation/mismatch, reinvocation, compact and expanded motion, real icon displacement vs chart, audio and close. Successful bitmap delivery is not proof of GPU rendering.

## Alpha 11 correction (supersedes the Alpha 10 screenshot-only policy)

Root cause found in AOSP AssistDataRequester: screenshot eligibility includes the fetchData flag, and when the assist-data request fails/is disallowed, screenshot eligibility is cleared. VoiceInteractionSessionConnection derives those requests from SHOW_WITH_ASSIST and SHOW_WITH_SCREENSHOT. Request both flags with the standard public service API, and do not disable either in our own context policy when the new consent is enabled. Do not read assist text, data, content or structure in the onHandleAssist callback. Because Android may now deliver context, the existing screenshot-only preference is replaced by a new default-OFF consent key and the settings switch / Home launch dialog disclose the additional request. No protected-content workaround. If the user declines, both context types stay disabled. The user's OS settings are not modified; distinguish missing invocation flags and disabled context from disabled screenshot. Timeout is 5 seconds; at most one authorized image per fresh invocation. Device restrictions may still block capture. Test coverage checks both request flags, opt-out, each user denial, incomplete request flags and geometry.

Primary AOSP sources:
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-security-release/services/core/java/com/android/server/am/AssistDataRequester.java
- https://android.googlesource.com/platform/frameworks/base/+/android14-mainline-conscrypt-release/services/voiceinteraction/java/com/android/server/voiceinteraction/VoiceInteractionSessionConnection.java
- https://developer.android.com/reference/android/service/voice/VoiceInteractionSession#getUserDisabledShowContext()
