"""Verify the official Luma build and prepare the three public release assets."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'android-tv/assistant'
SDK = Path(os.environ.get('ANDROID_HOME', ROOT / 'backups/tv-sdk'))
TOOLS = SDK / 'build-tools/36.0.0'
JAVA = Path(os.environ.get('JAVA_HOME', ROOT / 'backups/tv-jdk')) / 'bin'
EXE = '.exe' if os.name == 'nt' else ''
CERT = 'fd3f799834484414e70cd7cb7706e441ccf1daca14b6403080b042994e1c3c2b'
SECRETS = re.compile(rb'sk-(?:proj-|svcacct-)?[\w-]{30,}|gh[pousr]_\w{30,}|github_pat_\w{30,}|'
                     rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----')
SIGNATURES = {'META-INF/MANIFEST.MF', 'META-INF/VOICE.SF', 'META-INF/VOICE.RSA'}


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def inspect(apk):
    contents = {}
    with zipfile.ZipFile(apk) as z:
        require(len(z.namelist()) == len(set(z.namelist())), 'Duplicate APK entries')
        for name in z.namelist():
            if name in SIGNATURES:
                continue
            require(name in {'AndroidManifest.xml', 'classes.dex', 'resources.arsc',
                             'assets/ru.zip', 'assets/en.zip', 'assets/spk.zip', 'assets/ru-sentence.onnx',
                             'assets/ru-vocab.txt', 'assets/semantic-notices.txt', 'assets/ort-third-party.txt',
                             'res/raw/live.json', 'res/raw/live_ru.json', 'res/xml/locales.xml', 'res/xml/remote.xml', 'res/drawable/icon.xml',
                             'res/drawable/banner.xml'} or
                    re.fullmatch(r'res/drawable/\$(?:banner|icon)__[0-3]\.xml', name) or
                    re.fullmatch(r'lib/arm64-v8a/lib(?:vosk|jnidispatch|onnxruntime|onnxruntime4j_jni)\.so', name),
                    f'Unexpected entry in APK: {name}')
            data = z.read(name)
            if name.endswith(('.xml', '.dex', '.json', '.arsc')):
                require(not SECRETS.search(data.replace(b'\0', b'')), f'Potential credential in {name}')
            contents[name] = hashlib.sha256(data).hexdigest()
        require(len(contents) == 28, 'Incomplete APK')
        for name in ('res/raw/live.json', 'res/raw/live_ru.json'):
            require(z.read(name) == (APP / name).read_bytes(), f'Live config differs: {name}')
    return contents


def verify(apk, version, code):
    output = subprocess.check_output([JAVA / ('java' + EXE), '-jar', TOOLS / 'lib/apksigner.jar',
                                      'verify', '--print-certs', apk])
    certs = re.findall(rb'Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)', output)
    require(certs == [CERT.encode()], 'Unexpected signing certificate')
    subprocess.run([TOOLS / ('zipalign' + EXE), '-c', '-P', '16', '4', apk], check=True)
    metadata = subprocess.check_output([TOOLS / ('aapt2' + EXE), 'dump', 'badging', apk]).decode('utf-8')
    expected = f"package: name='io.github.materacl.luma' versionCode='{code}' versionName='{version}'"
    require(metadata.startswith(expected) and "native-code: 'arm64-v8a'" in metadata, 'APK metadata differs')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, default=ROOT / 'backups/Luma.apk')
    parser.add_argument('--compare', type=Path, required=True, help='Independent build from this source tree')
    args = parser.parse_args()
    require(not args.apk.samefile(args.compare), 'Provide two distinct builds')
    manifest = ET.parse(APP / 'AndroidManifest.xml').getroot()
    ns = '{http://schemas.android.com/apk/res/android}'
    version, code = manifest.get(ns + 'versionName'), manifest.get(ns + 'versionCode')
    require(re.fullmatch(r'\d+\.\d+(?:\.\d+)?', version), 'Expected a numeric release version')
    require((ROOT / 'docs/releases' / f'v{version}.md').is_file(), 'Missing release notes')
    target = ROOT / 'dist' / f'v{version}'
    target.mkdir(parents=True, exist_ok=True)
    apk = target / f'Luma-{version}-arm64-v8a.apk'
    checksum = target / 'SHA256SUMS.txt'
    notices = target / 'THIRD_PARTY_NOTICES.txt'
    require(not any(target.iterdir()), 'Use an empty output directory to avoid replacing release assets')
    verify(args.apk, version, code)
    require(inspect(args.apk) == inspect(args.compare), 'Build contents differ from public rebuild')
    shutil.copyfile(args.apk, apk)
    require(sha(args.apk) == sha(apk), 'Error copying APK')
    with zipfile.ZipFile(apk) as z:
        texts = [(ROOT / name).read_text(encoding='utf-8') for name in
                 ('LICENSE', 'THIRD_PARTY_NOTICES.md', 'licenses/Apache-2.0.txt')]
        texts.extend(z.read('assets/' + name).decode('utf-8-sig')
                     for name in ('semantic-notices.txt', 'ort-third-party.txt'))
    notices.write_text('\n\n'.join(texts), encoding='utf-8', newline='\n')
    sums = ''.join(f'{sha(p)}  {p.name}\n' for p in (apk, notices))
    checksum.write_text(sums, encoding='ascii', newline='\n')
    print(f'v{version} ({code}) verified, signed and matched to the independent build')
    print(sums, end='')


if __name__ == '__main__':
    main()
