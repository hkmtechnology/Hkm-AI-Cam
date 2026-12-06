# Hkm AI cam

An AI-powered, computational photography & pro video Android camera application built with **Kotlin**, **Jetpack Compose (Material 3)**, **CameraX**, **Camera2 Interop**, **AGSL RuntimeShaders**, **ML Kit**, and **on-device GenAI**.

- **App Name:** `Hkm AI cam`
- **Package / Application ID:** `com.hkmtech.luminaaicam`
- **Min SDK:** `26` (Android 8.0) | **Target SDK:** `36` | **Compile SDK:** `37`

---

## Key Features

### 1. Capture Modes (`13` Modes)
- **AI Auto**: Scene detection, smart coaching tips, live histogram, electronic horizon level, face/object tracking, and edge-aware post-capture detail clarity.
- **Photo**: Fast real-time buffered JPEG (`ImageCapture`) and hardware-accelerated HEIC encoding with selectable aspect ratios (`4:3`, `16:9`, `1:1`) and resolutions (`Max`, `12 MP`, `8 MP`, `5 MP`).
- **Portrait**: ML Kit selfie/subject segmentation with bilateral mask refinement and adjustable simulated aperture bokeh (`f/1.4` – `f/8.0`).
- **Night**: Low-light CameraX extension plus optional **6-frame Astro Night Stack** alignment.
- **Pro**: Manual **EV**, **ISO**, **Shutter Speed**, **Focus Distance** (with Focus Peaking), **White Balance**, **Zebra Stripes**, **10-bit Ultra HDR**, **RAW (.dng) + JPEG**, **3-frame AEB HDR**, and **4-plane Macro Focus Stacking**.
- **Video**: `720p` / `1080p` / `4K` recording with `30fps` / `60fps`, `H.264` or `H.265 (HEVC)`, video stabilization, live audio level meter, mic gain (`dB`), Wind Cut, AI Auto-Framing, pause/resume, and an on-screen **Teleprompter** overlay.
- **Dual Cam**: Simultaneous Picture-in-Picture **Director Video** or **Dual Photo** combining front and rear cameras.
- **Slow-Mo**: Dedicated Camera2 `CameraConstrainedHighSpeedCaptureSession` for native **120fps / 240fps / 480fps** capture plus motion-interpolated **960fps** synthesis.
- **Time-Lapse**: Independent **Speed (`4x` – `1800x` logarithmic slider)** and **Duration (`∞` Infinity – `240 min`)** controls with live compressed video encoding.
- **Long Exp**: Real-time frame accumulation for **Light Trails** and silky water as either a photo or animated video.
- **Panorama**: High-resolution **24-frame** sweep stitcher with cylindrical warp, auto left/right direction detection, exposure gain compensation, and DP minimum-cost seam feathering.
- **Stop-Mo**: Frame-by-frame animation studio with live onion-skin overlay and configurable FPS export.
- **Lens AI**: Live on-device OCR text extraction, QR/barcode scanner, real-time offline language translation, and Google ML Kit Document Scanner.

### 2. Multi-Camera Discovery & 50MP Ultra-Res (`6144×8192`)
- Enumerates logical and physical Camera2 lenses (Main, Ultra-Wide, Telephoto, Front, plus hidden/extended Quad-Bayer sensors) sorted ergonomically in the lens switcher & selector sheet.
- Exposes **50MP Ultra-Res** when a Quad-Bayer `>= 40MP` sensor configuration is detected (`SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION`, Xiaomi SuperResolution, or Qualcomm Quadra-CFA maps).
- Attempts native Camera2 `8192×6144` (`6144×8192`) capture first and falls back transparently on OEM-restricted HALs to a memory-safe 2-frame aligned **64-row strip Catmull-Rom 2× Super-Resolution** merge (`6144×8192` / `8192×6144`) without overflowing heap memory.

### 3. Pro Colour Capture Science & Real-Time Filters
- **Pro Colour Profiles**: Live 60fps viewfinder preview (API 33+ AGSL `RuntimeShader` + API 31+ fallback) and strip-streamed capture grading across JPEG, HEIC, `50MP`, Burst, HDR, Astro, Focus Stack, Panorama, Long Exposure, and Dual-Cam photos:
  - **Standard**: Native ISP color.
  - **Pro Natural**: Calibrated wide-gamut tone curve, smooth highlight shoulder roll-off, and skin-tone protected vibrance.
  - **Pro Vivid**: Flagship depth, punchy primary separation, and rich dark anchor.
  - **Pro Film**: Filmic shoulder roll-off, lifted velvet shadows with cool cyan tint, and warm highlights.
  - **Pro Mono**: Red/orange-weighted panchromatic monochrome with silver-gelatin contrast.
- **Creative Filters & Custom 3D LUTs**: Live AGSL effects (`Halation Film`, `Tilt-Shift`, `Anamorphic`), presets (`AI Vivid`, `Teal & Orange`, `Mono Pro`, `Analog 400`, `Cyber Neon`), `.cube` 3D LUT import, and **Dual Clean+LUT** capture mode.

### 4. Built-In Pro Photo Editor, Video Studio & Private Vault
- **Photo Editor** (`PhotoEditorScreen.kt`): Multi-tab non-destructive tuning (`Lightness`, `Exposure`, `Contrast`, `RGB/Luma Curves`, `HSL`, `Split Tone`, `Clarity`, `Denoise`, `Sharpness`, `Halation`, `Bloom`, `Dispersion`, `Crop/Rotate/Perspective`, `Before/After` comparison, **Look Recipe** save/apply, **Cube LUT export**).
- **AI Edits**: Subject Cutout & Backdrop Swap / Sticker PNG, **Magic Eraser**, **Sky Replacement**, **3D Relighting**, **Double Exposure**, **468-point Face Morph Studio**, **EXIF/Gallery Frame Watermarks**, and **Color Match**.
- **Video Studio** (`VideoPlayerView.kt`): Live filter preview, speed control, frame extraction to gallery, trim, and baked MP4 export.
- **Gallery & Private Vault**: Full-resolution **HEIC/JPEG/DNG/MP4** viewer (`ImageDecoder` software decoding), AI caption/tag search index, and PIN-protected encrypted private vault (`VaultStore.kt`).

---

## Project Architecture

```text
app/src/main/java/com/hkmtech/luminaaicam/
├── MainActivity.kt                  # Compose host, permissions, hardware volume shutter, foldable posture, doc scanner
├── LuminaTileService.kt             # Android Quick Settings tile ("Hkm AI cam")
├── camera/
│   ├── CameraManager.kt             # CameraX bind lifecycle, multi-lens discovery, YUV/JPEG capture, RAW DNG
│   ├── Camera2HighResCapturer.kt    # Direct Camera2 50MP Quad-Bayer probe & native JPEG capture
│   ├── HighSpeedSlowMoEngine.kt     # Camera2 constrained high-speed 120–960fps engine
│   └── HevcMediaRecorderOutput.kt   # Hardware H.265 MediaRecorder & time-lapse output
├── ai/
│   ├── ComputationalPhotoEngine.kt  # AEB HDR, Focus Stack, Astro Stack, Detail Clarity, 50MP Super-Res strip upscaler
│   ├── PhotoAiProcessor.kt          # Single-pass post-capture pipeline, portrait bokeh, EXIF preservation, gallery I/O
│   ├── ShaderAndLutEngine.kt        # AGSL shaders (Pro Colour, Halation, Tilt-Shift, Chromatic), .cube 3D LUTs, strip grading
│   ├── CreatorProEngine.kt          # Curves, HSL, Magic Eraser, Sky Replace, Relight, Double Exposure, Crop, Watermarks, Video bake
│   ├── PanoramaStitcher.kt          # 24-frame cylindrical panorama alignment & DP seam blending
│   ├── HeicPhotoEncoder.kt          # YUV420 HEIC/MediaMuxer photo encoder & gallery writer
│   ├── LiveVisionAnalyzer.kt        # Real-time ML Kit face/pose/OCR/QR, Top Shot buffer, histogram & peaking overlays
│   ├── FaceMorphEngine.kt           # 468-pt facial mesh warp & photometric tone harmonization
│   ├── GenAiEngine.kt               # On-device AI captioning & tagging
│   ├── LiveTranslationAndVoice.kt   # Offline translation & voice shutter
│   ├── AiMediaIndex.kt              # Persistent local index for AI captions, tags & OCR search
│   ├── LookRecipeStore.kt           # Persistent saved editing recipes
│   ├── HorizonSensor.kt             # Gravity/gyro horizon level & panorama pan yaw tracker
│   ├── VaultStore.kt                # PIN-locked private media vault store
│   └── VideoEffectsEncoder.kt       # Real-time frame effects video encoder
├── model/
│   └── CameraModels.kt              # Modes, ProColour/Filter enums, lens catalog, math helpers & UI state
├── viewmodel/
│   └── CameraViewModel.kt           # Unified camera, AI, Pro Colour, special captures, editor & gallery state
└── ui/
    ├── screens/                     # CameraScreen, GalleryScreen, PhotoEditorScreen, PhotoEditorPanels
    ├── components/                  # ProControlsBar, AiLabSheet, FaceMorphSheet, CameraOverlays, VideoPlayerView
    └── theme/                       # Material 3 Obsidian/Cyan/Amber palette & typography
```

---

## Tech Stack

- **Language & Build:** Kotlin `2.3.20`, AGP `9.5.3`, Gradle Wrapper
- **UI:** Jetpack Compose BOM `2026.09.00`, Material 3 `1.5.0`, Coil `3.6.3`
- **Camera & Media:** AndroidX CameraX `1.7.0` (`core`, `camera2`, `lifecycle`, `video`, `compose`, `extensions`), AndroidX ExifInterface `1.4.2`, AndroidX Window `1.5.1`
- **AI & Vision:** Google ML Kit (Face Detection, Face Mesh, Object Detection, Image Labeling, Text Recognition, Barcode Scanning, Pose Detection, Subject/Selfie Segmentation, Document Scanner, Translate, GenAI Prompt & Image Description)

---

## Build, Test & Deploy

### Run Unit Tests & Build Debug APK
```bash
./gradlew testDebugUnitTest assembleDebug
```

> If `JAVA_HOME` is not set to JDK 21 in your shell environment, prefix with `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`.

### Install & Launch via ADB
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.hkmtech.luminaaicam/.MainActivity
```
