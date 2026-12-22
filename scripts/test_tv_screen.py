"""Desktop capture contract, without ADB or an actual screen."""
import runpy
import tv_language
import struct
import unittest
from pathlib import Path
from unittest.mock import patch

viewer = runpy.run_path(str(Path(__file__).with_name('tv-screen.py')))
adb = ['adb', '-s', 'demo']


class ViewerTests(unittest.TestCase):
    def test_localized_controls(self):
        for language, button, error in [('en', 'Talk to Luma', 'Command unavailable'),
                                        ('ru', 'Говорить с Luma', 'Команда недоступна')]:
            with patch.object(tv_language, 'language', language):
                page = tv_language.asset(viewer['HTML']).decode()
                script = tv_language.asset(viewer['HTML'].with_name('tv-audio.js')).decode()
                self.assertIn(f'<html lang="{language}">', page)
                self.assertIn(button, page)
                self.assertIn(button, script)
                self.assertNotIn('{{', page + script)
                self.assertEqual(tv_language.message('unsupported'), error)
                if language == 'en':
                    self.assertNotRegex(page + script, '[а-яА-ЯёЁ]')


    @patch('subprocess.check_output')
    @patch('subprocess.run')
    def test_android_without_vendor_tool(self, command, output):
        command.return_value.returncode = 1
        self.assertIsNone(viewer['scaled_size'](adb))
        png = b'\x89PNG\r\n\x1a\n' + b'payload' + b'IEND\xae\x42\x60\x82'
        output.return_value = png
        self.assertEqual(viewer['read_frame'](adb, None, (960, 540)), ('image/png', png))
        self.assertEqual(output.call_args.args[0], adb + ['exec-out', 'screencap', '-p'])
        output.return_value = png[:-1]
        with self.assertRaises(ValueError):
            viewer['read_frame'](adb, None, (960, 540))

    @patch('subprocess.check_output')
    @patch('subprocess.run')
    def test_scaled_capture(self, command, output):
        command.return_value.returncode = 0
        output.return_value = 'Physical size: 1920x1080\n'
        size = viewer['scaled_size'](adb)
        self.assertEqual(size, (1920, 1080))
        bmp = bytearray(54 + 8)
        bmp[:2] = b'BM'
        struct.pack_into('<ii', bmp, 18, 2, -1)
        output.return_value = bytes(bmp)
        self.assertEqual(viewer['read_frame'](adb, size, (2, 1)), ('image/bmp', bytes(bmp)))
        output.return_value = b''
        with self.assertRaises(ValueError):
            viewer['read_frame'](adb, size, (2, 1))
