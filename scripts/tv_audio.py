"""On-demand sound for tv-screen.py. Nothing is written to a recording."""
import asyncio
import contextlib
import hashlib
import json
import math
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess as sp
import sys
import threading
import tv_control
from tv_control import run

ROOT = Path(__file__).resolve().parents[1]
DEPS = ROOT / 'backups/voice-deps'
sys.path.insert(0, str(DEPS / 'python'))
from websockets.asyncio.server import serve
from websockets.exceptions import ConnectionClosed

JAR = DEPS / 'scrcpy-server-v5.1'
SHA256 = '7adb82c9634e015df3b34d7eef44a2a0fde4cd2a5d302a886e438e47f15c1739'
FFMPEG = shutil.which('ffmpeg')
HIDDEN = getattr(sp, 'CREATE_NO_WINDOW', 0)


def inputs():
    if not FFMPEG or os.name != 'nt':
        return []
    try:
        listing = sp.run([FFMPEG, '-hide_banner', '-list_devices', 'true', '-f', 'dshow', '-i', 'dummy'],
                         capture_output=True, timeout=6, creationflags=HIDDEN).stderr.decode('utf-8', 'replace')
    except (OSError, sp.SubprocessError):
        return []
    names = re.findall(r'^\[dshow [^]]+\] "([^"\r\n]+)" \(audio\)', listing, re.M)
    return sorted(dict.fromkeys(names), key=lambda s: ('microphone' not in s.lower(), s.casefold()))


async def end_process(proc):
    if proc is not None and proc.returncode is None:
        with contextlib.suppress(ProcessLookupError):
            proc.kill()
        await proc.communicate()


async def playback(adb, client):
    # One short-lived server, one random abstract socket and one local forward per listener.
    # 'playback' + duplication keeps HDMI playing and respects app capture restrictions.
    if hashlib.sha256(JAR.read_bytes()).hexdigest() != SHA256:
        raise ValueError('Wrong scrcpy version')
    sid = f'{secrets.randbits(31):08x}'
    path = f'/data/local/tmp/tv-audio-{sid}.jar'
    port = proc = writer = None
    await run(*adb, 'push', str(JAR), path)
    try:
        port = int(await run(*adb, 'forward', 'tcp:0', 'localabstract:scrcpy_' + sid))
        proc = await asyncio.create_subprocess_exec(*adb, 'shell', 'CLASSPATH=' + path, 'app_process',
            '/', 'com.genymobile.scrcpy.Server', '5.1', 'scid=' + sid, 'video=false', 'audio=true',
            'audio_source=playback', 'audio_dup=true', 'audio_codec=raw', 'control=false',
            'tunnel_forward=true', 'raw_stream=true', 'cleanup=true', stdout=sp.DEVNULL,
            stderr=sp.DEVNULL, creationflags=HIDDEN)
        for _ in range(25):
            await asyncio.sleep(.14)
            if proc.returncode is not None:
                break
            try:
                reader, writer = await asyncio.open_connection('127.0.0.1', port)
                chunk = await asyncio.wait_for(reader.readexactly(7680), 4)
            except (ConnectionError, asyncio.IncompleteReadError):
                if writer:
                    writer.close()
                continue
            # 40 ms of 48 kHz stereo s16le per message. No file or recording buffer.
            while True:
                await asyncio.wait_for(client.send(chunk), 2)
                chunk = await asyncio.wait_for(reader.readexactly(7680), 4)
        raise RuntimeError('No playback')
    finally:
        if writer:
            writer.close()
        if port:
            with contextlib.suppress(OSError, sp.SubprocessError):
                await run(*adb, 'forward', '--remove', f'tcp:{port}')
        if proc:
            with contextlib.suppress(TimeoutError):
                await asyncio.wait_for(proc.wait(), 1.5)
            await end_process(proc)
        # scrcpy removes itself on start. Also clean the unique file on a failed launch.
        with contextlib.suppress(OSError, sp.SubprocessError):
            await run(*adb, 'shell', 'rm', '-f', path)


async def first_done(*coroutines):
    jobs = [asyncio.create_task(c) for c in coroutines]
    try:
        done, _ = await asyncio.wait(jobs, return_when=asyncio.FIRST_COMPLETED)
        for job in done:
            job.result()
    finally:
        for job in jobs:
            job.cancel()
        await asyncio.gather(*jobs, return_exceptions=True)


async def send(ws, **data):
    await ws.send(json.dumps(data, ensure_ascii=False))


def mic_args(device):
    # Keep latency low. A 6x gain below the compressor knee helps quiet desktop mics.
    return [FFMPEG, '-nostdin', '-loglevel', 'error', '-f', 'dshow', '-audio_buffer_size', '40',
            '-probesize', '32', '-analyzeduration', '0', '-i', 'audio=' + device,
            '-af', 'highpass=f=85,acompressor=threshold=0.075:ratio=6:attack=4:release=120:makeup=6,alimiter=limit=0.93:level=false:attack=2',
            '-ac', '1', '-ar', '24000', '-flush_packets', '1', '-f', 's16le', 'pipe:1']


async def microphone(device, client, pending):
    # DirectShow input is exclusively a device from our own list. No shell, no filenames.
    proc = await asyncio.create_subprocess_exec(
        *mic_args(device),
        stdout=sp.PIPE, stderr=sp.DEVNULL, creationflags=HIDDEN)
    try:
        floor = 115.
        consecutive = 0
        i = 0
        while True:
            chunk = await asyncio.wait_for(proc.stdout.readexactly(1920), 4)
            if i == 0:
                await send(client, recording=True)
            if pending.full():
                await send(client, error='Нет соединения. Микрофон выключен, буфер очищен.')
                return
            pending.put_nowait(chunk)
            samples = memoryview(chunk).cast('h')
            rms = math.sqrt(sum(x * x for x in samples) / len(samples))
            voiced = rms > max(390, floor * 3.2)
            if not voiced:
                floor = min(600., .965 * floor + .035 * rms)
            consecutive = consecutive + 1 if voiced else 0
            if i % 2 == 0:
                level = min(1., round(math.sqrt(max(0, rms - 60) / 2300), 3))
                await send(client, level=level, voice=consecutive>=2)
            i += 1
    except (asyncio.IncompleteReadError, TimeoutError):
        await send(client, error='Нет сигнала от микрофона. Выберите другой вход Windows.')
    finally:
        await end_process(proc)


async def heartbeat(client):
    # If the page freezes or goes away, stop collecting audio even on a half-open connection.
    while await asyncio.wait_for(client.recv(), 3.5) == 'visible':
        pass


async def uplink(pending, gateway):
    # Never discard the start of a phrase. Clear the initial backlog at up to 2.5x,
    # then block on new microphone frames. Only complete 40 ms frames are sent.
    while True:
        chunk = await pending.get()
        await gateway.send(chunk)
        if not pending.empty():
            await asyncio.sleep(.016)


async def replies(client, gateway, commands):
    async for item in gateway:
        if isinstance(item, bytes):
            await client.send(item)
            continue
        data = json.loads(item)
        if 'action' in data:
            commands.put_nowait(data['action'])
        elif any(k in data for k in ('input', 'text', 'ready', 'quiet', 'error', 'warning')):
            await send(client, **data)
            if 'error' in data:
                return


async def execute(client, gateway, adb, commands):
    while True:
        name = await commands.get()
        try:
            result = await asyncio.wait_for(tv_control.action(adb, name), 3.5)
        except TimeoutError:
            result = 'Android TV не подтвердил команду'
        await send(gateway, result=result)
        await send(client, result=result)


async def connect_live(client, pending, adb):
    async with tv_control.connect_box(adb) as box:
        commands = asyncio.Queue(maxsize=2)
        await first_done(uplink(pending, box), replies(client, box, commands),
                         execute(client, box, adb, commands))


async def talk(client, device, adb):
    pending = asyncio.Queue(maxsize=375)  # 15 s, 720 kB maximum during startup.
    try:
        await first_done(microphone(device, client, pending), connect_live(client, pending, adb),
                         heartbeat(client))
    finally:
        while not pending.empty():
            pending.get_nowait()


class AudioServer:
    def __init__(self, adb, host, prefix):
        self.adb, self.origin, self.prefix = adb, 'http://' + host, prefix
        self.devices = inputs()
        self.started = threading.Event()
        self.done = None
        self.thread = threading.Thread(target=self.worker, daemon=True)

    def start(self):
        self.thread.start()
        if not self.started.wait(6):
            raise RuntimeError('Local audio listener failed')
        return 'ws://' + self.host

    def stop(self):
        self.loop.call_soon_threadsafe(self.done.set)
        self.thread.join(6)

    def worker(self):
        asyncio.run(self.serve())

    async def serve(self):
        self.loop, self.done = asyncio.get_running_loop(), asyncio.Event()
        self.locks = {'playback': asyncio.Lock(), 'luma': asyncio.Lock()}
        async with serve(self.dispatch, '127.0.0.1', 0, origins=[self.origin], process_request=self.authorize,
                         close_timeout=1, open_timeout=4, max_size=128, max_queue=4,
                         compression=None, server_header=None) as server:
            self.host = '127.0.0.1:' + str(server.sockets[0].getsockname()[1])
            self.started.set()
            await self.done.wait()

    def authorize(self, conn, req):
        if (req.headers.get_all('Host') != [self.host] or req.headers.get_all('Origin') != [self.origin]
                or not any(req.path == self.prefix + name for name in self.locks)):
            return conn.respond(404, 'Not found\n')

    async def dispatch(self, client):
        route = client.request.path[len(self.prefix):]
        lock = self.locks[route]
        if lock.locked():
            return await send(client, error='Этот источник уже включён в другой вкладке.')
        async with lock:
            try:
                if route == 'playback':
                    await first_done(playback(self.adb, client), client.wait_closed())
                    return
                first = await asyncio.wait_for(client.recv(), 4)
                if not isinstance(first, str) or not re.fullmatch(r'start \d{1,2}', first):
                    return
                index = int(first.split()[1])
                if index >= len(self.devices):
                    return
                await talk(client, self.devices[index], self.adb)
            except Exception as exc:
                if isinstance(exc, ConnectionClosed) and client.close_code is not None:
                    return
                message = 'Потеряна связь с приложением Luma на Android TV.'
                if route == 'playback':
                    message = 'Звук ТВ недоступен. Включите его ещё раз.'
                elif isinstance(exc, sp.SubprocessError):
                    message = 'Нет связи с Android TV по ADB.'
                elif isinstance(exc, TimeoutError):
                    message = 'Истекло время ожидания. Микрофон выключен.'
                with contextlib.suppress(ConnectionClosed):
                    await send(client, error=message)
