# Third-party software in Luma for Android TV

Luma's [MIT license](LICENSE) covers its own source. The APK includes the following components under their respective licenses. Artifact coordinates and checksums are pinned in [build.py](android-tv/assistant/build.py) and [semantic_model.py](android-tv/assistant/semantic_model.py).

## Apache License 2.0

A copy of the license is in [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt).

| Component | Upstream project |
| --- | --- |
| Vosk Android 0.3.75 | [Alpha Cephei, Vosk API](https://github.com/alphacep/vosk-api/blob/master/COPYING) |
| vosk-model-small-en-us-0.15, vosk-model-small-ru-0.22 and vosk-model-spk-0.4 | [Alpha Cephei, model catalog and license table](https://alphacephei.com/vosk/models). The three model archives are bundled unchanged. |
| JNA 5.18.1 | [Java Native Access](https://github.com/java-native-access/jna/blob/5.18.1/LICENSE), used under the Apache 2.0 option |
| OkHttp 4.12.0 and Okio 3.10.2 | Square, [OkHttp](https://github.com/square/okhttp) and [Okio](https://github.com/square/okio) |
| Kotlin standard library 2.2.10 and annotations 23.0.0 | JetBrains, [Kotlin](https://github.com/JetBrains/kotlin) and [Java annotations](https://github.com/JetBrains/java-annotations) |

## MIT License

- [RuBERT-tiny2](https://huggingface.co/cointegrated/rubert-tiny2) by David Dale (cointegrated), [ONNX export by fissium](https://huggingface.co/fissium/rubert-tiny2). Luma removes the unused token output, stores token embeddings in signed 8-bit form with per-row scales and dequantizes the selected rows. The vocabulary is unmodified.
- [ONNX Runtime 1.23.2](https://github.com/microsoft/onnxruntime) by Microsoft Corporation. The APK contains the [license and model notices](android-tv/assistant/semantic-notices.txt) in `assets/semantic-notices.txt` and additional ONNX Runtime notices in `assets/ort-third-party.txt`.

The optional desktop utilities use separately installed dependencies. [scrcpy](https://github.com/Genymobile/scrcpy), [FFmpeg](https://ffmpeg.org/), ADB and Python packages are not distributed in the APK.
