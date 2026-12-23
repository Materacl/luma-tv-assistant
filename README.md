# Luma · Voice assistant for Android TV

<a href="https://materacl.github.io/luma-tv-assistant/">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/conversation.png">
    <img width="840" src="docs/images/conversation.gif" alt="Luma displays a request for work music and replies that it is playing your favorite jazz. Open the interactive preview.">
  </picture>
</a>

[Try the interactive preview](https://materacl.github.io/luma-tv-assistant/) · [Still image](docs/images/conversation.png)

*The examples use scripted conversations and fictional profiles. The preview runs in your browser with the microphone off.*

Press the microphone button on your remote to talk to Luma. Press it again to end the conversation. You can pause a movie, find a video, ask about a scene or pick up a conversation from yesterday. Luma shows your words and its reply over the player. The clouds inside the orb move with your voice and Luma’s spoken reply. You can interrupt at any time.

**[Download the ARM64 APK](https://github.com/Materacl/luma-tv-assistant/releases/latest)** · [Set up GPT-Live](docs/SETUP.md#gpt-live) · [Build from source](docs/BUILD.md) · [Release notes](docs/releases)

Luma runs on **Android TV and Google TV with Android 13 or later and 64-bit ARM**. Screenshots require Android 14 or later. Remote buttons, microphone access and screen capture depend on your device and player.

## Get started

**All voice commands use GPT-Live.** You need internet access, an OpenAI project key and API access for the configured models. API usage may incur charges.

1. Download the APK and [install it on your TV](docs/SETUP.md#installation).
2. Create an [OpenAI project key](https://platform.openai.com/api-keys). Open Luma and choose **Enter API key** on the first screen. Type or paste it with a trusted keyboard, then choose **Save and enable GPT-Live**. [Full setup guide](docs/SETUP.md#gpt-live).
3. Press **OK**, allow microphone access and ask “What time is it?” Try “Pause the video” in a compatible player.
4. To change the key later, open Luma and press **Right → GPT-Live → Replace API key**. To assign a spare remote button, choose **Right → [Activation button](docs/SETUP.md#activation-button)**.

**Upgrading from 1.7.1 or earlier?** Existing keys and profiles stay on the TV. If you previously selected offline commands, choose **Enable GPT-Live with saved key** or enter a new key. Luma waits for you to enable cloud conversations.

**English is the default.** To switch to Russian, open **Luma → Right → Language → Russian**. The language picker shows each language in its own spelling. The choice applies to menus, speech recognition and replies without changing the TV language.

**Dark is the default theme.** Choose **Right → Theme → Light** for a pale panel with dark text and a blue focus highlight. The same choice applies to captions, settings and profiles.

<p align="center">
  <a href="docs/images/settings.png"><img src="docs/images/settings.png" width="49%" alt="Light settings panel with Activation button selected"></a>
  <a href="docs/images/profiles.png"><img src="docs/images/profiles.png" width="49%" alt="Luma profiles with Create profile, Voice recognition and Choose by name"></a>
</p>

*Preview of light settings and dark profiles. Select an image to enlarge it.*

## What you can ask

| Try saying | What you need |
| --- | --- |
| “Resume playback.” | A player that accepts Android media keys |
| “Find a live jazz concert on YouTube and play the second result.” | GPT-Live and screen control. Enable screenshots for cards without text labels. |
| “What’s happening in this scene?” | GPT-Live and screenshots. Video audio is optional. |
| “Luma, remember me.” | GPT-Live, a TV remote with a microphone and consent to create a profile |
| “We watch movies in Atlas.” | [Shared memory](docs/SETUP.md#shared-and-personal-memories) and automatic household learning |
| “Remember just for me that I prefer documentaries.” | An identified personal profile |
| “I love jazz without vocals.” Then “Play some music for work.” | GPT-Live, a personal profile and automatic memory |
| “Forget jazz.” | A unique match in the current memory |

## Conversations and privacy

[GPT-Live](docs/SETUP.md#gpt-live) uses your own OpenAI project key, model access and API balance. Cloud conversations send audio and selected context to OpenAI and may incur charges. Enter your key on the TV or use the [optional computer setup](docs/SETUP.md#optional-computer-setup). Only use a TV and keyboard you trust.

In **Luma profiles**, you can enroll your voice, link an existing YouTube profile and manage memory. Voice comparison and memory search run on the TV. For a typical recommendation, Luma selects up to five relevant facts within 420 characters.

“We usually watch movies in Atlas” can become a shared preference. “I like documentaries” stays with the identified speaker. Shared facts are available to guests and the optional computer client. Review, edit or delete them under **Right → Memory → Shared memories**.

**Choose by name** is off by default. When enabled with voice recognition, anyone with the remote can view and edit personal entries from the profile menu or use the profile’s memory and YouTube link by name.

Open **Right → [Updates](docs/SETUP.md#updates)** to check GitHub or pick a compatible APK. Luma asks before downloading. Android asks before installing.

Screenshots and player audio start off. Android’s accessibility service can read and interact with other apps. [Review permissions and data sharing](docs/SETUP.md#what-leaves-the-tv) before enabling these features on a shared TV.

## Guides

- [Installation, remote setup, profiles and memory](docs/SETUP.md)
- [Optional desktop viewer and Windows microphone](docs/DESKTOP.md)
- [Tests, builds, signing and release verification](docs/BUILD.md)
- [Android source](android-tv/assistant/src) and [tests](android-tv/assistant/tests)

## Feedback

[Report a bug](https://github.com/Materacl/luma-tv-assistant/issues/new?template=bug_report.yml) or [suggest a feature](https://github.com/Materacl/luma-tv-assistant/issues/new?template=feature_request.yml). Issues are public. Use example names and keep API keys, personal screen content and recordings out of reports.

Luma is released under the [MIT license](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md) for included libraries and models.
