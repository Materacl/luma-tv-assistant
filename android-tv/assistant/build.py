"""Build a standalone ARM64 APK or run the Java tests without an Android SDK."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import runpy
import secrets
import subprocess as sp
import tempfile
import urllib.request
import zipfile
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
OUT = HERE.parents[1] / 'backups'
DEPS = OUT / 'voice-deps'
SDK = Path(os.getenv('ANDROID_HOME', OUT / 'tv-sdk'))
JAVA = Path(os.getenv('JAVA_HOME', OUT / 'tv-jdk')) / 'bin'
GRADLE = Path(os.getenv('GRADLE_USER_HOME', OUT / 'tv-gradle')) / 'caches/modules-2/files-2.1'
TOOLS = SDK / 'build-tools/36.0.0'
PLATFORM = SDK / 'platforms/android-36/android.jar'
EXE = '.exe' if os.name == 'nt' else ''
MAVEN = 'https://repo.maven.apache.org/maven2/'
ARTIFACTS = {
    'com.microsoft.onnxruntime:onnxruntime-android:1.23.2:aar': '82048d1f462218adae4ba76477089ab0ba76093d84f733540066db1a8ba6b827',
    'com.alphacephei:vosk-android:0.3.75:aar': 'ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad',
    'net.java.dev.jna:jna:5.18.1:aar': '7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0',
    'com.squareup.okhttp3:okhttp:4.12.0:jar': 'b1050081b14bb7a3a7e55a4d3ef01b5dcfabc453b4573a4fc019767191d5f4e0',
    'com.squareup.okio:okio-jvm:3.10.2:jar': 'fd0a7e76c6731f00e920b7bc11c05d823a932045431add548e095de020a69ede',
    'org.jetbrains.kotlin:kotlin-stdlib:2.2.10:jar': '9c67cc79efd6b9215b49d2a4308f5f3433537376c7c88e89bdd6729bd096e61a',
    'org.jetbrains:annotations:23.0.0:jar': '7b0f19724082cbfcbc66e5abea2b9bc92cf08a1ea11e191933ed43801eb3cd05',
}
MODEL = 'vosk-model-small-ru-0.22.zip'


def verified(url, sha, cache=None, filename=None):
    path = DEPS / (filename or url.rsplit('/', 1)[1])
    if not path.exists() and cache:
        path = next(cache.glob('*/' + path.name), path)
    if not path.exists():
        urllib.request.urlretrieve(url, path)
    with path.open('rb') as f:
        if hashlib.file_digest(f, 'sha256').hexdigest() != sha:
            raise SystemExit(f'Unexpected SHA-256 for {path.name}')
    return path


def libs(tmp, apk):
    jars = []
    for key, sha in ARTIFACTS.items():
        group, name, ver, ext = key.split(':')
        url = f"{MAVEN}{group.replace('.', '/')}/{name}/{ver}/{name}-{ver}.{ext}"
        path = verified(url, sha, GRADLE / group / name / ver)
        if ext == 'jar':
            jars.append(path)
            continue
        with zipfile.ZipFile(path) as aar:
            jar = tmp / f'{name}.jar'
            jar.write_bytes(aar.read('classes.jar'))
            jars.append(jar)
            for entry in aar.namelist():
                if entry.startswith('jni/arm64-v8a/') and entry.endswith('.so'):
                    apk.writestr('lib/' + entry[4:], aar.read(entry), zipfile.ZIP_DEFLATED)
    path = verified('https://alphacephei.com/vosk/models/' + MODEL,
                    '961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4')
    apk.write(path, 'assets/ru.zip', zipfile.ZIP_STORED)
    english = verified('https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip',
                       '30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498')
    apk.write(english, 'assets/en.zip', zipfile.ZIP_STORED)
    speaker = verified('https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip',
                       'a74d8f51144484813e16af689bb0f916b7a111e2347f467c4933c1166097b5a7')
    apk.write(speaker, 'assets/spk.zip', zipfile.ZIP_STORED)
    vocab, model = runpy.run_path(str(HERE / 'semantic_model.py'))['assets'](DEPS, verified)
    apk.write(vocab, 'assets/ru-vocab.txt', zipfile.ZIP_DEFLATED)
    apk.write(model, 'assets/ru-sentence.onnx', zipfile.ZIP_STORED)
    apk.write(HERE / 'semantic-notices.txt', 'assets/semantic-notices.txt', zipfile.ZIP_DEFLATED)
    notices = DEPS / 'semantic-build/onnxruntime/ThirdPartyNotices.txt'
    if not notices.exists():
        raise SystemExit('Install the semantic build dependencies from README.md into backups/voice-deps/semantic-build')
    apk.write(notices, 'assets/ort-third-party.txt', zipfile.ZIP_DEFLATED)
    return jars


def build(tmp, tests_only=False):
    def run(*cmd):
        sp.run(cmd, check=True, cwd=tmp)
    config = (HERE / 'res/raw/live.json').read_bytes()
    schema = json.loads(config)['session']['delegation']['responses']['tools']
    resources = HERE / 'res'
    def messages(folder):
        items = ET.parse(resources / folder / 'strings.xml').getroot()
        result = {x.get('name'): x.text for x in items}
        assert len(result) == len(items) and all(v and v.strip('" ') for v in result.values())
        return result

    english, russian = messages('values'), messages('values-ru')
    assert english.keys() == russian.keys()
    assert not re.search('[\u0400-\u04ff]', ''.join(english.values()) + config.decode())
    assert [node.get('{http://schemas.android.com/apk/res/android}name')
            for node in ET.parse(resources / 'xml/locales.xml').getroot()] == ['en', 'ru']
    ru = json.loads((resources / 'raw/live_ru.json').read_bytes())
    def contract(obj):
        if isinstance(obj, dict):
            return {k: contract(v) for k, v in obj.items() if k not in ('description', 'instructions')}
        if isinstance(obj, list):
            return [contract(v) for v in obj]
        return obj
    assert contract(json.loads(config)) == contract(ru), 'Live tool contracts must match in both languages'
    print(f'{len(english)} matched translations and both Live configurations OK', flush=True)
    screen_source = (HERE / 'src/TvScreen.java').read_text(encoding='utf-8')
    names = re.search(r'TOOLS\s*=\s*Set\.of\((.*?)\);', screen_source, re.S)
    assert names and {t['name'] for t in schema} == {'control_tv', 'memory', 'personal_context', *re.findall(r'"([a-z_]+)"', names[1])}
    for tool in schema:
        params = tool['parameters']
        if tool['name'] == 'personal_context':
            assert set(params['properties']) == {'preference'}
        assert tool['strict'] and not params['additionalProperties']
        assert set(params['properties']) == set(params['required'])
    java, javac = (JAVA / (t + EXE) for t in ('java', 'javac'))
    aapt, align = (TOOLS / (t + EXE) for t in ('aapt2', 'zipalign'))
    run(javac, '--release', '11', '-encoding', 'UTF-8', '-d', tmp,
        HERE / 'src/OrbMotion.java', HERE / 'tests/OrbMotionTest.java',
        HERE / 'src/Shortcut.java', HERE / 'tests/ShortcutTest.java',
        HERE / 'src/Palette.java', HERE / 'tests/PaletteTest.java',
        HERE / 'src/ProjectKey.java', HERE / 'tests/ProjectKeyTest.java', HERE / 'tests/EnglishTest.java',
        HERE / 'src/Conversation.java', HERE / 'tests/ConversationTest.java',
        HERE / 'src/AudioPacer.java', HERE / 'src/RemotePcm.java', HERE / 'tests/RemoteAudioTest.java',
        HERE / 'src/FrameCheck.java', HERE / 'src/ScreenPolicy.java', HERE / 'tests/ScreenPolicyTest.java',
        HERE / 'src/Navigation.java', HERE / 'src/PlayerAudio.java', HERE / 'src/Recall.java', HERE / 'src/Preferences.java',
        HERE / 'src/YouTubeProfiles.java', HERE / 'src/VoiceMatch.java', HERE / 'src/People.java',
        HERE / 'src/Release.java', HERE / 'src/MemoryScope.java', HERE / 'src/WordPiece.java', HERE / 'src/RecallSearch.java', HERE / 'tests/RecallSearchTest.java',
        HERE / 'tests/AssistantTest.java', HERE / 'tests/ProfilesTest.java')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.OrbMotionTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.ShortcutTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.PaletteTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.ProjectKeyTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.ConversationTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.RemoteAudioTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.ScreenPolicyTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.AssistantTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.ProfilesTest')
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.EnglishTest')
    if tests_only:
        semantic = runpy.run_path(str(HERE / 'semantic_model.py'))
        vocab = verified(semantic['VOCAB'], semantic['VOCAB_SHA'], filename='rubert-tiny2-vocab.txt')
        run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.RecallSearchTest', vocab)
        return
    run(aapt, 'compile', '--dir', HERE / 'res', '-o', 'res.zip')
    run(aapt, 'link', '-I', PLATFORM, '--manifest', HERE / 'AndroidManifest.xml', '--java', tmp / 'generated', '-o', 'app.apk', 'res.zip')
    with zipfile.ZipFile(tmp / 'app.apk', 'a') as apk:
        jars = libs(tmp, apk)
    run(java, '-ea', '-cp', tmp, 'io.github.materacl.luma.RecallSearchTest', DEPS / 'rubert-tiny2-vocab.txt')
    cp = os.pathsep.join(map(str, [PLATFORM, *jars]))
    classes, dex = tmp / 'classes', tmp / 'dex'
    classes.mkdir()
    dex.mkdir()
    run(javac, '--release', '11', '-encoding', 'UTF-8', '-cp', cp, '-d', classes,
        *sorted((HERE / 'src').glob('*.java')), *sorted((tmp / 'generated').rglob('R.java')))
    run(java, '-cp', TOOLS / 'lib/d8.jar', 'com.android.tools.r8.D8', '--min-api', '33',
        '--lib', PLATFORM, '--output', dex, *sorted(classes.rglob('*.class')), *jars)
    with zipfile.ZipFile(tmp / 'app.apk', 'a') as apk:
        for path in dex.glob('*.dex'):
            apk.write(path, path.name, zipfile.ZIP_DEFLATED)
    run(align, '-P', '16', '4', 'app.apk', 'aligned.apk')
    private = Path(os.environ.get('LUMA_SIGNING_DIR', OUT / 'private-voice-build')).resolve()
    if 'LUMA_SIGNING_DIR' in os.environ:
        if not all((private / name).is_file() for name in ('voice.p12', 'voice.pass')):
            raise SystemExit('LUMA_SIGNING_DIR must contain the existing signing identity')
    else:
        private.mkdir(exist_ok=True)
    key, pwd = private / 'voice.p12', private / 'voice.pass'
    if key.exists() != pwd.exists() or (not key.exists() and any((OUT / n).exists() for n in ('VoiceTV.apk','Luma.apk'))):
        raise SystemExit('Restore the original voice signing key and password from your private backup.')
    if not key.exists():
        (tmp / 'pass').write_text(secrets.token_hex(32), encoding='ascii')
        run(JAVA / ('keytool' + EXE), '-genkeypair', '-storetype', 'PKCS12', '-alias', 'voice',
            '-keyalg', 'RSA', '-keysize', '3072', '-validity', '10000', '-dname', 'CN=Home Voice',
            '-keystore', 'voice.p12', '-storepass:file', 'pass', '-keypass:file', 'pass')
        (tmp / 'voice.p12').rename(key)
        (tmp / 'pass').rename(pwd)
    signer = TOOLS / 'lib/apksigner.jar'
    run(java, '-jar', signer, 'sign', '--ks', key, '--ks-key-alias', 'voice', '--ks-pass', 'file:' + str(pwd),
        '--v4-signing-enabled', 'false', '--out', 'voice.apk', 'aligned.apk')
    run(java, '-jar', signer, 'verify', '--verbose', 'voice.apk')
    run(align, '-c', '-P', '16', '4', 'voice.apk')
    with zipfile.ZipFile(tmp / 'voice.apk') as apk:
        assert not apk.testzip()
        assert apk.read('res/raw/live.json') == config
        assert not any(re.search(rb'sk-proj-[a-zA-Z0-9_-]{45,}', apk.read(n))
                       for n in apk.namelist() if n.endswith(('.dex', '.json', '.xml')))
        assert {'classes.dex', 'assets/ru.zip', 'assets/en.zip', 'assets/spk.zip', 'lib/arm64-v8a/libvosk.so',
                'assets/ru-sentence.onnx', 'assets/ru-vocab.txt', 'lib/arm64-v8a/libonnxruntime.so',
                'lib/arm64-v8a/libonnxruntime4j_jni.so',
                'lib/arm64-v8a/libjnidispatch.so'} <= set(apk.namelist())
        assert not any(n.endswith(('.pass', '.p12', '.env')) for n in apk.namelist())
    (tmp / 'voice.apk').replace(OUT / 'Luma.apk')
    print(OUT / 'Luma.apk')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--test', action='store_true', help='Run the Java tests and tool schema checks only')
    args = parser.parse_args()
    DEPS.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=DEPS) as work:
        build(Path(work), tests_only=args.test)
