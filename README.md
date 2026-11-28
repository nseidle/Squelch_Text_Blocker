<img src="art/squelch-icon-1024.png" alt="Squelch icon" width="96" align="right">

# Squelch

I get a ton of business and political spam texts. Maybe I'm doing Android wrong, but Squelch is an app that tries to suppress the bleeps and bloops those texts set off.

It's free and open source. There's no central server and nothing is sent to any company. Everything lives on your phone, and you control all of it. Feel free to take it, tweak it, or even sell a new app based on this code. You just have to credit this project as the original source (see [License](#license)).

<p>
  <img src="docs/screenshots/main.png" alt="Main screen: recent texts with a Spam button, and texts Squelch quietly blocked" width="260">
  <img src="docs/screenshots/filter-rules.png" alt="Filter rules screen: allowed senders, reported senders, and how the spam model decides" width="260">
  <img src="docs/screenshots/learned-signals.png" alt="Filter rules screen: words and phrases learned from your reports" width="260">
</p>

*Left: every text Squelch sees; tap **Spam** on one that got through. Middle and right: the **Filter rules** screen, which shows exactly what Squelch is filtering on, including what it learned from your reports.*

## How it works

Android doesn't let regular apps filter text messages, so Squelch works through your notifications:

1. During setup, you set your messaging app's **Incoming messages** notifications to **Silent**. Your texts still arrive in your messaging app as normal.
2. Squelch reads each incoming message notification.
3. **Real texts:** Squelch alerts you with its own notification, following your ringer and Do Not Disturb settings. Reply and Mark as read still work, and there's a **Report spam** button.
4. **Spam:** Squelch removes the notification without a sound and lists the text under **Squelched Messages**. Tap **Not spam** if it got one wrong.

How Squelch decides what's spam:

- **Senders you mark Not spam** are always let through.
- **Senders you report** are always squelched.
- **Saved contacts** are never squelched unless you report them.
- **Blocked phrases** like "business loan" or "help your business" are always squelched. Add or remove your own.
- **Everything else** gets a score from a small spam model that runs on the phone. It starts from about 400 anonymized example texts and learns from every **Spam** and **Not spam** you tap. You can switch the built-in examples off and train your own model from scratch.

The **Message Filters** screen shows all of this: every rule, every phrase, and what the model has learned.

## Good to know

- **Android only.** Tested on a Pixel 4a (Android 14) with Google Messages.
- **If you uninstall Squelch, set Incoming messages back to a sound** in your messaging app first. Otherwise new texts will arrive silently.
- Your messaging app's unread count still goes up for spam. The message is still there; it just doesn't make noise.
- If you install the APK yourself (not from an app store), Android 13+ blocks notification access at first. Open Squelch's App info, tap **⋮**, then **Allow restricted settings**.

## Build it

There's no Play Store release yet. To build and install:

1. Open the `android/` folder in Android Studio (JDK 17, Android SDK 35).
2. Plug in your phone with USB debugging on and click **Run**. From the command line, `android/gradlew assembleDebug` builds `apk/Squelch.apk`.
3. Open Squelch and follow the three setup steps.

## Keeping your details out of the repo

The starter examples come from real spam, so it's easy to commit something personal by accident. A commit check blocks it:

1. Turn it on once per clone: `git config core.hooksPath .githooks`
2. List your private details (name, address, phone number, employer, town) in `.git/info/private-terms`, one per line. That file stays on your computer and is never committed.

Commits, and commit messages, that contain any of those terms are then refused.

## What's in here

| Path | What it is |
|---|---|
| `android/` | The app (Kotlin) |
| `android/tools/` | Scripts that build the anonymized starter examples |
| `.githooks/` | The commit check that keeps private details out |
| `art/` | App icon sources |
| `PROGRESS.md` | Design notes, decisions, and the roadmap |

## License

[MIT](LICENSE). You can use, change, and sell this code. Keep the copyright and license notice in your copy, so credit goes back to this project.
