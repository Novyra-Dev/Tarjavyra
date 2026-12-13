# Changelog

All notable changes to Tarjavyra are listed here. Versions follow [Semantic Versioning](https://semver.org/).

## 1.1.0 (2026-12-13)

### Added
- English → Arabic translation. Use the Swap button to change direction. Each direction downloads its own model once.
- Dark theme. Cycle between System, Light and Dark from the top bar.
- Translation history on the device, with tap-to-reuse and a Clear history button. Nothing is sent anywhere.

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
