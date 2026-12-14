# WriteWell

A grammar and writing checker for **Windows, macOS and Android**, similar to Grammarly.
Select text in any app, open WriteWell, and get suggestions in four groups:

| Group | What it catches |
|---|---|
| **Spelling** | typos, misspelled words |
| **Grammar** | agreement, tenses, articles, punctuation |
| **Wording** | clearer, shorter or more natural phrasing |
| **Coherence** | unclear links between sentences, logic and flow |

Accept or dismiss each suggestion, or **Accept all**, then **Replace** to put the corrected
text back where it came from. You can also **Rewrite** the whole text (improve, more formal,
friendlier, shorter, simpler).

| Desktop pop-up | Desktop editor | Android pop-up | Android settings |
|---|---|---|---|
| ![](docs/screenshots/desktop-popup.png) | ![](docs/screenshots/desktop-editor.png) | ![](docs/screenshots/android-sheet.png) | ![](docs/screenshots/android-settings.png) |

## How it checks

WriteWell uses two engines and merges their results:

- **LanguageTool** (free, no account): spelling and grammar in 30+ languages. The public server
  allows about 20 checks per minute and 20 KB of text per check.
- **Claude** (optional, paid per use): all four groups, explanations, a short overall comment,
  and rewrites. Needs an Anthropic API key (see below).

Without a Claude key you still get spelling and grammar from LanguageTool.

## Install

Ready-made installers are built by GitHub Actions on every push
(repository → **Actions** → **WriteWell** → latest run → **Artifacts**; you need to be signed in
to GitHub). Push a tag such as `writewell-v1.0.0` to publish them as a **Release** instead.

### Windows

1. Run `WriteWell-Windows.msi`. It installs for your user only (no admin rights).
   Windows SmartScreen may warn because the installer isn't code-signed: choose
   **More info → Run anyway**.
2. WriteWell starts in the system tray (the green ✓ icon near the clock).

### macOS

1. Open `WriteWell-macOS-Apple-Silicon.dmg` (M1/M2/M3/M4 Macs) or `WriteWell-macOS-Intel.dmg`,
   and drag WriteWell to Applications.
2. The app isn't notarized by Apple, so the first time **right-click → Open → Open**
   (or System Settings → Privacy & Security → **Open Anyway**).
3. Allow WriteWell in System Settings → Privacy & Security → **Accessibility** and
   **Input Monitoring**. Without them the shortcut and Replace can't work.
4. WriteWell lives in the menu bar (no Dock icon).

### Android (8.0 or newer)

1. Download `WriteWell-android.apk` on the phone and open it. Allow "Install unknown apps" for
   your browser or file manager when asked.
2. Open WriteWell once; the **Start** tab explains the options.

> Each GitHub build is signed with a temporary key unless you set up signing (see
> [Android signing](#android-signing)). To install a newer build over an older one, uninstall the
> old one first.

## Use it

### Windows and macOS: press Copy twice

1. Select text in any app (email, browser, Word, Slack…).
2. Press **Ctrl+C twice quickly** (on Mac **⌘C twice**).
3. The WriteWell pop-up opens next to the mouse with suggestions.
4. Accept what you like, then **Replace** (Ctrl/⌘+Enter) pastes the corrected text over your
   selection. **Copy** just puts it on the clipboard. **Esc** closes the pop-up.

Also: tray/menu-bar icon → **Check clipboard text**, or **Open WriteWell** to type or paste text
into the editor. Turn the double-copy shortcut off in Settings if it gets in your way.

### Android: from the selection menu in any app

1. Select text in any app (messages, email, browser, notes…).
2. In the menu that appears (Copy, Paste…) tap **⋮** or **More**, then **Check writing**.
3. Review the suggestions and tap **Replace** to put the corrected text back.

If the text can't be edited (a web page, for example) use **Copy**. Other ways:

- **Share** text to WriteWell from any app's Share menu.
- **Floating button** (optional, Settings): a small ✓ bubble appears when you select text in
  an editable field, for apps that don't show "Check writing" in their menu. It uses an Android
  accessibility service, so Android asks you to turn it on in Settings → Accessibility. On
  Android 13+ with a downloaded APK, first open WriteWell's App info → ⋮ → **Allow restricted
  settings**. The service only watches for text selection in editable fields; text is sent for
  checking only when you tap the bubble.

## Claude API key (optional)

1. Create a key at [console.anthropic.com](https://console.anthropic.com) → API keys, and add
   credit (pay-as-you-go).
2. Paste it in WriteWell → **Settings → AI checks with Claude**.
   On Windows/macOS you can leave the field empty if you already signed in with Anthropic's
   `ant auth login` or set `ANTHROPIC_API_KEY`.

The key is stored only on your device: Android keeps it in the app's private storage; desktop
keeps it in a settings file readable only by your user
(`%APPDATA%\WriteWell`, `~/Library/Application Support/WriteWell`, `~/.config/writewell`).

**Model and cost.** The default model is **Claude Opus 5.5** (best quality). Settings also offer
**Sonnet 5.5** and **Haiku 5.5**. As a rough guide, checking a short message costs about
2–5 cents with Opus 5.5, about half that with Sonnet 5.5, and well under a cent with Haiku 5.5;
longer texts and **Thorough** mode cost more. Check your real usage in the Anthropic Console.

**Fallbacks.** With Opus 5.5 and Sonnet 5.5, if Claude's safety filters decline a request,
the API automatically retries it on another model (Anthropic's server-side fallback, turned on
by default in WriteWell).

## Privacy

- Text is sent only when you ask for a check: to LanguageTool (`api.languagetool.org`, or your
  own server) and, if enabled, to Anthropic's API. Nothing is sent anywhere else, and WriteWell
  has no analytics.
- For full control, run your own LanguageTool server
  ([instructions](https://dev.languagetool.org/http-server)) and set its address in Settings.

## Limitations

- **Hebrew**: LanguageTool doesn't support it; with a Claude key, choose Hebrew in Settings →
  Language and Claude checks it. Russian, English and most European languages work with both.
- Some Android apps don't show **Check writing** in their selection menu (and some, like
  certain secure fields, block it). Use Share or the floating button there.
- Replace on desktop works by pasting into the app you came from; a few apps block simulated
  paste. Use Copy and paste yourself.
- Publishing to Google Play would need changes: Google restricts accessibility services to
  accessibility tools, so the floating button may not be allowed there.
- Built and tested on Linux (unit tests, Android UI tests with Robolectric, the desktop app in a
  virtual display). Not yet tested on real Windows, macOS or Android devices.

## Build from source

Needs JDK 17+ (21 recommended). For Android also the Android SDK (`ANDROID_HOME`, or
`sdk.dir` in `android/local.properties`).

```bash
cd writewell
./gradlew :core:test                 # engine tests
./gradlew :desktop:run               # run the desktop app
./gradlew :desktop:run --args="--demo"   # sample results, no network or key needed
./gradlew :desktop:packageMsi        # Windows installer (run on Windows)
./gradlew :desktop:packageDmg        # macOS disk image (run on a Mac)

cd android
./gradlew :app:testDebugUnitTest     # Android UI tests (no emulator needed)
./gradlew :app:assembleRelease       # app/build/outputs/apk/release/app-release.apk
```

### Android signing

To sign the APK with your own key (so updates install over each other):

```bash
keytool -genkeypair -v -keystore writewell.jks -alias writewell -keyalg RSA -keysize 4096 -validity 10000
```

Keep `writewell.jks` and its passwords safe and out of the repository. For GitHub builds, add
repository secrets `WRITEWELL_KEYSTORE_BASE64` (output of `base64 -w0 writewell.jks`),
`WRITEWELL_KEYSTORE_PASSWORD`, `WRITEWELL_KEY_ALIAS` and `WRITEWELL_KEY_PASSWORD`. For local
builds, set the same names as environment variables, with `WRITEWELL_KEYSTORE` pointing to the file.

## Project layout

| Folder | What's inside |
|---|---|
| `core/` | Checking engines (LanguageTool, Claude), merging suggestions, undo, settings. Plain Kotlin, with tests. |
| `ui-shared/` | Compose UI used by both apps: suggestion list, highlights, settings form. |
| `desktop/` | Windows/macOS/Linux tray app (Compose Desktop): shortcut, pop-up, paste-back. |
| `android/` | Android app: selection-menu action, Share target, floating button. Separate Gradle build. |

## License

MIT, see [LICENSE](LICENSE).
