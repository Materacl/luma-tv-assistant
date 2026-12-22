# Build and release Luma

## Tools

- Python 3.13 x64, JDK 21 and Node.js for JavaScript checks
- Android SDK Platform 36 and Build Tools 36.0.0 to build an APK
- `JAVA_HOME` pointing to the JDK root and `ANDROID_HOME` pointing to the SDK root. The default directories are `backups/tv-jdk` and `backups/tv-sdk`.

Run commands from the repository root in a clean environment. Leave Python assertions enabled. Using `python -O` disables part of the validation.

## Tests without a TV

~~~powershell
python -m pip install --only-binary=:all: --target backups/voice-deps/python --require-hashes -r scripts/tv-requirements.txt
python -B -m unittest discover -s scripts -p "test_*.py"
node --check scripts/tv-audio.js
python -B android-tv/assistant/build.py --test
~~~

The last command checks the English and Russian string catalogs and tool contracts, then runs eleven JVM suites covering project key storage, cloud consent, remote shortcuts, animation, themes, audio, conversation timing, screen policy, memory, profiles and search. The first run downloads the RuBERT vocabulary from Hugging Face and verifies its SHA-256 digest. GitHub Actions runs these checks on pushes to `main` and pull requests. The tests run without a microphone, API key or signing key.

## APK

~~~powershell
python -m pip install --only-binary=:all: --target backups/voice-deps/semantic-build -r requirements-build.txt
python -B android-tv/assistant/build.py
~~~

The build script verifies dependencies from Maven Central, both Vosk speech models, the Vosk speaker model and RuBERT inputs. It prepares a compact ONNX model and caches downloads under `backups/voice-deps/`. If a digest fails, verify the expected version before removing just the affected cached download.

The script tests, signs and verifies `backups/Luma.apk`. On the first build it creates local signing files under `backups/private-voice-build/`. Back up both files securely. Keep them out of Git, CI and release assets. To use an existing identity outside the checkout, set `LUMA_SIGNING_DIR` to its directory. The script stops if either file is missing. A different signing certificate prevents in-place updates of official builds.

## Localization

Android’s default strings are in [values/strings.xml](../android-tv/assistant/res/values/strings.xml). Keep the keys in sync with [values-ru/strings.xml](../android-tv/assistant/res/values-ru/strings.xml). The [English](../android-tv/assistant/res/raw/live.json) and [Russian](../android-tv/assistant/res/raw/live_ru.json) Live configurations share a tool contract. Only instructions and descriptions should differ. The optional desktop client uses [tv_language.py](../scripts/tv_language.py).

## Release verification

Update `versionCode` and `versionName` in the [manifest](../android-tv/assistant/AndroidManifest.xml) and write `docs/releases/v<version>.md`. Review the changes, run the tests and build with the original signing identity on the release machine. Separately rebuild the same sources in a clean directory with an independent test key.

Run the following command from the independent checkout, pointing to both APKs.

~~~powershell
python -B scripts/package_release.py --apk PATH_TO_SIGNED_APK --compare backups/Luma.apk
~~~

The script verifies the official certificate, version, package, architecture, alignment and the payload of each file in both APKs. It ignores ZIP timestamps and signing metadata. Unexpected files or mismatched content stop packaging.

Start with an empty `dist/v<version>/` directory. Packaging writes the signed APK, third-party notices and `SHA256SUMS.txt`. Publish these three assets on GitHub Releases with a tag pointing to the verified commit. Check the public downloads against the local hashes. Use a new version for corrections to a released build.

The official Luma signing certificate has this SHA-256 fingerprint.

~~~text
fd3f799834484414e70cd7cb7706e441ccf1daca14b6403080b042994e1c3c2b
~~~
