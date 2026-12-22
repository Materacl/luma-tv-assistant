"""Loopback-only Android TV viewer. Audio and Luma are opt-in. No recordings."""
import argparse
import http.server
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import struct
import subprocess as sp
import threading
import time
import tv_language

ROOT = Path(__file__).resolve().parents[1]
ADB = shutil.which('adb') or str(ROOT / 'backups/tv-sdk/platform-tools/adb.exe')
HTML = Path(__file__).with_name('tv-screen.html')
FRAME_LOCK = threading.Lock()
# The optional vendor capture tool opens "1.bmp" by name. Pipe that directly to adb.
# A non-zero exit code is normal here, even on successful captures.
CAPTURE = """
umask 077
d=$(mktemp -d /data/local/tmp/tvframe.XXXXXX) || exit 1
trap 'rm -f "$d/1.bmp"; rmdir "$d"' EXIT
mkfifo "$d/1.bmp" || exit 2
timeout 5 cat "$d/1.bmp" & reader=$!
timeout 4 /vendor/bin/screencatch -t 1 -m -c 1 -p "$d" 0 0 %d %d %d %d >/dev/null 2>&1
wait "$reader"
"""


def scaled_size(device):
    try:
        if sp.run(device + ['shell', 'test', '-x', '/vendor/bin/screencatch'],
                  capture_output=True, timeout=4).returncode:
            return None
        info = sp.check_output(device + ['shell', 'wm', 'size'], timeout=6, text=True)
        match = re.search(r'Physical size: (\d+)x(\d+)', info)
        return tuple(map(int, match.groups())) if match else None
    except (OSError, sp.SubprocessError):
        return None


def read_frame(device, physical, size):
    if physical is None:
        png = sp.check_output(device + ['exec-out', 'screencap', '-p'], timeout=9, stderr=sp.DEVNULL)
        if not png.startswith(b'\x89PNG\r\n\x1a\n') or not png.endswith(b'IEND\xae\x42\x60\x82'):
            raise ValueError('Missing or incomplete Android screenshot')
        return 'image/png', png
    width, height = size
    data = sp.check_output(device + ['exec-out', CAPTURE % (*physical, width, height)],
                           timeout=9, stderr=sp.DEVNULL)
    if (len(data) != 54 + width * height * 4 or data[:2] != b'BM' or
            struct.unpack_from('<ii', data, 18) != (width, -height)):
        raise ValueError('Missing or incomplete TV frame')
    return 'image/bmp', data


class Viewer(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def send_data(self, kind, body):
        self.send_response(200)
        self.send_header('Content-Type', kind)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Referrer-Policy', 'no-referrer')
        self.send_header('X-Content-Type-Options', 'nosniff')
        self.send_header('Cross-Origin-Resource-Policy', 'same-origin')
        self.send_header('Permissions-Policy', 'camera=(), microphone=(), geolocation=()')
        self.send_header('Content-Security-Policy', "default-src 'none'; script-src 'unsafe-inline' 'self'; "
                         f"style-src 'unsafe-inline' 'self'; img-src 'self' blob:; connect-src 'self' {audio_origin}; "
                         "frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.headers.get("Host") != host or not self.path.startswith(prefix):
            return self.send_error(404)
        self.connection.settimeout(6)
        action = self.path[len(prefix):]
        if not action:
            return self.send_data('text/html; charset=utf-8', tv_language.asset(HTML))
        if action == 'audio.js':
            return self.send_data('text/javascript; charset=utf-8', tv_language.asset(HTML.with_name('tv-audio.js')))
        if action == 'sound' and self.headers.get('X-Luma-View') == '1':
            config = {'origin': audio_origin, 'microphones': audio.devices if audio else []}
            return self.send_data('application/json', json.dumps(config).encode())
        sizes = {'frame': (960, 540), 'detail': (1280, 720)}
        if action not in sizes or self.headers.get('X-Luma-View') != '1':
            return self.send_error(404)
        if not FRAME_LOCK.acquire(timeout=2):
            return self.send_error(429)
        try:
            mime, frame = read_frame(adb, physical, sizes[action])
        except (ValueError, OSError, sp.SubprocessError):
            return self.send_error(503)
        finally:
            FRAME_LOCK.release()
        try:
            self.send_data(mime, frame)
        except OSError:
            pass


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True, help='Authorized serial from adb devices')
    parser.add_argument('--minutes', default=90, type=int)
    parser.add_argument('--port', type=int, default=0)
    parser.add_argument('--audio', action='store_true', help='Enable on-demand TV audio and PC microphone sessions')
    parser.add_argument('--language', choices=('en','ru'), default='en', help='Viewer language (default: en)')
    args = parser.parse_args()
    tv_language.language = args.language
    if not args.serial.strip() or args.serial.startswith('-'):
        parser.error('Invalid device serial')
    adb = [ADB, '-s', args.serial]
    if sp.run(adb + ['get-state'], capture_output=True, timeout=6).stdout.strip() != b'device':
        raise SystemExit('Connect and authorize this device in adb before starting the viewer.')
    physical = scaled_size(adb)
    token = os.environ.get('LUMA_VIEW_SESSION') or secrets.token_urlsafe(24)
    if not re.fullmatch(r'[-_a-zA-Z0-9]{24,64}', token):
        raise SystemExit('Invalid session identifier')
    prefix = '/' + token + '/'
    deadline = time.monotonic() + 60 * args.minutes
    with http.server.ThreadingHTTPServer(('127.0.0.1', args.port), Viewer) as server:
        host = '127.0.0.1:' + str(server.server_port)
        audio, audio_origin = None, ''
        if args.audio:
            from tv_audio import AudioServer
            audio = AudioServer(adb, host, prefix)
            audio_origin = audio.start()
        print('http://' + host + prefix, flush=True)
        server.timeout = 1
        try:
            while time.monotonic() < deadline or (audio and audio.locks['luma'].locked()):
                server.handle_request()
        finally:
            if audio:
                audio.stop()
