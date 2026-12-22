# Set up Luma

## Installation

Download the ARM64 APK and `SHA256SUMS.txt` from the [latest release](https://github.com/Materacl/luma-tv-assistant/releases/latest). Compare the APK’s SHA-256 digest with the entry for that file. For example, on Windows use PowerShell.

~~~powershell
Get-FileHash .\Luma-1.7.1-arm64-v8a.apk -Algorithm SHA256
~~~

Open the APK in a file manager on the TV. To install from a trusted computer instead, use [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools). Connect your TV and approve debugging on the device. Replace `SERIAL` below with the identifier in the first column of `adb devices`.

~~~powershell
adb devices
adb -s SERIAL shell getprop ro.build.version.sdk
adb -s SERIAL shell getprop ro.product.cpu.abilist
adb -s SERIAL install -r Luma-1.7.1-arm64-v8a.apk
~~~

Check for SDK 33 or higher and `arm64-v8a` in the ABI list. Updates require the same signing certificate. If Android reports a signature mismatch, check the origin of both builds. Uninstalling erases local data, including enrolled profiles.

## Language

Luma starts in English unless you have already selected Russian for this app. Open **Luma**, press **Right**, then select **Language**. Choose English or Russian with the arrow keys and press **OK**. The two options are listed in their native languages. To return to English from Russian, look for the globe icon next to the language selector.

The selection is saved for Luma on this TV. It applies to the interface, local speech model, enrollment prompts, text-to-speech and GPT-Live. Both offline speech models come with the APK. Local spoken feedback requires a matching offline voice installed in Android. For an unclear English pause or unmute command, Luma can check up to four seconds of the same audio again on the TV. The temporary buffer stays in memory and is cleared after the command. Existing profile names and memories remain in the language you used to create them. You can change languages without enrolling again.

## Theme

Open Luma and press **Right**. Choose **Theme** below **Language**, select **Dark** or **Light** with the arrow keys and press **OK**. The settings panel changes immediately. Luma remembers your choice on this TV and uses it for conversations, captions and profiles. The default is **Dark**. The TV’s own menus and other apps keep their current appearance.

[Try both panel colors in the interactive preview](https://materacl.github.io/luma-tv-assistant/). Use the half-circle button below the sample scene. The preview does not contact the TV.

## Remote control

Open Luma from the app list. Press **OK**, grant microphone access and ask “What time is it?” If your TV lets you choose a voice assistant, select Luma in Android settings. Luma accepts the system actions `ASSIST`, `VOICE_ASSIST` and `WEB_SEARCH`. Some devices reserve the microphone button for system search. You can still start Luma from the app list.

For the conversation panel over other apps, allow Luma to display over other apps and enable screen control. **Back** ends a conversation. **OK** can also end a session started from the remote.

## GPT-Live

You can skip this section for [offline commands](../android-tv/assistant/src/Commands.java).

1. Check your OpenAI project’s [API limits](https://platform.openai.com/settings/organization/limits), balance and access to the models configured in [English](../android-tv/assistant/res/raw/live.json) and [Russian](../android-tv/assistant/res/raw/live_ru.json). Both configurations use the same models and tools. API usage can incur charges.
2. Connect your TV to the internet. Luma uses the network selected by Android.
3. Create a dedicated [project key](https://platform.openai.com/api-keys). Use Python 3.13 and ADB on a trusted computer. Run these commands in an interactive terminal from the repository root.

~~~powershell
python -m pip install -r scripts/requirements-key.txt
python -B scripts/luma_key.py SERIAL
~~~

Enter the key only at the hidden prompt. The helper retrieves the device’s public key and sends an encrypted value. Luma stores the ciphertext in private preferences and keeps the private key in Android Keystore. Run the same command to replace the project key. Disable debugging when you finish. Someone with full control of the TV may be able to use the stored credentials.

Open **Luma → Right → Mode → GPT-Live**. Press the microphone button, or open Luma and press **OK**. Speak immediately. Luma buffers up to 15 seconds of speech in RAM while connecting. You can interrupt a reply. After 15 seconds without speech or a spoken reply, Luma ends the conversation. Connection loss and service limits can also end a session.

## What leaves the TV

| Feature | Data that may be sent to OpenAI |
| --- | --- |
| GPT-Live | Your voice, requested action results and relevant context during a cloud conversation |
| Screen control | Visible labels, positions and focus when Luma uses a screen tool |
| Screenshots | Individual images when enabled and requested by a tool. One task may require several images. |
| Video audio | A short player clip when you ask for audio analysis and grant temporary Android access |
| Personal memory | Your name, selected preferences and a short recent topic when relevant |

Avoid using the assistant on screens with passwords, payment details or private information. Filters can miss sensitive content. Consider who else is in the room before sharing sound or images.

## Screen control and video audio

- **Right → Screen control** opens Android Accessibility settings. Enable **Luma · Screen control** to let Luma read windows, press controls, enter text and handle keys. The service stays authorized until you turn it off in Android.
- **Right → Screenshots on request → Allow on request** enables screenshots on supported devices running Android 14 or later. YouTube cards may need images if labels are missing. “Highlight the second video” moves focus. “Play the second video” also requests selection. Some apps block capture.
- **Right → Video audio** asks Android for temporary access for up to 30 minutes. Choose the next six seconds on request or an eight-second rolling buffer during conversations. Turn access off in the same menu. Player audio depends on the app’s capture policy.
- To switch YouTube profiles, say “Switch to the second YouTube profile.” Luma can select saved profiles. Use the remote for sign-in, PINs and account management.

## Profiles and memory

Use a remote whose microphone Android exposes as a separate audio input. Say “Luma, remember me” or select **Right → Luma profiles → Create profile**. Each person should enroll themselves. Give consent, confirm your name, read three short phrases and select **Remember me**. To link YouTube later, choose your profile and enter the name of an existing YouTube profile. Leave the field blank to unlink it.

Voice comparison happens on the TV. It can make mistakes. Do not rely on it to authorize purchases or authenticate a person.

**Choose by name** is optional and off by default. With voice recognition enabled, select **Luma profiles → Choose by name → Allow selection by name**. Say “It’s me, Alex” or “My name is Alex” using an existing Luma profile name. The name takes priority over voice matching until you introduce yourself again or end the session. A request to switch YouTube profiles alone does not change the Luma user.

**Anyone with the remote who knows a profile name can access its memory and YouTube link when this option is enabled.** End the conversation before handing over the remote.

Automatic memory can learn a lasting preference such as “I love jazz without vocals.” A single request to play jazz does not establish a preference.

| Goal | What to do |
| --- | --- |
| Skip a remark | Include “Don’t remember this” in the same turn |
| Review or remove memories | Ask “What do you remember about me?” Then say “Forget jazz” or “Forget everything” |
| Save only when explicitly asked | **Luma profiles → Your name → Memory → Turn off automatic memory** |
| Remove a voice profile and its memories | **Luma profiles → Your name → Delete** |
| Pause memory and keep stored facts | **Right → Memory → Pause** |
| Remove all local credentials, profiles and memories | **Right → Forget connection**. Revoke the API key separately with the provider. |

Shared memory is available before anyone creates a personal profile. Once personal profiles exist, shared entries are no longer used. A computer microphone cannot access personal memory. Short replies can keep an already recognized profile active.

Luma encrypts profile data and voice features using Android Keystore. It can rebuild the encrypted SQLite search index from stored entries. Search combines words, topics and local RuBERT-tiny2 embeddings. Word and topic matching remain available if the model times out. The last topic can be used for up to 24 hours. Deleting local entries does not retract information already sent during a conversation.
