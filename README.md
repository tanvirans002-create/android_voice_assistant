# Android Voice Assistant for Visually Impaired Users

An Android accessibility service, written in Kotlin, that lets people with low or no vision use common phone features by voice. Press **Volume Up three times** from any screen, speak a command, and the app carries it out and responds with spoken feedback.

## Features

- **Hands on one button:** a Volume Up triple-press starts listening from any app, so there is no on-screen button to find.
- **Open any installed app** by saying its name.
- **Search** YouTube, WhatsApp chats or the web.
- **Find a contact** and open the dialer with their number filled in.
- **Announces the app name** whenever the user switches apps.
- **Reads home-screen items aloud** when they are tapped or focused.

## Voice commands

| Say | What happens |
|---|---|
| `open whatsapp` | Opens the installed app whose name matches |
| `open youtube and search cats` | Searches YouTube for "cats" |
| `open whatsapp and search john` | Opens WhatsApp and searches chats for "john" |
| `search lo-fi` | Searches inside YouTube or WhatsApp if one is open, otherwise searches the web |
| `call john` | Finds the contact and opens the dialer. The user presses call |

## How it works

```mermaid
flowchart TD
    A[Volume Up pressed 3 times within 900 ms] --> B[onKeyEvent in the accessibility service]
    B --> C[SpeechRecognizer turns speech into text]
    C --> D[handleCommand picks the action]
    D --> E[Open app]
    D --> F[Search YouTube, WhatsApp or web]
    D --> G[Open dialer for a contact]
    E --> H[Text-to-Speech feedback]
    F --> H
    G --> H
```

- **App launching:** the service lists launchable apps through `PackageManager` and matches the spoken name against their labels.
- **YouTube and web search:** handled with Android intents.
- **WhatsApp search:** WhatsApp has no public search intent, so the service walks the on-screen accessibility node tree, taps the search button and types the query.
- **Repeat protection:** the same text or app name is not spoken again within about a second, because Android sends many accessibility events for one action.

### Main files

| File | Role |
|---|---|
| [`MyAccessibilityService.kt`](app/src/main/java/tanvir/packages/MyFirstApp/MyAccessibilityService.kt) | Listening, commands, app automation and speech output |
| [`MainActivity.kt`](app/src/main/java/tanvir/packages/MyFirstApp/MainActivity.kt) | Setup screen, built with Jetpack Compose |
| [`accessibility_config.xml`](app/src/main/res/xml/accessibility_config.xml) | Events and capabilities the service asks Android for |

## Permissions and privacy

| Permission | Why it is needed |
|---|---|
| Accessibility service | Detect the Volume Up shortcut, announce apps and items, and operate WhatsApp search |
| Microphone | Hear a command, only after the triple-press |
| Contacts | Look up a number for `call <name>` |

- Speech is processed by the phone's own speech recognition service, which may use the internet depending on the device.
- The app does not store or upload contacts, screen content or commands to any server of its own.
- `call` opens the dialer instead of placing the call, so a misheard name never rings someone by mistake.

## Tech stack

Kotlin, Android Accessibility Service, SpeechRecognizer, Text-to-Speech, Jetpack Compose. Minimum Android 7.0 (API 24), target API 33.

## Run it

**You need:** Android Studio with JDK 17, and a physical Android phone with a speech recognition service.

1. Clone the repo and open the folder in Android Studio.

   ```bash
   git clone https://github.com/tanvirans002-create/android_voice_assistant.git
   ```

2. Let Gradle sync, then run the app on your phone.
3. Tap **Grant Permissions** and allow microphone and contacts.
4. Tap **Open Accessibility Settings** and turn on **Voice Assistant**.
5. Press Volume Up three times quickly and say a command.

## Known limitations

- Commands follow fixed phrases in English and are not free-form.
- WhatsApp search depends on WhatsApp's current screen layout, so an update to WhatsApp can break it.
- Home-screen reading supports the Pixel, OnePlus and stock Android launchers.
- If several contacts match a name, the first match is used.
- There are no automated tests for the command logic yet.

## Author

Tanvir Ansari, [GitHub](https://github.com/tanvirans002-create)