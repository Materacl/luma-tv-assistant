"""Provision Luma on an Android TV device. Never put the key in argv, APK or a plaintext file."""
import argparse
import asyncio
import base64
import getpass
import json
from pathlib import Path
import re
import shutil
import sys
import warnings

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding, rsa
from tv_control import connect_box

ADB = shutil.which('adb') or str(Path(__file__).resolve().parents[1] / 'backups/tv-sdk/platform-tools/adb.exe')


async def provision(adb, secret):
    if not re.fullmatch(rb'sk-proj-[a-zA-Z0-9_-]{32,182}', secret):
        raise ValueError('Expected a project key')
    async with connect_box(adb, 'key') as box:
        challenge = json.loads(await asyncio.wait_for(box.recv(), 12))
        if 'public' not in challenge:
            raise RuntimeError('Keystore is unavailable')
        pub = serialization.load_der_public_key(base64.b64decode(challenge['public'], validate=True))
        if not isinstance(pub, rsa.RSAPublicKey) or pub.key_size < 2048:
            raise RuntimeError('Invalid device key')
        wrapped = pub.encrypt(secret, padding.OAEP(padding.MGF1(hashes.SHA1()), hashes.SHA256(), None))
        await box.send(json.dumps({'wrapped': base64.b64encode(wrapped).decode('ascii')}))
        result = json.loads(await asyncio.wait_for(box.recv(), 8))
        if not result.get('stored'):
            raise RuntimeError('Key was not stored')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial", help="Authorized device serial as shown by adb devices")
    args = parser.parse_args()
    if not sys.stdin.isatty():
        raise SystemExit('Run from a private interactive terminal')
    if not args.serial.strip() or args.serial.startswith('-'):
        parser.error('Invalid device serial')
    warnings.simplefilter("error", getpass.GetPassWarning)
    try:
        secret = getpass.getpass('OpenAI project key: ').strip().encode('ascii')
        asyncio.run(provision([ADB, '-s', args.serial], secret))
    except (ValueError, OSError, RuntimeError, getpass.GetPassWarning, asyncio.IncompleteReadError):
        raise SystemExit('Provisioning failed. Check the authorized device, Luma and the project key.') from None
    print('Luma key stored on Android TV')
