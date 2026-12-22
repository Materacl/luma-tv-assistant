"""Offline tests. No microphone, network or TV is used."""
import asyncio
import json
from types import SimpleNamespace
import unittest
from unittest.mock import AsyncMock, MagicMock, patch

import tv_audio as audio
from websockets.datastructures import Headers


class AudioTests(unittest.IsolatedAsyncioTestCase):
    def test_device_names(self):
        listing = (b'[dshow @ 00] "Webcam" (video)\r\n[dshow @ 00] "Headset" (audio)\r\n'
                   b'[dshow @ 00] "Microphone (USB Audio)" (audio)\r\n')
        with patch.object(audio, 'FFMPEG', 'ffmpeg'), patch.object(audio.os, 'name', 'nt'), \
                patch.object(audio.sp, 'run', return_value=SimpleNamespace(stderr=listing)):
            self.assertEqual(audio.inputs(), ['Microphone (USB Audio)', 'Headset'])

    def test_origin_host_and_session(self):
        with patch.object(audio, 'inputs', return_value=[]):
            server = audio.AudioServer([], '127.0.0.1:8001', '/private/')
        server.host = '127.0.0.1:8002'
        server.locks = {'playback': None, 'luma': None}
        conn = MagicMock()
        conn.respond.return_value = 'denied'
        for origin, host, path, valid in (
                (server.origin, server.host, '/private/luma', True),
                ('http://example.org', server.host, '/private/luma', False),
                (server.origin, 'other.invalid', '/private/luma', False),
                (server.origin, server.host, '/other/playback', False),
                (server.origin, server.host, '/private/luma?device=0', False)):
            req = SimpleNamespace(path=path, headers=Headers([('Host', host), ('Origin', origin)]))
            self.assertEqual(server.authorize(conn, req) is None, valid)

    async def test_mic_stops_on_disconnect(self):
        proc = SimpleNamespace(returncode=None, stdout=asyncio.StreamReader(), kill=MagicMock(),
                               communicate=AsyncMock())
        proc.stdout.feed_data(b'\1\0' * 960)
        client, gateway = AsyncMock(), AsyncMock()
        pending = asyncio.Queue(375)
        connected = asyncio.Event()
        gateway.send.side_effect = lambda _: connected.set()
        with patch.object(audio.asyncio, 'create_subprocess_exec', return_value=proc) as start:
            await asyncio.wait_for(audio.first_done(audio.microphone('test', client, pending),
                                                    audio.uplink(pending, gateway), connected.wait()), 1)
            self.assertIn('audio=test', start.call_args.args)
        proc.kill.assert_called_once()
        proc.communicate.assert_awaited_once()
        gateway.send.assert_awaited_once_with(b'\1\0' * 960)
        self.assertEqual(json.loads(client.send.await_args_list[0].args[0]), {'recording': True})

    async def test_order_during_connection(self):
        samples = [bytes([n])*1920 for n in range(4)]
        pending = asyncio.Queue(375)
        for sample in samples[:3]:
            pending.put_nowait(sample)
        gw = AsyncMock()
        complete = asyncio.Event()
        transmitted = []
        async def send(sample):
            transmitted.append(sample)
            if len(transmitted)==1:
                pending.put_nowait(samples[3])
            if len(transmitted)==4:
                complete.set()
        gw.send.side_effect=send
        await asyncio.wait_for(audio.first_done(audio.uplink(pending,gw),complete.wait()),1)
        self.assertEqual(samples,transmitted)

    async def test_audio_transcripts_and_pause(self):
        client, gateway = AsyncMock(), MagicMock()
        gateway.send = AsyncMock()
        gateway.__aiter__.return_value = [b'\0\0', '{"text":"hello"}', '{"input":"пауза","interrupt":true}', '{"action":"pause"}']
        commands=asyncio.Queue()
        await audio.replies(client, gateway, commands)
        self.assertEqual(client.send.await_args_list[0].args[0], b'\0\0')
        self.assertEqual(json.loads(client.send.await_args_list[1].args[0]), {'text': 'hello'})
        self.assertEqual(json.loads(client.send.await_args_list[2].args[0]),{'input':'пауза','interrupt':True})
        done=asyncio.Event()
        gateway.send.side_effect=lambda _: done.set()
        with patch.object(audio.tv_control,'run',side_effect=[b'',b'active=true\n state=PlaybackState {state=PAUSED(2)']) as run:
            await asyncio.wait_for(audio.first_done(audio.execute(client,gateway,['adb'],commands),done.wait()),1)
            self.assertEqual(run.await_args_list[0].args, ('adb','shell','cmd','media_session','dispatch','pause'))
        self.assertEqual(json.loads(gateway.send.await_args.args[0])['result'],'На паузе')

    async def test_actions_are_fixed(self):
        with patch.object(audio.tv_control,'run') as run:
            self.assertEqual(await audio.tv_control.action(['adb'],'pause; reboot'),'Команда недоступна')
            run.assert_not_called()

    async def test_abort_discards_buffer(self):
        pending = []
        async def fake_mic(device,client,q):
            pending.append(q)
            q.put_nowait(b'early')
            await asyncio.Future()
        async def wait(*args):
            await asyncio.Future()
        async def disconnect(*args):
            await asyncio.sleep(.01)
        with patch.object(audio,'microphone',fake_mic), patch.object(audio,'connect_live',wait), \
                patch.object(audio,'heartbeat',disconnect):
            await asyncio.wait_for(audio.talk(AsyncMock(),'test',[]),1)
        self.assertTrue(pending[0].empty())


if __name__ == '__main__':
    unittest.main()
