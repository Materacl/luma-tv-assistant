# Set up Luma

[Install the APK](#installation) · [Enter your API key](#gpt-live) · [Set up a remote button](#activation-button) · [Check privacy settings](#what-leaves-the-tv)

**Luma uses GPT-Live for every voice command.** You need internet access, an OpenAI project key and access to the configured models. You can set up Luma entirely on the TV.

## Installation

Download the ARM64 APK and `SHA256SUMS.txt` from the [latest release](https://github.com/Materacl/luma-tv-assistant/releases/latest). Compare the APK’s SHA-256 digest with the entry for that file. For example, on Windows use PowerShell.

~~~powershell
Get-FileHash .\Luma-1.9-arm64-v8a.apk -Algorithm SHA256
~~~

Open the APK in a file manager on the TV. To install from a trusted computer instead, use [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools). Connect your TV and approve debugging on the device. Replace `SERIAL` below with the identifier in the first column of `adb devices`.

~~~powershell
adb devices
adb -s SERIAL shell getprop ro.build.version.sdk
adb -s SERIAL shell getprop ro.product.cpu.abilist
adb -s SERIAL install -r Luma-1.9-arm64-v8a.apk
~~~

Check for SDK 33 or higher and `arm64-v8a` in the ABI list. Updates require the same signing certificate. If Android reports a signature mismatch, check the origin of both builds. Uninstalling erases local data, including enrolled profiles.

## Updates

Open **Right → Updates → Check now** to compare your version with the latest stable GitHub release. Automatic checks are on by default. Opening Luma or its settings can check once per day. A failed check can be retried after an hour. **Check automatically** turns these checks on or off. Voice activation alone does not start a check.

Select **Download** to fetch the public APK. Luma checks the file against the SHA-256 digest on GitHub. You can also select **Choose APK from file** for a local update from a trusted source. Local files must have the same package name and signing certificate and a newer version and version code. Builds with a different application ID use the local option. Some TVs lack an APK picker. In that case, follow the computer installation steps above.

Android may ask you to allow Luma to request app installations. Return to Luma after granting access and confirm the update in the Android installer. You can revoke this permission afterward. Keep your existing installation to preserve your profiles and settings.

## GPT-Live

### Enter your key on the TV

1. On a device you trust, create a dedicated [OpenAI project key](https://platform.openai.com/api-keys). Check your [API limits](https://platform.openai.com/settings/organization/limits), balance and model access. The [English](../android-tv/assistant/res/raw/live.json) and [Russian](../android-tv/assistant/res/raw/live_ru.json) configurations use the same models. API usage may incur charges.
2. Open **Luma**. On the first screen, choose **Enter API key**. You can also press **Right → GPT-Live → Enter API key**.
3. Enter the complete key beginning with `sk-proj-`. Use a trusted keyboard that supports typing or pasting on your TV. If the on-screen keyboard covers the controls, press **Back** once to close it. Press **Down** to focus **Save and enable GPT-Live**, then press **OK**.
4. **Key saved** confirms local storage. Saving does not open the microphone or test the key against OpenAI. Press **OK** when ready, allow microphone access and ask “What time is it?” This first conversation checks access to the service.

<img src="images/setup.png" width="574" alt="The first Luma screen with Enter API key selected above Language and Luma settings">

**Already using Luma?** Updates preserve stored keys and profiles. If you previously chose offline commands, select **Enable GPT-Live with saved key** to start using cloud conversations. If you still see **Mode** or **Project key required** without an input field, install version 1.8 or later.

**Replace or remove a key** under **Right → GPT-Live**. The replacement field starts empty. **Remove API key** keeps profiles and memories. **Forget connection** also removes profiles and memories. Removing a key on the TV leaves it active in your OpenAI account. Revoke a lost or exposed key in the [API dashboard](https://platform.openai.com/api-keys).

**Use a trusted TV.** Luma masks input and stores the encrypted key in private app preferences. The private key used to decrypt it stays in [Android Keystore](https://developer.android.com/privacy-and-security/keystore). A keyboard can see what you type, and someone with full control of the TV may be able to use the key. Anyone who can start a conversation can incur charges. Review [OpenAI’s key safety guidance](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety) before using a shared device. Never post keys in issues or screenshots.

### Optional computer setup

If entering a long key on your TV is difficult, use Python 3.13 and ADB on a trusted computer. Connect the TV as described under [Installation](#installation). From the repository root, replace `SERIAL` with your device identifier.

~~~powershell
python -m pip install -r scripts/requirements-key.txt
python -B scripts/luma_key.py SERIAL
~~~

Enter the project key only at the hidden prompt. The helper uses the TV’s public key to encrypt it, sends the encrypted value and enables GPT-Live. Run the same command to replace the key. Disable debugging when you finish. Reopen Luma to see the new status.

## Language

Luma starts in English. Choose **Language** on the first screen or press **Right → Language**. Select English or Russian and press **OK**. The choice applies to menus, profile setup and spoken replies on this TV. Existing profiles and memories keep their original language.

The bundled Vosk models support local voice matching and name dictation during profile setup. Voice commands go to GPT-Live. Spoken enrollment prompts depend on an installed Android voice for the selected language.

## Theme

Open Luma and press **Right**. Choose **Theme** below **Language**, select **Dark** or **Light** with the arrow keys and press **OK**. The settings panel changes immediately. Luma remembers your choice on this TV and uses it for conversations, captions and profiles. The default is **Dark**. The TV’s own menus and other apps keep their current appearance.

[Try both panel colors in the interactive preview](https://materacl.github.io/luma-tv-assistant/). Use the half-circle button below the sample scene. The preview does not contact the TV.

## Remote control

If Android lets you choose a voice assistant, select Luma in system settings. Luma accepts `ASSIST`, `VOICE_ASSIST` and `WEB_SEARCH`. Some devices reserve the microphone button for system search. You can always open Luma and press **OK** after [setup](#gpt-live).

For the conversation panel over other apps, allow Luma to display over other apps and enable screen control. Press the **microphone button** once to start and again to stop, including while Luma is connecting or speaking. A [spare button](#activation-button) works the same way. If Android intercepts the second press, use **Back** or **OK**. Luma buffers up to 15 seconds of speech in RAM while connecting. You can interrupt a reply. After 15 seconds without speech or a spoken reply, Luma ends the conversation. Connection loss and service limits can also end a session.

## Activation button

To add a shortcut when the usual microphone button is missing or reserved, use a spare button that Android delivers to Luma.

1. Open Luma and press **Right → Activation button**.
2. If prompted, select **Open Accessibility settings**. Enable **Luma · Screen control** only if you accept the [access it grants](#screen-control-and-video-audio). Return to Luma and open **Activation button** again.
3. Select **Choose a button**. Press a spare button, such as a color button, **Guide** or **Info**, within 20 seconds. Check the detected name and select **Use this button**. Press **Back** to cancel.
4. Try the button from another app. To undo the change, choose **Right → Activation button → Restore default**.

<img src="images/settings.png" width="480" alt="Activation button under GPT-Live in Luma settings">

The shortcut replaces the selected button’s usual action while screen control is active. It applies to remotes sending the same Android key code. Luma saves the assignment without keeping a key history. Navigation, power, volume and typing keys cannot be assigned. If nothing is detected, try another button. Some remotes only supply microphone audio when you use their dedicated microphone button. A shortcut can open Luma even when the remote cannot supply audio.

## What leaves the TV

| Feature | Data that may be sent to OpenAI |
| --- | --- |
| GPT-Live | Your voice, requested action results and relevant context during a cloud conversation |
| Screen control | Visible labels, positions and focus when Luma uses a screen tool |
| Screenshots | Individual images when enabled and requested by a tool. One task may require several images. |
| Video audio | A short player clip when you ask for audio analysis and grant temporary Android access |
| Personal memory | Your name, selected preferences and a short recent topic when relevant |
| Shared memory | Relevant household facts, including in conversations with guests and the computer client |

Update checks contact GitHub for public release metadata. Downloads also contact GitHub’s asset service. These requests do not include your OpenAI key, profile, conversation or memory contents.

Avoid using the assistant on screens with passwords, payment details or private information. Filters can miss sensitive content. Consider who else is in the room before sharing sound or images.

## Screen control and video audio

- **Right → Screen control** opens Android Accessibility settings. Enable **Luma · Screen control** to let Luma read windows, press controls, enter text and handle keys. The service stays authorized until you turn it off in Android.
- **Right → Screenshots on request → Allow on request** enables screenshots on supported devices running Android 14 or later. YouTube cards may need images if labels are missing. “Highlight the second video” moves focus. “Play the second video” also requests selection. Some apps block capture.
- **Right → Video audio** asks Android for temporary access for up to 30 minutes. Choose the next six seconds on request or an eight-second rolling buffer during conversations. Turn access off in the same menu. Player audio depends on the app’s capture policy.
- To switch YouTube profiles, say “Switch to the second YouTube profile.” Luma can select saved profiles. Use the remote for sign-in, PINs and account management.

### Search inside an app

Open Search in a supported media app and say “Search here for Interstellar.” Luma can activate a TV text field that requires **OK** before typing. It checks the text before sending the search action. Say “Find” to see results and “Play” when you want to start playback.

If your app uses a custom keyboard or hides its search field from Android Accessibility, use the remote to open the field first. Some apps update results while you type and do not provide a separate search action.

## Profiles and memory

Use a remote whose microphone Android exposes as a separate audio input. Say “Luma, remember me” or select **Right → Luma profiles → Create profile**. Each person should enroll themselves. Give consent, confirm your name, read three short phrases and select **Remember me**. To link YouTube later, choose your profile and enter the name of an existing YouTube profile. Leave the field blank to unlink it.

Voice comparison happens on the TV. It can make mistakes. Do not rely on it to authorize purchases or authenticate a person.

**Choose by name** is optional and off by default. With voice recognition enabled, select **Luma profiles → Choose by name → Allow selection by name**. Say “It’s me, Alex” or “My name is Alex” using an existing Luma profile name. The name takes priority over voice matching until you introduce yourself again or end the session. A request to switch YouTube profiles alone does not change the Luma user.

**Anyone with the remote can view and edit personal entries when this option and voice recognition are on.** They can also access a profile’s memory and YouTube link by saying the name. End the conversation before handing over the remote.

### Shared and personal memories

Luma uses local English and Russian language rules to recognize household habits and personal preferences. A statement like “We watch movies in Atlas” can be learned for everyone. “I love documentaries” belongs to the identified speaker. A one-time request like “Play a documentary tonight” is not a lasting preference. In a recommendation, the current request takes priority, followed by the personal profile and then the household. An app preference is a hint for supported apps and does not add support for new apps.

Use “Remember for everyone that…” or “Remember just for me that…” to choose the destination. For a neutral request such as “Remember that Atlas is a movie app,” Luma asks who should use the fact. Reply “Everyone” or “Just for me.” If necessary Luma then asks for your profile name. Say “Don’t remember this” in the same turn to skip automatic learning.

**Shared facts are available to everyone on this TV, including guests and the computer client.** They can add, read and forget shared facts. Automatic household learning is on by default. Turn it off under **Right → Memory → Learn household habits**. Pausing Memory stops conversational reads and writes. Existing personal facts, earlier searches and conversation history are never copied into shared facts.

- **Right → Memory → Shared memories** lists the newest shared facts first. Select an entry to edit it or confirm deletion. You can also ask “What do you remember for everyone?”
- **Right → Luma profiles → Profile name → Memory → Manage entries** opens that person’s list when voice recognition and **Choose by name** are both enabled. Edits stay in the same list.
- “Forget everything” in a personal profile clears that profile’s memory. To clear the shared list by voice, explicitly say “Clear shared memory.” The settings option to clear shared memory also removes older pre-profile history.


To save a fact, say “Remember that I use Atlas for movies.” If Luma cannot identify you and **Choose by name** is enabled, it can ask which profile to use. Reply with the profile name, such as “Alex.” The request stays in memory on the TV for the next reply only, for up to 30 seconds within the same conversation. Cancel, change the subject or end the conversation to discard the pending request. Wait for confirmation before assuming it was saved.

If **Choose by name** is off, repeat the request in a longer phrase so Luma can match your voice. Check **Right → Memory** if saving is paused.

Automatic memory can learn a lasting preference such as “I love jazz without vocals.” A single request to play jazz does not establish a preference.

| Goal | What to do |
| --- | --- |
| Skip a remark | Include “Don’t remember this” in the same turn |
| Review or remove memories | Ask “What do you remember about me?” Then say “Forget jazz” or “Forget everything” |
| Save only when explicitly asked | **Luma profiles → Your name → Memory → Turn off automatic memory** |
| Remove a voice profile and its memories | **Luma profiles → Your name → Delete** |
| Pause memory and keep stored facts | **Right → Memory → Pause** |
| Remove all local credentials, profiles and memories | **Right → Forget connection**. Revoke the API key separately with the provider. |

A computer microphone cannot access personal memory. Short replies can keep an already recognized profile active. Earlier pre-profile history remains separate and is only accessible while there are no personal profiles.

Luma encrypts profile data and voice features using Android Keystore. It can rebuild the encrypted SQLite search index from stored entries. Search combines words, topics and local RuBERT-tiny2 embeddings. Word and topic matching remain available if the model times out. The last topic can be used for up to 24 hours. Deleting local entries does not retract information already sent during a conversation.
