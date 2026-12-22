# View Android TV on your computer

The optional viewer displays snapshots of your TV in a local browser tab. Luma’s remote works independently of the viewer. Use Python 3.13, ADB on your `PATH` and an authorized connection to your TV. The viewer uses Android’s `screencap` by default. When the firmware includes `screencatch`, the viewer can request one of two smaller frame sizes. Protected windows may be blank.

## View only

From the repository root, replace `SERIAL` with your device identifier.

~~~powershell
adb devices
python -B scripts/tv-screen.py --serial SERIAL --minutes 30
~~~

Open the printed URL in a browser or in Codex on this computer. The server listens only on `127.0.0.1`. Keep the link private because it grants access to the viewer and any features you enabled. Press Ctrl+C in the terminal to stop the server.

The viewer starts in English. Append `--language ru` for Russian controls. Luma’s voice and replies follow the [language selected on the TV](SETUP.md#language).

## Windows microphone and TV audio

1. Install FFmpeg with DirectShow support and add `ffmpeg` to your `PATH`.
2. To listen to TV audio, download `scrcpy-server-v5.1` from the [official scrcpy release](https://github.com/Genymobile/scrcpy/releases/tag/v5.1) and place it in `backups/voice-deps/`. The viewer checks its SHA-256 digest before use.
3. [Set up GPT-Live](SETUP.md#gpt-live) on the TV. To see the panel over the player, allow Luma to display over other apps.

~~~powershell
python -m pip install --target backups/voice-deps/python --require-hashes -r scripts/tv-requirements.txt
python -B scripts/tv-screen.py --serial SERIAL --audio --minutes 30
~~~

Select **TV audio** to listen in your browser. The picture updates in steps and can lag behind audio. Some players block capture.

**Talk to Luma** opens the selected Windows input through FFmpeg. This runs independently of browser microphone permissions. TV audio in the tab gets quieter while you speak and replies play on the computer. Headphones help prevent echo. Press **Esc** or hide the tab to end the conversation.

Only one conversation can run at a time. End any session on the TV remote first. Computer microphone sessions do not use voice matching or access personal memories.
