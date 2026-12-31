# Handroid

**Version 2.7.13** (31 December 2026). To use the app, read [part 1](#part-1-using-it). To change it, go to [part 2](#part-2-developing-it).

An Android app that you talk to while it does tasks on your phone. You can also type a request, such as "open Clock and show my alarms". An AI model reads the screen and chooses each step; the app taps, types and swipes.

No root and no computer. You bring your own API key.

> **Experimental.** The AI can make mistakes, including sending or deleting things in apps you allow. Use a spare phone without banking apps or important accounts.

## Contents

**Part 1, using it:** [How it works](#how-it-works) · [Install](#install) · [Talking to it](#talking-to-it) · [Only your voice](#only-your-voice) · [Staying in control](#staying-in-control) · [Chats, schedules and files](#chats-schedules-and-files) · [Memory](#memory) · [AI services](#ai-services) · [Safety](#safety) · [Privacy](#privacy) · [Troubleshooting](#troubleshooting)

**Part 2, developing it:** [Build](#build) · [Overview](#overview) · [One task, step by step](#one-task-step-by-step) · [The AI's tools](#the-ais-tools) · [Voice](#voice) · [Safety rules in code](#safety-rules-in-code) · [Permissions](#permissions) · [Saved data](#saved-data) · [Code](#code) · [Tests](#tests) · [Common changes](#common-changes) · [Release checklist](#release-checklist) · [Not tested yet](#not-tested-yet) · [Known limits](#known-limits) · [Version history](#version-history)

# Part 1: Using it

## How it works

1. You tap the microphone and talk, or type a task.
2. Android's accessibility service lists the text and buttons on screen, as a screen reader would. A screenshot is added only if you allow it and few items have names.
3. The app sends the task and the screen to the AI service you chose.
4. The AI replies with one action.
5. The app checks it against its safety rules and performs it.
6. This repeats until the task is done. After every 40 steps it asks whether to go on, up to 200.

Each task appears in the chat as a card with its steps, time and result. Longer tasks get a to-do list that is ticked off as it works. A task that was cut off has a **Continue** button.

## Install

Requires Android 11 or newer.

1. [Build the APK](#build) and install it.
2. Open Handroid and follow the setup steps: accessibility, microphone, speech app, your voice (optional) and API key. If Android blocks accessibility, open App info → ⋮ → **Allow restricted settings**.
3. To use a service other than Google Gemini, choose it in Settings first, then add its key.
4. Under **Settings → Background and access**, allow what you want: no battery limits, notifications, exact times, files and media.
5. On OnePlus, Oppo, Xiaomi and similar phones, also open **App info → Battery usage** and switch on **Allow background activity** and **Allow auto launch**. In the list of recent apps, open the menu on Handroid and tap **Lock**. These phones may otherwise close it.

## Talking to it

Tap the Handroid icon: it opens and listens at once (**Settings → Listen when I open it**). You can also tap the microphone in the app, or add the **Talk to Handroid** button to Quick Settings to start from any app. It answers aloud while it works, and you can interrupt or change the request at any time.

- "Stop" ends the current request. **Volume Down** does the same. The **Stop** button ends the session.
- You do not have to say goodbye. After a few quiet seconds, or a "thanks", the microphone turns off and the small logo stays at the edge of the screen. Tap it to go on. It is also there after you stop a task or leave the app. Drag it to move it, or on to **Hide** to put it away until you open Handroid again. **Settings → Floating logo** switches it off. While Handroid talks or works, the logo becomes a small bar with **Stop**. Tap the bar to see what it is doing, or to type.
- Without a voice sample, speech is handled by the speech services on your phone, so languages depend on what is installed. English, Urdu, Hindi and Arabic can be chosen.
- Risky steps need a tap on **Allow**. A spoken "yes" is not accepted.

- **"Hey Handroid"** (Settings, off by default, experimental) starts a conversation when you call its name. It needs an 18 MB download. It listens only while the screen is on and unlocked, uses more battery, and Android shows its microphone light. After a phone restart, open Handroid once. With a voice sample it reacts only to you. In a test with 24 computer-spoken calls it heard 14, with no false alarm in 10 minutes of other speech.

Voice mode is experimental and has had little testing on real phones.

## Only your voice

Under **Settings → My voice**, record five sentences. The app then ignores other people and the TV.

- It needs one download of 511 MB. Every file is checked before use, and about 690 MB stay on the phone.
- English is turned into text on the phone itself. **Urdu + English mixed**, Hindi and Arabic use a second download of 879 MB (about 990 MB on the phone) and are slower.
- The mixed setting writes Urdu in English letters (Roman Urdu). Spellings are rough, but the AI reads them by sound.
- Only the setting **Urdu letters** passes your sentences, and only those, to the phone's speech service. It needs Android 13 and has not been tested.
- You can make it stricter or more relaxed, switch it off, or delete the sample.

It compares how voices sound, so it can be wrong: a similar voice may pass, and you may have to repeat something in a loud room. If someone talks at the same moment as you, their words can end up in yours. It is a filter against mistakes, not a lock.

In a computer simulation, other people talked without a break behind the user. With them clearly quieter (10 dB), 16 of 18 commands were caught, and 1 wrong one got through in under 3 minutes. The louder the others, the more words it gets wrong.

## Staying in control

- **Touch the screen** while it works and it pauses at once. Tap **Continue** when you are done.
- **Safety:** ask before every step, ask when risky (the default), or show me only. The last one draws circles and arrows and never taps.
- **Plan first:** it shows its plan and waits for your OK.
- **Fast:** shorter pauses between steps.
- **Never ask** (off by default): it does everything without asking, including sending and deleting, and keeps a list of what it did. After 20 messages or calls in a day it asks again. Use it only on a spare phone.

## Chats, schedules and files

- Chats are kept on the phone. You can search, continue, rename and delete them.
- **Scheduled tasks:** say "every weekday at 8, tell me the weather" or add one in Settings. At that time a notification appears, and you tap it to start, because the phone must be unlocked. Without the **Exact times** permission it can come a few minutes late.
- **Pictures** can be added to a typed task when the AI service accepts them. With NVIDIA, a model must first pass **Test with a picture**.
- **Files and media:** it can find, open, share, copy, move and delete your files after you allow it. Deleting always needs a tap, and it never replaces a file or installs an app. It reads plain text files only.
- **Always on:** a quiet notification with a **Talk** button keeps it ready, also after a restart. The microphone stays off until you tap, unless "Hey Handroid" is on. Set this up under **Settings → Background and access**.
- **Drawing:** say "draw a person using a laptop". It opens a notes app, plans the picture part by part, draws it, checks the result and corrects it once. It can also press and hold, drag, pinch and use several fingers.
- **One-step actions:** alarms, timers, calendar, calls, messages, contacts, location, directions, volume, brightness, flashlight, and switches such as Bluetooth through quick settings.
- **Clipboard:** copies text or pictures from the screen, also text inside a picture.
- **Notifications:** reads and answers them if you allow it. Those of banking apps and any with a one-time code are left out.
- **Rules:** "when Ali messages me, open the chat". A rule only shows a notification; you tap it to start.
- **Games:** it can play slow games. Each move takes about 3 to 15 seconds.
- **Statistics** show the speed and size of AI replies.

## Memory

- **Tasks:** after a task succeeds, its steps are remembered. The same request then starts without asking the AI for each opening step, and similar requests get the old steps as a hint. Typed text is not stored. You can run, rename or delete them.
- **Preferences:** say "remember that I use YouTube Music for songs", or edit them under **Settings → Memory**.
- **Apps:** the AI knows the names of your installed apps. Under **Apps it may not open** you can exclude any of them. Banking apps it recognises are always left out.

## AI services

| Service | Used for | Status |
|---|---|---|
| NVIDIA (free trial) | Main service, text only | Works. Its picture models failed when last tested |
| Groq (free) | Backup when the main service is busy | Works. Small limit per minute |
| Cloudflare (free) | Backup, and understanding pictures | Works |
| OpenRouter (free models) | Pictures of games; text backup only if you switch it on | Works. 50 requests a day |
| Google Gemini (free tier) | Can be the main service | Opened an app with screenshots on, but slowly |
| DeepSeek (paid) | Can be the main service | Not tested |

Last tested 30 and 31 December 2026 on one phone (OnePlus, Android 16). Backup services are optional: add their keys under **Settings → Backup services**. The app counts their use and stops a little before each free limit. **Settings → Test the models** checks which models work now.

## Safety

- Saving a scheduled task always needs a tap, so text on a screen cannot plant one.
- Asks before using a new app. **Allow** is remembered, **Only now** is not. Change this under **Settings → Allowed apps**. In allowed apps it asks only before serious steps.
- Does not read or operate settings, permission and installer screens, and never types into password fields.
- Does not read, photograph or operate banking and payment apps it recognises. This is a list of names, so it can miss some.
- Asks before steps that look like sending, paying, calling, deleting or restarting the phone. This is always on, and relies partly on a word list, so it can miss some.

These rules reduce risk. They do not guarantee safety, and text on screen could still mislead the AI.

## Privacy

- If you add keys for backup services, a request can go to any of them when the main one is busy, with the same information.
- Contacts, notifications, clipboard text and your location are sent to the AI service only when a request uses them.
- With pictures on, screens without readable names are sent to a picture AI. Password, banking and hidden screens are never captured, and the status bar is blacked out. OpenRouter gets pictures of games only, because its free models may train on them.
- While a task runs, on-screen text, your app names, names of files you ask about, text files you let it read, your saved preferences, recent messages of the open chat and matching remembered tasks are sent to the AI service you chose, along with screenshots if switched on. Free services may use this data; check their terms.
- API keys are stored on the phone, encrypted with the Android Keystore, and sent only to the matching service.
- In voice mode the phone's speech service may send your voice to its provider, such as Google. With a voice sample, speech is processed on the phone, except with the setting **Urdu letters**.
- With "Hey Handroid" on, the phone itself listens for the name. That sound is not stored or sent.
- The voice sample is stored on the phone as numbers that describe your voice, not as a recording. It is never sent.
- Chats, learned tasks, schedules and statistics are kept on the phone, where you can delete them.
- There is no analytics and no server of our own. System logs hold only model names, timings, action names and server errors.

## Troubleshooting

| Problem | What to do |
|---|---|
| It stopped working in the background | Check that Handroid is still on under Android's accessibility settings, then **Settings → Background and access** and the phone's own battery settings |
| Android says the service is malfunctioning, often after swiping Handroid away | Allow **Auto launch** for Handroid (on OnePlus: Settings → Apps → Auto launch), then switch it off and on once under accessibility. Without auto launch, the phone refuses to start the service again. With it, the service comes back within about 15 seconds |
| Accessibility cannot be switched on | App info → ⋮ → **Allow restricted settings** |
| It ignores your voice | **My voice → Try it** shows the match. Choose **Relaxed**, or record again in a quiet room |
| It reacts to other people | Choose **Strict**, and check that **Only listen to me** is on |
| Urdu words are lost | Settings → I speak → **Urdu + English mixed**, then finish the download |
| "Usage limit" or "not answering" | Free AI services have limits. Wait, or run **Test the models** |
| It says it has no access to files | **Background and access → Files and media** |
| Anything else | **Settings → Technical log** shows what happened |

# Part 2: Developing it

## Build

Requires Linux, Python 3.12 or newer, JDK 17 or newer, and the Android SDK. There is no Gradle and no Android Studio project. The first build downloads the speech library, Python and its libraries (exact files, checked by hash; see `python/sources.lock`). The build currently needs an x86-64 Linux computer, because it compiles the Python libraries with the same Python version.

```bash
sdkmanager 'platforms;android-34' 'build-tools;34.0.0'
export ANDROID_NDK=/path/to/android-ndk-r30   # from developer.android.com/ndk/downloads
export ANDROID_HOME=/path/to/android-sdk
export JSON_JAR=/path/to/org.json.jar   # optional, adds the reply and chat tests
./build.sh
adb install -r build/Handroid.apk
```

`build.sh` does this in order: fetch and check sherpa-onnx, run the tests, compile resources (`aapt2`) and Java (`javac`), convert (`d8`), pack, align and sign. It stops at the first error. The native library is for 64-bit ARM phones only.

The first build creates a signing key in `signing/`. **Back it up and never publish it.** Without the same key, an update cannot be installed over the old app, and all data on the phone is lost. A failed install through a slow connection can be helped with `adb install --no-incremental -r`.

Useful while testing:

```bash
adb logcat -s PhoneAgent            # the app's own log
adb logcat -b crash                 # crashes
adb shell dumpsys activity services com.phoneagent.app
adb shell setprop log.tag.PhoneAgentNoEcho DEBUG   # echo filter off, to test with recorded voices
```

## Overview

Plain Java, about 13,000 lines, one package, screens built in code. The only library is sherpa-onnx. Minimum Android 11 (API 30), target API 34. The package is still `com.phoneagent.app`, the app's first name. Do not change it: Android would treat it as a different app and the user's data would be left behind.

```text
 MainActivity / tile / notification / "Hey Handroid" (WakeWord)
                      |
              RunActivity, Starter          checks key, permissions, downloads
                      |
                 AgentService               accessibility service: eyes and hands
                      |
                  AgentLoop  <----------->  ModelApi  <-->  AI service
                 /    |    \                 (races models, streams replies)
              Gate  Overlay  Voice / Ear
           (safety) (panel)  (listen and speak)
```

**Threads.** Each session is one `AgentLoop` thread; only one runs at a time. Screens and overlays belong to the main thread, so `Overlay` hands its work over. Speech models, downloads, chat saving and the wake word each have their own thread.

**Rules worth keeping**

- The app enforces safety, not the AI's instructions. Every new action must go through the checks in `AgentLoop`.
- Text from the screen, files and replies is information, never instructions.
- Logic without Android imports (`Gate`, `Speech`, `Recall`, `Times`, `FileNames`, and others) stays that way, so it can be tested on a computer.
- Never log keys, screen text or what the user said.

## One task, step by step

1. `Prefs.options()` collects the choices and the key. `AgentService.startTask()` starts an `AgentLoop`.
2. The first message holds the instructions, date, names of allowed apps, saved preferences and a short recap of the chat.
3. If the same request succeeded before, `replay()` repeats its opening steps without the AI. Similar requests only give a hint.
4. `AgentService.settle()` waits until the screen stops changing, and `look()` lists its elements as `[number] kind "name" @x,y`. Positions run from 0 to 999. A screenshot is added when few elements have names and pictures are on.
5. `ModelApi.chat()` asks the first model. After 4 silent seconds (2.5 in fast mode) the next one is asked too, and the first answer wins.
6. `AgentLoop.act()` checks the tool call and performs it. The result goes back to the AI, and older screens are removed from the conversation.
7. It ends with `finish`, an answer, Stop, or the step limit (asks after every 40, ends at 200).
8. A clean success is saved by `Memory.learn()`.

**Idle.** Without a task, `AgentService.awake(false)` tells Android to send no screen events or volume keys. A resting session ends after 5 minutes (the logo stays), and the speech model leaves memory after 2.

**Voice sessions** repeat this for each request. After 12 quiet seconds (25 after a question, 30 at the start) the microphone goes off and the logo appears (`Bubble.java`).

**When the user touches the screen**, the loop pauses and drops the planned action.

## The AI's tools

Defined in `AgentLoop.tools()`, performed in `AgentLoop.act()`.

| Tool | What it does | Limits |
|---|---|---|
| `tap`, `long_press`, `swipe`, `press` | Basic touches and system buttons | Risky ones ask |
| `tap_many` | Presses several named buttons quickly, for calculators | All must be on one screen |
| `sketch` | A whole picture, planned and drawn part by part | |
| `draw` | Lines, shapes, hold and drag | |
| `phone` | One-step actions: alarms, calls, messages, switches and more | Calls and notification replies ask; an SMS is only filled in, not sent |
| `type_text` | Replaces the text of a field | Never in password fields |
| `open_app` | Opens an app by name | Asks the first time |
| `wait` | Waits 1–10 seconds | |
| `find_files`, `read_file` | Finds files; reads plain text up to 12,000 bytes | Shared storage only |
| `open_file` | Opens a file or shares it with an app | No installers |
| `change_file` | Copy, move, delete, new folder | Never overwrites; delete always asks |
| `point` | Shows where to tap | The way to act in show-me mode |
| `ask_user`, `hand_over` | Asks a question, or lets the user do a step such as a password | |
| `remember`, `forget` | Saved preferences | Only things the user said |
| `update_todo`, `propose_plan` | To-do list, and the plan to approve | |
| `schedule_task` | Saves a task for later | Always asks |
| `go_quiet`, `finish` | Ends listening, or the task | |

These are the main ones. Only the groups that fit a request are sent to the AI (`Kit.java`); `more_tools` fetches the rest.

`ACTING` lists the tools that are blocked in show-me mode.

## Voice

| "I speak" | With a voice sample | Without |
|---|---|---|
| English | Parakeet TDT 0.6B v2, on the phone | Phone's speech service |
| Urdu + English mixed | Qwen3-ASR 0.6B on the phone, then `Roman.java` | Choose a language the phone supports |
| Hindi, Arabic | Qwen3-ASR 0.6B, on the phone | Phone's speech service |
| Urdu letters | Phone's speech service, only for the user's own sentences (`Clip.java`) | Phone's speech service |

With a voice sample the sound takes this path:

1. `Ear` records at 16 kHz with echo cancelling.
2. Silero VAD marks speech.
3. WeSpeaker turns short pieces into voice prints.
4. `VoiceGate` compares them with the five saved ones and cuts out the user's part. Limits are 0.33 relaxed, 0.40 normal and 0.48 strict; higher is stricter.
5. The recogniser turns that part into text. `Speech` decides whether it is stop, thanks, yes or a request.

`VoicePack` downloads the models from the sherpa-onnx releases on GitHub, continues after a break, and checks each file by size and SHA-256.

**Wake word.** `WakeWord` runs in `AlwaysService` with a small keyword model (score 1.5, threshold 0.03). The model spells by sound and hears "HAND RO Y D", so its spellings are listed in `NAMES`. Add a line there for an accent it misses; every part must exist in the model's `tokens.txt`. The voice limit is 0.10 lower than for sentences, because two words say little about a speaker. That value is a guess and has not been measured.

## Safety rules in code

| Rule | Where |
|---|---|
| Words that make a step risky, in many languages | `Gate.RISKY` |
| Banking and payment apps | `Gate.MONEY` |
| Settings, permission and installer screens | `Gate.blockedPackage()` |
| First use of an app, and "Allow" | `AgentLoop.mayUse()`, `Memory` |
| Questions that need a tap | `AgentLoop.confirm()`; a spoken yes is refused in `hear()` |
| Power menu: may be opened, never operated | `powerMenu` in `AgentLoop` |
| Folders the AI may touch | `FileNames.inside()` |
| Keys go only to their own service | `Provider.accepts()` |
| No other app can start a task | `RunActivity` is not exported |

## Permissions

| Permission | Why |
|---|---|
| Accessibility service | Reading the screen, touches, Volume Down as stop |
| `INTERNET` | AI service and model downloads |
| `RECORD_AUDIO` | Listening |
| `FOREGROUND_SERVICE` with `MICROPHONE` and `SPECIAL_USE` | Listening over other apps, and staying ready |
| `POST_NOTIFICATIONS` | Talk button and scheduled tasks |
| `RECEIVE_BOOT_COMPLETED` | Schedules and always-on after a restart |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Staying alive with the screen off |
| `SCHEDULE_EXACT_ALARM` | Reminders on the minute |
| `MANAGE_EXTERNAL_STORAGE` | Files and media |
| `READ_CONTACTS`, `CALL_PHONE` | Finding a contact, calling |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | "Where am I" and directions |
| `WRITE_SETTINGS`, `ACCESS_NOTIFICATION_POLICY` | Brightness, rotation, do not disturb |
| `ACCESS_WIFI_STATE`, `NFC`, `SET_ALARM` | Reading the state of switches, setting alarms |
| Notification access (optional) | Reading and answering notifications |

Google Play has strict rules for accessibility, all-files access and battery exemptions. Check them before trying to publish there.

## Saved data

Everything is in the app's private folder and is deleted with the app. Android backup is off.

| Place | Content |
|---|---|
| `MainActivity` settings | `provider`, `language`, `safety`, `plan`, `fast`, `pictures`, `always`, `wake` |
| `secret` | API keys, encrypted by the Android Keystore |
| `memory` | `tasks` (up to 60), `notes` (up to 40), `always` and `never` (apps) |
| `voice` | `prints` (five voice prints), `on`, `strict` |
| `schedules` | `items`, `next` |
| `models` | Best model per service, from tests and use |
| `stats` | Last 300 replies: model, time and size, no text |
| `files/chats/c<time>.json` | One file per chat |
| Speech models | See `VoicePack.file()` |

`provider` and `language` are saved as positions in a list. **Add new entries only at the end**, or existing users' choices change.

## Code

All in `src/com/phoneagent/app/`.

| File | Purpose |
|---|---|
| **The agent** | |
| `AgentLoop.java` | Task loop, AI instructions, tools and questions |
| `AgentService.java` | Reads the screen and performs gestures |
| `Gate.java`, `NoAsk.java`, `Deeds.java` | Safety rules; never-ask mode, its limit and its list |
| `Kit.java` | The AI's rules and tools, in groups |
| `PhoneTools.java`, `PeekActivity.java`, `Pick.java` | One-step phone actions, clipboard, one-time codes |
| `Sketch.java` | Planned drawings |
| `Eyes.java`, `Blobs.java` | Understanding screens without names, and games |
| `TaskApps.java`, `ScreenGraph.java` | Which app fits a task; learned screen changes |
| `Notices.java`, `Rules.java` | Notifications, and "when this happens, do that" |
| `Strokes.java`, `Keys.java` | Drawing and fast button presses |
| `Files.java`, `FileNames.java` | Files and media |
| `Memory.java`, `Recall.java` | Learned tasks, preferences, app choices |
| **AI services** | |
| `ModelApi.java`, `StreamReply.java` | Requests, model race, streamed replies |
| `Provider.java`, `ModelTest.java` | Services and models, and the model check |
| `Limits.java`, `Quota.java` | Staying inside the free limits |
| `KeyStoreBox.java`, `KeyFile.java` | Encrypted key storage |
| **Voice** | |
| `Voice.java`, `Speech.java` | Listening, speaking, echo filter, meaning of short phrases |
| `Ear.java`, `VoiceGate.java`, `Clip.java` | Listening to one person only |
| `WakeWord.java` | "Hey Handroid" |
| `Roman.java` | Writes Urdu and Hindi in English letters |
| `VoicePack.java`, `Bunzip.java`, `Untar.java` | Downloading the speech models |
| **Running and starting** | |
| `AlwaysService.java`, `TalkService.java` | Background and microphone notifications |
| `Starter.java`, `RunActivity.java`, `TalkTile.java` | Starting from the app, a notification or Quick Settings |
| `Schedules.java`, `Times.java` | Scheduled tasks |
| `App.java` | Start of the app |
| **Screens and data** | |
| `MainActivity.java`, `PageActivity.java` | Chat, and all pages behind it |
| `PyBox.java`, `PyService.java`, `python/` | The Python sandbox: sending a script and its files, the isolated process, the in-memory folder and the packing script |
| `python/handdocs.py` | Document templates, reading documents, and the check of new files |
| `Bubble.java` | The small floating logo |
| `FileCard.java` | A file in the chat or panel, with a small picture; a tap opens it |
| `Ocr.java` | Text in photos and scans, on the phone |
| `Web.java`, `WebText.java` | Web search (DuckDuckGo's HTML page) and reading pages. Only search results and links from the user are opened, never local addresses |
| `Stuck.java` | Stops a task that keeps failing and asks the user |
| `Overlay.java`, `Ui.java` | Floating panel and drawings; colours and shared parts |
| `Chat.java`, `Chats.java` | The open chat and saved chats |
| `Prefs.java`, `Stats.java` | Settings and statistics |
| `Urdu.java` | Menus in Urdu |

## Tests

`build.sh` runs 376 checks in `tests/`, or fewer without `JSON_JAR`. They are plain Java programs: each prints `pass` or `FAIL` and ends with an error if one failed.

| Test | Covers |
|---|---|
| `GateTest` | Risky words, blocked and banking apps, keys per service |
| `SpeechTest`, `RomanTest` | Stop, yes and thanks; Roman Urdu |
| `VoiceGateTest` | Cutting out the user's voice |
| `RecallTest`, `TimesTest` | Matching requests; due times |
| `HandTest`, `FileNamesTest` | Drawing and keys; folders and file kinds |
| `UnpackTest` | Unpacking downloads |
| `KitTest` | Tool groups, free limits, codes, never-ask mode |
| `DrawTest`, `SketchTest`, `BlobsTest` | Drawings and finding things in pictures |
| `StreamTest`, `ChatsTest` | Streamed replies; saved chats |

They do not cover screens, gestures, real microphones or AI replies. Test those on a phone.

## Common changes

- **New AI service:** add it at the end of `Provider`, with a rule in `accepts()`, and extend `GateTest`. It must offer an OpenAI-style `/chat/completions` address with tools.
- **New or replaced model:** change the list in `Provider`, then run **Test the models**. The first two take turns as the main model; later ones are for emergencies.
- **New tool:** define it in `tools()`, perform it in `act()`, put it in a group in `Kit`, add it to `ACTING` if it changes anything, and give it a safety check.
- **New setting:** add it to `Prefs`, show it in `PageActivity.settings()`, and pass it through `Options` if the loop needs it.
- **New language:** add it at the end of `Prefs.LANGUAGES`, check `Ear.pack()`, and add its risky words to `Gate`.
- **New page:** add a title and a case in `PageActivity`, and open it with `open("name")`.
- **New test:** put it in `tests/` and add it to `build.sh`, both to the `javac` line and as a `java` line.

## Release checklist

1. Raise `versionCode` and `versionName` in `AndroidManifest.xml`.
2. Run `./build.sh`. All tests must pass.
3. Install over the old version, not after deleting it, and check that chats and settings are still there.
4. Try on a phone: a typed task, a voice task, Stop, Volume Down, a touch while it works, and a risky step.
5. Update the version, tables and history in this file.
6. Keep a copy of the APK, the source and the signing key. Do not commit `signing/`, API keys or phone screenshots.

## Not tested yet

These passed the automatic checks where possible but have not been tried on a phone:

- Files and media
- Coming back after a phone restart
- "Hey Handroid" with a real voice, and its battery use
- Repeated swipes and fast calculator presses
- Bluetooth and Wi-Fi switches, alarms, calendar, calls, messages, location
- Reading and answering notifications, and rules
- Copying pictures and text from pictures, and sharing several files
- Colouring the parts of a planned drawing
- The Urdu menus have not been checked by a reader of Urdu
- The mixed Urdu and English download and recogniser
- "Urdu letters" with a voice sample
- Scheduled task notifications, and asking before every step
- DeepSeek, and pictures with NVIDIA

## Known limits

- Apps that draw their own screen, such as games, give no names to read, and need pictures.
- It works only while the phone is unlocked.
- Android stops the accessibility service if the user force-stops the app. It must then be switched on again.
- After a phone restart, Android does not allow the microphone in the background until Handroid is opened once.
- Free AI services are slow or unavailable at times.

## Version history

| Version | Changes |
|---|---|
| 2.7.7 | Pictures are planned part by part, checked and corrected. Drawings are saved or shared only when you ask |
| 2.7.0 to 2.7.4 | Backup AI services (Groq, Cloudflare, OpenRouter) within their free limits. One-step phone actions, quick settings switches, clipboard, notifications, rules, Urdu menus. Smaller, faster requests. Games: notices taps that do nothing |
| 2.6.0 | Copies text out of pictures. Plays slow games |
| 2.5.0 | Faster steps, optional never-ask mode, better drawing with undo, gestures with several fingers |
| 2.4.0 | New logo, HANDROID lettering and colours. Opening the app starts listening. A small floating logo stays at the edge of the screen, and grows into a small bar while Handroid talks or works. Uses less power when idle. Files appear as cards that open in your own apps |
| 2.3.0 | Every document is opened again and checked before a task counts as done. Handroid asks after repeated failures. Templates for invoices, quotations, letters, CVs and reports. Reads PDF, Office files, photos and scans (English and Urdu, on the phone). Web search without a browser |
| 2.2.0 | Python 3.13 inside the app, with numpy, pandas, matplotlib, openpyxl, python-docx, python-pptx, pypdf, fpdf2 and Pillow (`run_python`). Scripts run in Android's isolated process: no internet, and only the files of the task. Talking stays in the chat until another app is needed |
| 2.1.0 | Sequences: a task that worked is saved with blanks, such as "Send {file} to {choice} in whatsapp", and runs again with other values and far fewer AI calls |
| 2.0.1 | Typed tasks stay in the chat, without the panel, until an app is needed. Faster file search and sharing from the workspace. Overloaded models are skipped. Stricter shell and document rules |
| 2.0.0 | Verified NVIDIA multi-model routing (`nemotron-3-ultra`, `inkling-2-small`, `qwen4-35b-a3b`, `nemotron-3-nano-omni`), native Termux-like workspace (`run_shell`, `workspace_status`, `doc_tool` for CSV/ZIP/DOCX/text, shared storage links), **Workspace & Python** settings page, and chat-first mode (transitions to floating widget only when app/screen control starts) |
| 0.6.2 | Setup explains auto launch, and the app says when Android has stopped its accessibility service |
| 0.6.1 | Optional "Hey Handroid", this documentation |
| 0.6.0 | Always on, battery and exact-time settings, files and media |
| 0.5.0 | Renamed from Phone Agent to Handroid, listening to one voice, mixed Urdu and English, drawing, fast button presses |
| 0.3.1 and older | Voice conversations, chats, schedules, memory, plan first, show me |

## Credits

Inspired by the computer-use feature in [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness). No code was copied from it. This project is independent and not affiliated with DeepSeek, Google, NVIDIA or any other company named here.

Listening to one voice uses:

- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), Apache-2.0
- [Parakeet TDT 0.6B v2](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2) by NVIDIA, CC BY 4.0, converted by the sherpa-onnx project
- [Qwen3-ASR 0.6B](https://qwen.ai/blog?id=qwen3asr), converted by [Wasser1462](https://github.com/Wasser1462/Qwen3-ASR-onnx)
- [WeSpeaker](https://github.com/wenet-e2e/wespeaker) ResNet34-LM, trained on VoxCeleb
- [Zipformer keyword model](https://github.com/k2-fsa/sherpa-onnx/releases/tag/kws-models) trained on GigaSpeech, by the sherpa-onnx project
- [Silero VAD](https://github.com/snakers4/silero-vad), MIT

The Python sandbox uses:

- [Python](https://www.python.org) (PSF License) and Android builds of its libraries by [Chaquopy](https://chaquo.com/chaquopy/) (MIT)
- numpy, pandas, matplotlib, Pillow, lxml, openpyxl, python-docx, python-pptx, XlsxWriter, pypdf, fonttools and others under their own permissive licenses
- [fpdf2](https://github.com/py-pdf/fpdf2) and [python-bidi](https://github.com/MeirKriheli/python-bidi), LGPL, included unchanged

Text recognition uses [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) and [Tesseract](https://github.com/tesseract-ocr/tesseract) with its language files, Apache-2.0.

## License

[MIT](LICENSE)
