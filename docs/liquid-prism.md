# Liquid Prism — engineering notes

## User-provided visual references
- Reference still: black upper hemisphere, silver-white lower hemisphere, a narrow internal spectral caustic. The two phone specimens show approximately 1.25–1.35:1 compact proportions. No dominant rainbow perimeter.
- Reference clip: 20.219 s, approximately 60 fps, sampled at 24 timestamps. Home at 0–1.75 s; compact top transcription panel from ~2.62 s; text and meter update through ~11.36 s; sorting ~12.23 s; result panel ~13.98–19.23 s; restored home ~20.10 s.
- The images are design references only, not proof of Apple's internal algorithms. Do not copy embedded images or status-bar artwork into the application.

## Implementation
- MotionView: single interpolated geometry and bounded draw region; camera cutout from WindowInsets; no cutout => top center. No fabricated camera hole. 144x112 dp design target on a sufficiently wide screen; adaptive to available width.
- PrismShader: superellipse SDF, smoothed union at camera edge, rounded panel SDF, black upper cap, silver lower hemisphere, neutral Fresnel-style reflectance, tapered two-sheet Gaussian spectral caustic. This is an artistic optical approximation, not ray-traced glass or actual cross-window refraction. Premultiplied RGBA.
- AssistantSurface: compact interactive prism -> expanded recording/transcription/response/input panel; one shader surface; white amplitude history from actual recognizer RMS; timer and close control; tap/long-press entry; no simulated results in production.
- Optional cross-window blur only during expanded system session where enabled; fallback translucent dark panel; no screenshot, MediaProjection or AccessibilityService. Status-bar/camera rendering depends on OEM. Canvas fallback intentionally uses simpler optical approximation and no rainbow frame.
- Keep default Prism, optional Soft/Edge neutral and low opacity; no external assets.

## References
1. Apple, Liquid Glass technology overview — material hierarchy, fluidity: https://developer.apple.com/documentation/technologyoverviews/liquid-glass
2. Apple HIG, Materials — legibility and layer distinction: https://developer.apple.com/design/human-interface-guidelines/materials
3. Apple HIG, Motion — responsive transitions and accessibility: https://developer.apple.com/design/human-interface-guidelines/motion
4. Android RuntimeShader — per-pixel AGSL, uniforms, premultiplied alpha: https://developer.android.com/reference/android/graphics/RuntimeShader
5. Android Display cutout guide — edge-to-edge and safe areas: https://developer.android.com/develop/ui/views/layout/display-cutout
6. Android VoiceInteractionSession — setTheme before creation; touchable insets and system window lifecycle: https://developer.android.com/reference/android/service/voice/VoiceInteractionSession
7. AOSP Window blurs — cross-window blur and capability-dependent fallbacks: https://source.android.com/docs/core/display/window-blurs
8. Android RecognitionListener — actual RMS callbacks, partial results: https://developer.android.com/reference/android/speech/RecognitionListener

## Verification
CI: compile, unit tests, lint, APK signing check. Real-device acceptance: center/side/no cutout, dark/light wallpaper, orientation, 60/120 Hz, compact touch target, long press/IME, recording RMS, panel readability, close/Back, denied microphone, disabled blur, shader fallback. No claim of pixel-identical or verified GPU output until real-device measurements.

## Alpha 04: camera alignment correction

The reported device screenshot showed a gap between the physical camera and the prism. The previous `max(safeTop, hole.bottom)` rule placed it below the status bar, even when the hole was detected. The new pure geometry function uses the reported camera top minus 5 dp and the view's screen origin; without a reported cutout it uses a near-top center fallback instead of `safeTop`. `Display.getCutout()` is preferred because assistant-window insets can be consumed. Window-level geometry is translated into display coordinates before use. Edge-to-edge fit-insets options are requested explicitly for both session and compatibility activities. Camera placement unit tests cover centered/offset/missing cutouts, side cutouts and OEM clipping. Motion Lab reports actual source and coordinates; manual signed dp correction is persisted. Status icons remain OS-owned; the app does not open the camera, hide privacy indicators or bypass compositor clipping.

Additional references:
- https://developer.android.com/reference/android/view/Display#getCutout()
- https://developer.android.com/reference/android/view/View#getLocationOnScreen(int[])
- https://developer.android.com/reference/android/view/WindowManager.LayoutParams#setFitInsetsTypes(int)
- https://developer.android.com/develop/ui/views/layout/display-cutout
