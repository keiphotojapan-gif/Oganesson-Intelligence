# Alpha 07: Live Glass and Speech Recovery

## Evidence
The supplied recording (8.68 s, 1080 × 2400) shows the camera-anchored prism followed by 音声認識エラー (13) and a translucent gray error panel. Android documents error 13 as a supported language that is currently unavailable, often because its model has not been downloaded. This does not establish a failed physical microphone. Alpha 06 CI run 52193802268 succeeded. The previous renderer applied Backdrop only after morph > .72 and positioned it at the destination panel, so compact and moving geometry bypassed the requested library.

## Speech
- Separate device recognizer from network-capable system provider; do not call our own recognition bridge.
- Resolve installed language tags via RecognitionSupport; explicit ja-JP for Japanese locale. Bound preflight, allow providers that cannot report support to attempt recognition.
- On recoverable failures, use system recognition only when existing preference allows it or the user explicitly taps the one-utterance communication-enabled button.
- Model setup checks actual language status, requests model download (API 33 / progress API 34+), distinguishes pending and installed state.
- If transcription unavailable, the short local AudioRecord RMS test drives waveform and motion using actual PCM amplitudes. Explicitly label no transcription; do not fabricate recognized text. No recording file, network use or retained PCM. Stop on close, switching, or 20-second timeout. Never intentionally run AudioRecord concurrently with SpeechRecognizer; release old recognizer before fallback. OEM capture policy may still silence the input.
- Permission remains RECORD_AUDIO; no new always-on capture. New installs listen on assistant invocation, prior saved preference is retained.

## Live material
- GlassMotionFrame carries the actual bounds, visibility, morph, time, RMS and optical settings into a fullscreen, non-interactive Compose host.
- Every visible animation stage draws Kyant Backdrop on its own current bounded rectangle. Rounded CornerBasedShape for lens support; continuous radius, thickness, blur and refraction; no threshold-only static crossfade.
- Generated black/silver internal caustic is sampled by rememberCanvasBackdrop and drawBackdrop, including real audio-linked deformation. No chromatic fringe around the whole screen. AGSL is restrained support/fallback. Content opacity follows morph.
- Keep original camera position, touch routing and transparent system session. Android cannot freely obtain other app surface pixels; generated local texture is not a refracted live launcher. Reduced-effects mode retains fallback.
- Black base (#000000), elevated (#1C1C1E), tertiary (#2C2C2E), white labels, neutral separators and green switch state. These are Android design equivalents, not a claim of an immutable or private Apple palette. Apple recommends semantic colors and regular material for text-heavy floating panels.

## References
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developer.android.com/reference/android/speech/RecognitionSupport
- https://developer.android.com/reference/android/speech/ModelDownloadListener
- https://developer.android.com/reference/android/media/AudioRecord
- https://developer.apple.com/design/human-interface-guidelines/dark-mode
- https://developer.apple.com/design/human-interface-guidelines/color
- https://developer.apple.com/design/human-interface-guidelines/materials
- https://developer.apple.com/videos/play/wwdc2025/219/
- https://kyant.gitbook.io/backdrop/api/backdrop-effects
- https://kyant.gitbook.io/backdrop/api/backdrops

## Verification
CI compiles, tests, lints and signs the APK. Real-device tests: installed/missing Japanese model, model download, no recognizer, permission denied, mic mute, screen recorder contention, offline-only vs explicit network, actual RMS, typing, dismiss/reinvoke, keyboard, camera center/side, transitions on dark/light launcher, reduced effects. CI cannot prove physical microphone or GPU appearance.
