# Oganesson Liquid Glass design and implementation

## Upstream
Kyant0/AndroidLiquidGlass, Android-native Backdrop 1.0.2, Apache License 2.0. The dependency is resolved from Maven Central, not copied or imitated. Pinned Android version rather than the newest multiplatform artifact to avoid migrating the Android service and graphics stack to Compose Multiplatform. Kotlin 2.2.21, Compose BOM 2026.01.00, compile SDK 36, AGP 8.13.2, Gradle 8.13. Existing min SDK 33 and target SDK 35 stay unchanged.

## Design decisions
- Apple HIG: reserve Liquid Glass for floating functional/navigation layers; never stack multiple glass surfaces on the same hierarchy. Regular variant for text-heavy panels; do not use Clear over arbitrary launcher backgrounds where contrast is unpredictable.
- Settings: content remains black, ordinary text/rows/dividers; a single dock samples real scrolling content via rememberLayerBackdrop/layerBackdrop and drawBackdrop; inner actions are thin fills. Sliders and switches use a glass lens on the thumb while pressed/dragging, otherwise standard controls. Existing camera calibration and settings are preserved.
- Assistant: preserve the exact Alpha 04 camera alignment and compact black/silver prism. Its shader morphs into the panel; at the end of the transition a localized Backdrop Compose surface crossfades in. Native text, close, speech, typing, and response controls remain operational above it, with flat fills instead of nested glass. Session supplies lifecycle/saved-state owners.
- The assistant's Backdrop samples an app-owned neutral optical environment, not the Home screen or other app pixels. The material is translucent and composites over the launcher; no screenshot, camera access, or screen recording. Global blur-behind is removed rather than blurring the whole screen. This is a deliberate platform limitation, not pixel-identical iOS Liquid Glass.
- Reduced-motion / power-saving settings use a solid regular surface for the panel and dock; hardware fallback preserves the original shader/Canvas.
- Reference dimensions: panel corner 31 dp; dock 32 dp; backdrop effect order vibrancy -> blur -> lens; refractive height <= corner radius; no chromatic edge effects. 48 dp toggle touch height, 54 dp dock action. Light/dark legibility and gesture tests remain required.

## Primary sources
- https://github.com/Kyant0/AndroidLiquidGlass (Apache-2.0)
- https://central.sonatype.com/artifact/io.github.kyant0/backdrop/1.0.2 (Android dependency versions)
- https://kyant.gitbook.io/backdrop (installation)
- https://kyant.gitbook.io/backdrop/tutorials/glass-bottom-bar (real backdrop capture and surface tint)
- https://kyant.gitbook.io/backdrop/tutorials/glass-bottom-sheet (rounded surface and layering)
- https://kyant.gitbook.io/backdrop/api/backdrop-effects (effect order, lens constraints)
- https://kyant.gitbook.io/backdrop/api/backdrops (layer/canvas backdrop)
- https://developer.apple.com/design/human-interface-guidelines/materials (regular/clear, functional layer, restraint)
- https://developer.apple.com/videos/play/wwdc2025/219/ (Meet Liquid Glass: hierarchy, avoid glass on glass)
- https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass (navigation hierarchy)
- https://developer.android.com/develop/ui/compose/migrate/interoperability-apis/compose-in-views (ComposeView)
- https://developer.android.com/build/releases/about-agp (toolchain compatibility)

## Acceptance tests
CI compile / unit tests / lint / APK signature. Real device: assistant from Home and another app, camera cutout unaffected, expand/collapse and re-invoke, no full screen blur, microphone state, IME, touch targets, scroll behind dock, pressed/dragged slider and switch, reduce-motion/power-saving, compositor fallback. Compare dark and light launcher backgrounds. Never declare visual parity without a real-device capture.

## Alpha 06 validation fixes

Run 7 passed dependency resolution, Kotlin compilation, unit tests and APK assembly; Android Lint reported 2 errors, 30 warnings and 1 hint. The two ComponentActivity Back handlers are replaced with lifecycle-bound `OnBackPressedDispatcher` callbacks (https://developer.android.com/guide/navigation/navigation-custom-back), rather than suppressing MissingSuperCall. Animated dismissal is idempotent. All setting sliders/toggles receive the existing reduced-effects preference, and dock/toggle/thumb animation uses snap in reduced mode. The crossfade uses the actual host alpha and avoids redundant endpoint assignments. CI prints the full lint report on future failures. Remaining warnings and new run status must be assessed from the next CI result; real-device visual quality remains unverified.
