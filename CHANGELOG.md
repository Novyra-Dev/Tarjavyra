# Changelog

All notable changes to Tarjavyra are listed here. Versions follow [Semantic Versioning](https://semver.org/).

## 1.1.0 (2026-12-13)

### Added
- English → Arabic translation. Use the Swap button to change direction. Each direction downloads its own model once.
- Dark theme. Cycle between System, Light and Dark from the top bar.
- Translation history on the device, with tap-to-reuse and a Clear history button. Nothing is sent anywhere.

### Added (settings)
- Settings screen: theme choice, delete each downloaded model to free space, clear history, and an About section.

### Added (usability)
- Paste and Clear buttons, and a character counter (limit 5,000).
- Stop button for long translations. Shows the part translated so far.
- Text size choice in Settings (Normal, Large, Extra large).
- Clearer messages for offline, stalled downloads, and a Retry button.
- Arabic text is right-to-left, English is left-to-right.

### Fixed (before release)
- Build errors from the first CI run: direction state, duplicate imports, nullable version name and a missing semantics import.
- Download progress is updated on the main thread, and only when the percentage changes.
- Translate becomes Stop while a translation runs, so the controls no longer overflow on small phones.
- Clear is disabled during a translation, so an old result cannot reappear.
- Text over 5,000 characters shows a clear message.
- Translation sessions are never released while a translation is using them.
- Tokenizer tests added (run automatically in CI).

### Added
- Before a download starts, the app checks the model size and your free space, and warns you if there is not enough room.
- Text shared from other apps (Share menu) opens in the translator, in the direction that matches its script.
- The text, the translation and the direction are kept when the app is closed and reopened.

### Changed (downloads)
- Model downloads run in the background with WorkManager. They keep going when you leave the app, show a notification with progress, and resume from the partial file after a network drop, a restart, or a failure instead of starting over.
- The app waits for an internet connection before downloading, and shows that it is waiting.
- Deleting a model also cancels its download.

### Changed
- The Arabic → English model is downloaded only when you first use that direction.

## 1.0.1 (2026-12-13)

### Changed
- Faster translation: uses the device's fast cores (capped at 4), and stops generating once the output reaches a length proportional to the input instead of a fixed limit.

### Security
- Model files can be pinned by SHA-256, so a changed or corrupted download is rejected. Pinned hashes are listed in the Maintainers section below.

### Maintainers
Run this in Termux to print the SHA-256 of each model file (paste the output into `PINNED_SHA256` in `ModelManager.kt`):

```
for f in onnx/encoder_model_quantized.onnx onnx/decoder_model_quantized.onnx tokenizer.json config.json; do
  printf '%s ' "$(basename $f)"; curl -sL https://huggingface.co/Xenova/opus-mt-ar-en/resolve/main/$f | sha256sum | cut -d' ' -f1
done
```

## 1.0.0 (2026-12-13)

First public release.

### Added
- Arabic → English translation that runs on the device after a one-time model download (about 120 MB).
- Sentence-by-sentence translation with a progress indicator for longer text.
- KV-cache decoding when the cache model is present, with automatic fallback to full decoding.
- Copy button for the translation.
- Credit line for the OPUS-MT model (CC BY 4.0) on the main screen.

### Privacy
- Translation makes no network requests. The text you type stays on the device.
- The only network use is downloading the model over HTTPS on first launch.

### Known limitations
- The first launch needs an internet connection to download the model.
- Speed depends on the phone. It has not been measured on every device yet.
- The model is general-purpose. Idioms, dialects and very informal text may translate imperfectly.
- Model files are not hash-pinned in this release. Pinning is planned for 1.0.1.
