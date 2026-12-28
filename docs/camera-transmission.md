# Alpha 08: continuous camera cover and light transmission

The two supplied Alpha 07 screenshots show a camera centered in the compact black cap and separated from the full-width speech panel; the latter remains an opaque black rectangle. CI run 52197705482 succeeded. The previous generated canvas filled all pixels with opaque colors and was compounded by a second underlying shader. This prevented transmission regardless of whether drawBackdrop was called.

## Changes
- One camera coverage geometry for every animation frame. Use the actual display cutout translated to the view coordinate system; use the existing neutral visual anchor when no cutout is reported. Add a narrow black cap and smooth shoulder which overlaps the optical body, without shifting text into system status bars. No change to system status or privacy indicators. Physical lens pixels do not exist and cannot be drawn over; optical reflection of the real lens may remain visible.
- Retain Kyant Backdrop 1.0.2 and drive lens and blur directly with the morph. Remove opaque duplicate AGSL draw when Backdrop owns the frame; use translucent optical input, localized neutral rim and tapered spectral sheets. Keep black palette and legible regular material in the panel. Reduced effects and GPU fallback remain.
- Optional single assist snapshot, OFF by default. Android VoiceInteractionService SHOW_WITH_SCREENSHOT and VoiceInteractionSession.onHandleScreenshot deliver an OS-authorized snapshot on supported invocation paths. Respect device/app/user restrictions; reject wrong aspect ratio; sample the captured pixels by matching display dimensions and translating by current animated screen position. This is genuine refraction of a captured image, NOT continuous live cross-window refraction. No screenshot persistence, network transmission, OCR, AI processing, MediaProjection or camera access. Do not request AssistStructure. Clear references on hide/dismiss/detach; re-invoke to refresh. If unavailable, transparent local optical material allows the live background to show through without claiming live refraction.
- Do not apply window-wide blur to the full-screen voice session: background blur is bounded by floating windows and blur-behind affects the entire underlying screen. Retain touch routing and system session.

## Primary references
- Apple HIG Materials: https://developer.apple.com/design/human-interface-guidelines/materials
- Apple WWDC Meet Liquid Glass: https://developer.apple.com/videos/play/wwdc2025/219/
- Kyant Backdrop API: https://kyant.gitbook.io/backdrop/api/backdrops
- Android VoiceInteractionSession: https://developer.android.com/reference/android/service/voice/VoiceInteractionSession
- Android VoiceInteractionService: https://developer.android.com/reference/android/service/voice/VoiceInteractionService
- Android display cutout: https://developer.android.com/develop/ui/views/layout/display-cutout
- AOSP Window blurs: https://source.android.com/docs/core/display/window-blurs

## Validation
Unit tests cover centered cutout, expanded bridge, side cutout and no detected cutout. CI compiles, tests, lints and verifies the debug APK. Real-device tests: both camera states and transition, light/dark Home, status/green privacy dot visible, model error/typing/answer, snapshot off, snapshot on and OS refusal, orientation and secure app, dismissal and reinvocation. Motion Lab identifies submitted Backdrop input, not proof of GPU output. No pixel-identical claim.
