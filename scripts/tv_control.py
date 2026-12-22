"""Android TV captions over a temporary adb socket and fixed, named TV actions."""
import asyncio
import contextlib
from datetime import datetime
import json
import re
import secrets
import struct
import subprocess as sp


async def run(*cmd, timeout=7):
    return await asyncio.to_thread(sp.check_output, cmd, timeout=timeout, stderr=sp.DEVNULL,
                                   creationflags=getattr(sp, 'CREATE_NO_WINDOW', 0))


class Box:
    """A signed length distinguishes raw PCM from UTF-8 session events."""
    def __init__(self, reader, writer):
        self.reader, self.writer = reader, writer

    async def send(self, data):
        if isinstance(data, bytes):
            if not (0 < len(data) <= 4800) or len(data) % 2:
                raise ValueError('Bad microphone frame')
            size = -len(data)
        else:
            data = data.encode('utf-8')
            size = len(data)
            if not 0 < size <= 2048:
                raise ValueError('Bad event')
        self.writer.write(struct.pack('>i',size) + data)
        await asyncio.wait_for(self.writer.drain(), 2)

    async def recv(self):
        size, = struct.unpack('>i', await self.reader.readexactly(4))
        if not 0 < abs(size) <= 262144:
            raise ValueError('Bad length')
        data = await self.reader.readexactly(abs(size))
        return data if size < 0 else data.decode('utf-8')

    def __aiter__(self):
        return self

    async def __anext__(self):
        return await self.recv()


@contextlib.asynccontextmanager
async def connect_box(adb,mode='talk'):
    if mode not in ('talk','network','key','verify'):
        raise ValueError('Bad mode')
    name = secrets.token_hex(12)
    port = writer = None
    try:
        await run(*adb, 'shell', 'am', 'start-foreground-service', '-n', 'io.github.materacl.luma/.Captions',
                  '--es', 'channel', name, '--es', 'mode', mode)
        port = int(await run(*adb, 'forward', 'tcp:0', 'localabstract:luma_' + name))
        for _ in range(32):
            try:
                reader, writer = await asyncio.open_connection('127.0.0.1', port)
                if await asyncio.wait_for(reader.readline(), 2) == b'LUMA2\n':
                    break
            except ConnectionError:
                pass
            if writer:
                writer.close()
            await asyncio.sleep(.075)
        else:
            raise ConnectionError('No Luma service')
        yield Box(reader, writer)
    finally:
        if writer:
            writer.close()
        if port:
            with contextlib.suppress(OSError, sp.SubprocessError):
                await run(*adb, 'forward', '--remove', f'tcp:{port}')


MEDIA = {'pause': 'Пауза', 'play': 'Воспроизведение', 'next': 'Следующее', 'previous': 'Предыдущее'}
KEYS = {'home': 'HOME', 'back': 'BACK', 'left': 'DPAD_LEFT', 'right': 'DPAD_RIGHT',
        'up': 'DPAD_UP', 'down': 'DPAD_DOWN', 'louder': 'VOLUME_UP', 'quieter': 'VOLUME_DOWN',
        'settings': 'SETTINGS'}
APPS = {'youtube': 'com.google.android.youtube.tv', 'smarttube': 'org.smarttube.stable',
        'kinopoisk': 'ru.kinopoisk.tv', 'kodi': 'org.xbmc.kodi', 'silo': 'org.siloserver.silo',
        'browser': 'org.mozilla.tv.firefox', 'nova': 'org.courville.nova', 'files': 'com.lonelycatgames.Xplore'}


async def action(adb, name):
    # No transcript, user text, model arguments, URLs or package IDs enter a shell command.
    async def shell(*args):
        return (await run(*adb, 'shell', *args, timeout=2)).decode('utf-8', 'replace')
    try:
        if name in ('date', 'time'):
            return datetime.now().strftime('%H:%M' if name == 'time' else '%d.%m.%Y')
        if name in MEDIA:
            await shell('cmd', 'media_session', 'dispatch', name)
            if name in ('pause', 'play'):
                expected = 'PAUSED' if name == 'pause' else 'PLAYING'
                for delay in (.14, .32):
                    await asyncio.sleep(delay)
                    state = await shell('dumpsys media_session | grep -E "active=|state=PlaybackState" | head -10')
                    match = re.search(r'active=true\s+state=PlaybackState \{state=(\w+)', state)
                    if match and match[1] == expected:
                        return 'На паузе' if name == 'pause' else 'Воспроизведение продолжается'
                return 'Команда отправлена, проигрыватель не подтвердил изменение'
            return MEDIA[name] + ' · команда отправлена'
        if name in KEYS:
            await shell('input', 'keyevent', 'KEYCODE_' + KEYS[name])
            return 'Нажата кнопка ' + KEYS[name]
        if name in ('mute', 'unmute'):
            state = await shell('dumpsys audio | grep -A 4 -m 1 "^- STREAM_MUSIC:"')
            status = re.search(r'Muted:\s*(true|false)', state)
            if not status:
                return 'Не удалось определить состояние звука'
            if (status[1] == 'true') != (name == 'mute'):
                await shell('input', 'keyevent', 'KEYCODE_VOLUME_MUTE')
            return 'Звук выключен' if name == 'mute' else 'Звук включён'
        if name in APPS:
            output = await shell('am', 'start', '-a', 'android.intent.action.MAIN',
                                 '-c', 'android.intent.category.LEANBACK_LAUNCHER', '-p', APPS[name])
            if 'Error' in output or 'Starting:' not in output:
                return 'Приложение недоступно'
            return 'Приложение запускается'
        return 'Команда недоступна'
    except (OSError, sp.SubprocessError):
        return 'Android TV не ответил'
