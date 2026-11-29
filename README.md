# Android OCR Lab: Tesseract 5 vs ML Kit

<p align="center">
  <img src="docs/screenshot-compare.png" alt="Tesseract 5 and ML Kit comparison" width="300" />
</p>

An Android sample that runs **Tesseract 5** and **ML Kit Text Recognition v2** on the same image, on the same device, and shows both results with timings. Use it to pick an engine, check recognition quality on your own photos, or measure on-device speed.

Screenshots: [main screen](docs/screenshot-main.png) · [Tesseract result](docs/screenshot-tesseract.png) · [ML Kit result](docs/screenshot-mlkit.png)

## Engines

| Engine | Version | Model | Notes |
| --- | --- | --- | --- |
| Tesseract | 5.5.1 via [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) 4.9.0 | `tessdata_fast` English, 4 MB, bundled in `assets/tessdata` | Native build, no network |
| ML Kit | `text-recognition` 16.0.1 | Bundled Latin model | No Play Services model download |

Both engines run fully offline. Recognition is sequential (Tesseract, then ML Kit) so the two timings do not compete for CPU cores.

## Features

- **Three ways to get an image**: modern photo picker (no storage permission), camera capture through `FileProvider`, or the bundled sample receipt. The app also accepts images shared from other apps (`ACTION_SEND`).
- **Three modes**: Tesseract, ML Kit, or Compare.
- **Result cards** with elapsed time, character/word/line counts, and mean confidence, plus copy and share.
- **Speed comparison card** that reports the ratio measured on the current image.
- **Robust decoding**: `ImageDecoder` with EXIF handling, 2000 px long-edge cap, software bitmaps so the native Tesseract bridge can read pixels.
- **Material 3 UI** with edge-to-edge layout, a pinned gradient header, and portrait/landscape dimension sets.

## Project layout

```text
app/src/main/java/com/dynamsoft/ocrlab/
  MainActivity.kt            # UI, pickers, rendering
  OcrViewModel.kt            # engine orchestration and timings
  engine/OcrEngine.kt        # EngineId, EngineSelection, OcrResult, OcrEngine
  engine/TesseractEngine.kt  # TessBaseAPI + bundled traineddata
  engine/MlKitEngine.kt      # TextRecognizer + reading-order normalization
  util/BitmapLoader.kt       # EXIF-aware, downscaled decoding
  util/SampleImages.kt       # bundled receipt asset
```

## Build and run

Requirements: JDK 17, Android SDK 35, an arm64 device or emulator (API 24+).

```bash
./gradlew :app:installDebug
```

Tesseract4Android is published on JitPack, so `settings.gradle.kts` adds `https://jitpack.io` to the repositories.

The debug APK is about 79 MB because it carries four ABIs of Tesseract/Leptonica plus the bundled ML Kit model. For distribution, build a release bundle or enable ABI splits.

## Measured on a real device

OPPO PLG110 (MediaTek MT6993), Android 17, sample receipt 1400 × 1420 px, five consecutive warm runs:

| Engine | Median time | Characters | Confidence | Text quality |
| --- | --- | --- | --- | --- |
| Tesseract 5.5.1 | 235 ms | 237 | 88% | Misread the masked card number (`VESAREL A021`) and merged the price column into item lines |
| ML Kit 16.0.1 | 147 ms | 238 | 86% | Exact, including `VISA **** 4021` and right-aligned prices |

The first ML Kit run after install is slower (around 290 ms) because the interpreter warms up; Tesseract stays around 230–240 ms. Numbers depend on image size and text density.

## Add another language

**Tesseract:** download `<lang>.traineddata` from [tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast) (or `tessdata_best` for accuracy), put it in `app/src/main/assets/tessdata/`, then change `LANGUAGE` in `TesseractEngine.kt` or pass a `+`-joined list such as `eng+chi_sim`. Every bundled model is copied from assets on first use; `osd.traineddata` plus `PSM_AUTO_OSD` adds orientation detection.

**ML Kit:** the default Latin recognizer already covers English, German, French, Spanish, and other Latin-script languages. Chinese, Japanese, Korean, and Devanagari need a separate artifact and client:

```kotlin
implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
```

## Notes

- ML Kit returns text blocks in detection order, which is not reading order for receipts. `MlKitEngine` sorts line boxes by geometry before joining them, so the output can be compared line by line with Tesseract.
- Tesseract needs a real directory containing a `tessdata` subfolder. On Android 10+ that must be app-private storage, so the model is copied from assets to `filesDir` on first use.
- The app requests no camera or storage permission. `INTERNET` and `ACCESS_NETWORK_STATE` come from ML Kit's telemetry transport; recognition never uses the network.

## License

MIT. See [LICENSE](LICENSE).

## Blog
[Android OCR with Tesseract 5 and ML Kit: Build a Side-by-Side Comparison App](https://www.dynamsoft.com/codepool/making-an-android-ocr-application-with-tesseract.html)