# Oganesson Intelligence
Phase 01 — Motion & Interface / 0.1.0-alpha01

**これはAndroidプロジェクトのソースです。APKそのものではありません。** Android 13（API 33）以上を対象にした、Root不要のネイティブAndroid試作版です。`dev.oganesson.intelligence` は今回設定した暫定のアプリIDです。Appleのソースコード・画像・フォント・音声は使用していません。

## GitHub ActionsでAPKを生成する

1. ZIPを展開し、展開先のルート（`settings.gradle.kts` がある場所）を新規のGitHubリポジトリへコミットします。隠しフォルダ `.github/workflows/build.yml` も必ず含めます。既存の別アプリのリポジトリには入れないでください。
2. `main` または `master` にpushすると自動でビルドを開始します。または、Actions → Oganesson Android APK → Run workflow から手動実行できます。
3. ビルドが成功したら、実行結果のArtifactsに表示される `Oganesson-Intelligence-0.1.0-alpha01-debug` をダウンロードして展開します。
4. `Oganesson-Intelligence-0.1.0-alpha01-debug.apk` をAndroid端末へインストールします。必要に応じ、端末で当該ダウンロード元からのインストールを許可してください。

GitHub CLIを使う場合（新規の空のリポジトリを作成する例）:

```sh
# ZIPを展開したディレクトリで実行。GitHub CLIは事前に認証する。
git init -b main
git add .
git commit -m "Oganesson Intelligence Phase 01 alpha01"
gh repo create Oganesson-Intelligence --private --source=. --remote=origin --push
```

ローカルでのビルドにはJDK 17、Gradle 8.9、Android SDK 35およびbuild-tools 35.0.0が必要です。

```sh
gradle --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

この初期版はGradle wrapperを含みません。GitHub Actionsは指定バージョンのGradleを準備します。Debug APKは検証用署名であり、本番配布用の署名ではありません。別の環境で再署名されたAPKに更新する場合、以前の試作版のアンインストールが必要になることがあります。

## 実装したソース

- Kotlin / Jetpack Composeの設定画面とAndroidネイティブのアシスタント画面。
- AGSL RuntimeShaderによる画面周囲の動的発光、SDFの形状融合、波形、独自の半透明光学マテリアル。非対応時のCanvas代替描画。
- Orb、Edge、Fusionの3モード、ばね物理、状態別の形状変化、描画強度・速度・省電力・低モーション設定。
- VoiceInteractionService / VoiceInteractionSession、ROLE_ASSISTANTの登録要求、タッチ領域制限（端末依存）。
- SpeechRecognizerによる実際の音声認識、RMSによる反応、文字入力、TextToSpeech、Motion Lab。
- マイクの明示的な許可と開始操作。端末内音声認識を既定とし、利用できない場合は手動で切り替えるかテキスト入力を使用。AI推論・画像取得・常時録音は行いません。
- GitHub Actionsでビルド、ユニットテスト、Lint、APK署名検証、SHA-256生成、成果物アップロード。

## 検証状況と残作業

- 実施済み：純KotlinのMotionModelをJVMでコンパイルして、ばねの収束・反転、音量反応、状態遷移、低モーション、3モード、リセットのセルフテスト。XML/YAML構文検査。
- 未実施：Android SDKによるコンパイル、Lint、APK生成・署名、Android実機検証、AGSL実機コンパイル、60/90/120Hzでの性能測定、メーカー別のシステムアシスタント・キーボード・タッチ領域の互換性検証。
- 未完成：実際の背景を屈折させるLiquid Glass、OSウィンドウブラー、FFT、音声出力波形の実測、回答ストリーミング、全画面会話履歴、ジェスチャーによる連続拡大、任意の画面からの表示・IME連携の実機調整、効果音、全設定項目、Macrobenchmark/JankStats等。設定の永続化は初期版ではSharedPreferencesを使用（後続でDataStoreへ移行可能）。
- AI機能は未接続です。音声・文字の認識結果を表示するだけで、生成AIの回答ではありません。Motion Lab内でのみ人工RMSとテスト回答を表示します。
- 普通のアプリを起動するプレビューと、OSが提供するアシスタントセッションを区別しています。後者の対応状況は機種やOS設定によります。OS標準のロック画面や通知センターを置き換えません。

## 実機での確認順序

1. 起動 → Motion Lab → Orb / Edge / Fusionを切り替える。
2. 人工RMSで波形・発光が変化することを確認し、起動・思考・回答・終了を確認する。
3. マイクの許可 → Ogを起動 → 音声入力。端末内認識がない端末はテキスト入力で試す。
4. 標準アシスタント登録 → Androidの設定でOganessonを選択 → 他アプリ上で端末固有のアシスタント起動操作を行う。
5. キーボード表示、バック操作、画面回転、他アプリへの切り替え、終了時のマイク停止を確認する。

## 0.1.1 Alpha 02 — System floating assistant

Select Oganesson Intelligence under Android's default digital assistant settings. Grant microphone access if you want speech recognition. Use your device's assistant gesture or supported button shortcut directly from Home or another app. The settings button opens the launcher and requests the active VoiceInteractionService session rather than a fullscreen preview. The session uses a transparent window, zero dim, and a limited touchable region; the optional ACTION_ASSIST activity is a translucent compatibility fallback and does not guarantee touch-through. The assistant remains system-managed while selected, not an always-recording process. Optional auto-listen runs only when the real session is explicitly invoked, focused and microphone permission is granted. No SYSTEM_ALERT_WINDOW, AccessibilityService, screenshot or background recording permission is required. Close using Back or ×. Motion Lab remains the explicit full-screen test UI. OEM assistant gestures, cross-app touch routing, transparency, and microphone behavior require real-device testing. AI inference is still not connected.

## 0.1.2 Alpha 03 — Liquid Prism

A compact camera-edge prism replaces the rainbow perimeter as the default. Tap for speech, long press for typing, Back to dismiss. Recording expands into the same optical surface with live partial transcription and an RMS history meter (not FFT). Results stay explicitly labeled as recognition / test output, not an AI answer. Optional legacy edge styles produce only a faint neutral line. No screenshot capture. Supported system sessions may use cross-window blur while expanded; on unsupported devices use a high-opacity translucent panel. Cutout geometry is best effort from WindowInsets; exact hardware/SystemUI overlap is not guaranteed. GPU runtime shader needs real-device verification; Canvas fallback keeps black/silver styling.
See [visual engineering notes](docs/liquid-prism.md).

## 0.1.3 Alpha 04 — Camera anchor alignment

Removed the compact prism's status-bar-bottom constraint. Use display-level cutout geometry first, window insets second, and subtract the actual view screen origin. The black cap starts 5 dp above the detected cutout's top; the lens cannot be drawn over physically absent pixels. A top-centered fallback and signed dp calibration are available when an OEM withholds or misreports the cutout. The window requests edge-to-edge drawing and leaves system bars visible. Motion Lab reports geometry source, camera center, view origin, prism top and top clipping. The expanded text surface retains safe-area padding. Real-device confirmation remains required.

## 0.1.4 Alpha 05 — Liquid Glass

Uses Kyant0/AndroidLiquidGlass (Backdrop Android edition, `io.github.kyant0:backdrop:1.0.2`, Apache-2.0). The settings action dock samples the actual scrolling Compose content; the assistant panel uses the same library with an app-owned optical environment and transparent compositing. Camera-aligned prism geometry is unchanged; a shader-to-glass crossfade hands off the expanded panel. Controls on the panel use simple thin fills, and settings slider/toggle thumbs use lens effects during interaction. No rainbow edges, screenshots, screen recording, or extra overlay permissions. Global blur-behind is disabled because it affects the entire underlying window; Android does not provide arbitrary live refraction of another app's private compositor pixels. See [design and implementation notes](docs/liquid-glass.md). APK validation: CI and physical-device verification required.

## 0.1.5 Alpha 06 — Liquid Glass validation fixes

Run 7 (52193095614) resolved dependencies, compiled Kotlin, completed unit tests and assembled a debug APK, but Lint blocked signing verification and artifact publication: two ComponentActivity legacy Back overrides failed MissingSuperCall. Replace both with lifecycle-bound OnBackPressedDispatcher callbacks; preserve the animated close and reject duplicate dismissal. Connect existing reduce-motion / power-saving preferences to every settings slider and toggle, use immediate transitions when reduced, avoid redundant glass alpha updates, and update Kotlin JVM target DSL. CI retains strict lint gating and emits the complete lint report on failure. No library downgrade or camera-anchor change. Rebuild and physical-device rendering checks still required.

## 0.1.6 Alpha 07 — Live Glass + Speech Recovery

The supplied 8.68 s recording reproduces speech error 13 (language currently unavailable, not proof of broken microphone). Check installed language support, provide explicit model download/status in settings, allow a one-utterance system-provider retry with explicit network consent, and show a bounded local RMS-only microphone test when ASR is unavailable. No audio stored or transmitted by the meter. Existing privacy preferences preserved; new installations default to listening on explicit assistant invocation. The Backdrop dependency is now applied to the actual moving prism from its first frame through expansion and contraction, using the same animated geometry, locally generated optical texture and continuous lens thickness. Black/elevated semantic palette follows Apple HIG dark-mode principles. No arbitrary launcher pixel sampling. Hardware and reduced-effects fallback retained. See docs/live-glass-speech.md.

## 0.1.7 Alpha 08 — Connected camera / transmitted glass

CameraCoverGeometry and CameraCoverView draw a narrow opaque black sensor cap in compact, expanded and intermediate frames, including a shoulder joining the panel below the status area. Panel contents keep their safe insets. The physical lens itself cannot be colored by software; Android privacy indicators remain intact. Backdrop now uses translucent optical gradients, richer internal caustics and continuous refraction; no secondary opaque shader under the glass. Optional '画面の実際の屈折（試験機能）' is OFF by default: only an OS-authorized single assist screenshot, if available, is aligned and sampled in memory for the current session; never stored, sent, analyzed or continuously recorded. Reopening refreshes the snapshot. Without permission or with an incompatible image, use transparent local optics, not live launcher refraction. CI and device tests remain required. See docs/camera-transmission.md.

## 0.1.8 Alpha 09 — Optical correction

Removes the camera shoulder/neck entirely (including AGSL fallback). Compact black cap is part of the prism; expanded mode uses only a height-limited horizontal sensor capsule, never a bridge. RefractiveOptics uses AGSL SDF bevel normals, explicit displaced RGB samples of an authorized screenshot, scattering and neutral highlights. Without an authorized image it refracts a local analytic double caustic; that is not live launcher refraction. Kyant Backdrop 1.0.2 remains the moving material and adds its bounded lens and blur. Motion Lab uses a synthetic grid test input; screen capture remains opt-in and single-frame only. See docs/optical-correction.md. CI and device rendering remain separate checks.

## 0.1.9 Alpha 10 — Assist Snapshot / shared optics

Standard VoiceInteractionSession only. Enable the background image option explicitly (the Home launch offers consent if OFF). Request SHOW_WITH_SCREENSHOT on the app launch; honor the system gesture's original flags and system settings. Accept one authorized frame per fresh invocation within 2.5 s; ignore repeats and clear the image on dismissal. Motion Lab now uses a real local calibration bitmap drawn behind the lens and feeds the identical bitmap sampling path used by authorized OS snapshots. No procedural test-only shader branch, no MediaProjection, no root, no continuous capture. Settings show the last acquisition status; only the status enum is persisted. Home and lab share compact/expanded motion, black palette and optics; lab retains diagnostic controls and synthetic background. See docs/assist-snapshot.md.

## 0.1.10 Alpha 11 — Assist context dependency fix

Alpha 10 compiled and shipped (run 52211534169), but the user reported no backdrop image. AOSP AssistDataRequester requires an assist-data request in addition to the screenshot request, and can deny screenshots when assist-data permission is disabled. Request both flags only after new explicit consent; the prior screenshot-only consent is not reused. Ignore delivered assist context without inspection; use only the authorized image in memory for optics. Distinguish OS context refusal, screenshot refusal, missing invocation flags and compatibility activity fallback. Respect all system and application restrictions; no MediaProjection, root, or permission bypass. Wait up to five seconds for a single callback. Rendering remains shared with Motion Lab; acquisition on the user's device remains unverified.

## 0.2.0 Alpha 12 — Oganesson Home

Android HOME role launcher with a dark, customizable wallpaper, real installed-app icons, searchable app drawer, up to 12 pinned apps, persistent layout and a Liquid Glass dock. The Og dock control invokes the existing assistant in the same activity. PixelCopy copies only the launcher's own window before showing the assistant, aligns it to the display, then supplies the same RefractiveOptics/Backdrop bitmap pipeline as Motion Lab. No assist-context permission or MediaProjection is needed for this path. Home content remains static during invocation, and the source is cleared on dismiss/pause. Other-app assistance remains available through the previous VoiceInteractionSession and its explicit consent. No automatic default-home change, hidden profile access or system permission escalation. Settings offer preview, HOME role registration, return to Android home settings and capture diagnostics. See docs/oganesson-home.md.
