# Alpha 09: remove neck, implement explicit optical sampling

The Alpha 08 device screenshot shows the added CameraCoverGeometry shoulder as a narrow vertical bar. Delete the shoulder path and the fallback shader neck. A fixed-aspect horizontal pill appears only during expanded states, while the compact prism uses its own dark cap. The physical lens and OS privacy indicators are not modified.

The previous translucent source with little spatial detail could not visibly distort the live launcher, especially when the snapshot preference was off. The new AGSL shader uses a rounded-box signed distance field, finite-difference bevel normal, curved displacement, explicit red/green/blue source samples, scattering and neutral Fresnel-like highlight. The source is the single OS-provided snapshot only when the user opted in and the image matches display geometry. Otherwise a generated two-sheet optical caustic is the source. Motion Lab uses an explicitly synthetic checker chart. Backdrop then applies a small blur and bounded lens to that spatial source, not to an empty tint. The dark cap is drawn inside the compact material. No global blur, no rainbow edge, no changes to microphone permissions or speech functionality. Existing Backdrop 1.0.2 and toolchain remain pinned to avoid an unrelated migration. This is not Apple code and is not real-time cross-window refraction.

References:
- https://developer.apple.com/videos/play/wwdc2025/219/ (lensing, dynamics, material hierarchy)
- https://developer.apple.com/design/human-interface-guidelines/materials (regular dark material, no glass stacking)
- https://kyant.gitbook.io/backdrop/api/backdrops (canvas and layer source semantics)
- https://kyant.gitbook.io/backdrop/api/backdrop-effects (lens dimensions, effect order)
- https://github.com/BuildItCode/LiquidGlass (source sampling, AGSL lens, specular highlights)
- https://github.com/abduzeedo/SolidGlassShader (independent lens, bevel and thickness parameters)
- https://github.com/styropyr0/PrismalAGSL (edge refraction and graceful degradation)
- https://developer.android.com/reference/android/graphics/RuntimeShader (input shader and coordinates)
- https://developer.android.com/reference/android/service/voice/VoiceInteractionSession (optional system screenshot, policy restrictions)

Acceptance: camera pill height <= 36 dp, no body-dependent bridge, no neck in fallback shader, verify visible checker displacement in Motion Lab, verify captured icon edge displacement when capture is explicitly enabled and available, compare on/off, verify foreground text contrast, preserve back and mic. The CI unit tests verify geometry, but GPU shader runtime and OEM screenshot delivery need physical-device validation.
