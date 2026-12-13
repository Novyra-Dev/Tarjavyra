# Tarjavyra 1.0.0

Arabic → English translation that runs entirely on your phone after a one-time model download.

See [CHANGELOG.md](CHANGELOG.md) for what's new and [RELEASE_NOTES.md](RELEASE_NOTES.md) for the release notes.

- Arabic → English and English → Arabic, with a Swap button.
- Offline translation with ONNX Runtime. Your text is never sent to a server.
- Local history you can clear at any time, and a dark theme.
- Sentence-by-sentence translation with a KV-cache decoder when the cache model is available.
- No accounts, no analytics, no ads.

## Install

Download the latest APK from the [Releases](../../releases) page. The first time you use each direction, the app downloads its model (about 120 MB), so you need a connection then. After that, translation works without internet.

Updates install over the previous version. No need to uninstall, as long as the release is signed with the same key.

## Build

```
gradle :app:assembleDebug
```

Requires JDK 17, Gradle 8.9 and the Android SDK (compileSdk 35). The CI workflow in `.github/workflows/build.yml` builds the APK on every push.

## Release signing

Release builds read the key from environment variables (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`). The key is never stored in this repository. Without them, the debug key is used.

## Model and credits

The translation model is `Xenova/opus-mt-ar-en` (ONNX export of the OPUS-MT model by the University of Helsinki, Jörg Tiedemann and Santhosh Thottingal, EAMT 2020). It is distributed under **CC BY 4.0**. Please keep this credit when you redistribute the model or the app.

## Privacy

See [PRIVACY.md](PRIVACY.md).

## License

MIT. See [LICENSE](LICENSE).
