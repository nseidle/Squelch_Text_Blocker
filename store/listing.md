# Google Play store listing

Text to paste into Play Console (Grow > Store presence > Main store listing). Limits: title 30
characters, short description 80, full description 4,000.

## App name (25)

Squelch: Spam Text Filter

## Short description (78)

Silence spam and political texts. Private, on your phone, free and open source.

## Full description

Tired of your phone buzzing for campaign fundraising, "business loan" offers and other junk texts?
Squelch keeps them quiet, so the only texts that make a sound are the ones you want.

HOW IT WORKS
Android doesn't let regular apps filter text messages, so Squelch works through notifications:
• During setup you set your messaging app's "Incoming messages" notifications to Silent. Your texts
  still arrive in your messaging app as usual.
• Squelch reads each incoming message notification and decides whether it's spam.
• Real texts: Squelch alerts you with its own notification, following your ringer and Do Not
  Disturb settings. Reply and Mark as read still work.
• Spam: Squelch dismisses the notification without a sound and lists the text under Squelched
  Messages, where you can review it.

YOU'RE IN CONTROL
• Tap Spam on a text that got through, and texts like it are silenced from then on.
• Tap Not spam on a text Squelch got wrong, and that sender always gets through.
• Senders shown by name (your saved contacts) are only silenced if you report them.
• Blocked phrases like "business loan" are always silenced. Add or remove your own.
• Everything else is scored by a small spam model that runs on your phone. It starts from a few
  hundred example texts and learns from every Spam and Not spam you tap.
• The Message Filters screen shows every rule, every phrase and what the model has learned.

PRIVATE BY DESIGN
• Everything happens on your phone. Squelch has no servers, no accounts and no internet permission.
• Your messages are never sent anywhere or shared with anyone.
• No ads, no tracking, no in-app purchases.
• Free and open source under the MIT license. Read the code on GitHub.

PERMISSIONS
• Notification access: needed to read incoming message notifications (sender and text) and to
  silence spam. Squelch only looks at notifications from messaging apps.
• Notifications: so Squelch can alert you when a real text arrives.

GOOD TO KNOW
• Works with Google Messages and Samsung Messages.
• Your messaging app's unread count still goes up for spam. The text is still there; it just
  doesn't make a sound.
• If you uninstall Squelch, set your messaging app's Incoming messages notifications back to a
  sound first, or new texts will arrive silently.

## Category and tags

- App category: Communication (alternative: Tools)
- Tags: Spam blocker, Messaging, Privacy

## Contact details

- Email: (required; a dedicated address for the app, not a personal or work one)
- Website: https://github.com/nseidle/Squelch_Text_Blocker
- Privacy policy: the GitHub Pages address of `docs/privacy.md` (filled in once the repo is public
  and Pages is turned on)

## App content answers (Policy > App content)

- Privacy policy: URL above.
- Ads: No, the app contains no ads.
- App access: All functionality is available without special access (no login).
- Content rating: questionnaire; no violence, sexual content, profanity, gambling or user-to-user
  sharing. Expected rating: Everyone / PEGI 3.
- Target audience: 18 and over (the app handles personal messages; not designed for children).
- News app: No.
- Data safety:
  - Does your app collect or share any of the required user data types? **No.**
  - Explanation for reviewers if asked: message text and sender are read from notifications and
    processed only on the device; nothing is transmitted off the device or passed to other apps.
- Government app: No. Financial features: None. Health: No.

## Graphics

- App icon: `store/icon-512.png` (512 x 512, 32-bit PNG)
- Feature graphic: `store/feature-graphic.png` (1024 x 500, no transparency)
- Phone screenshots: `store/screenshots/*.png` (1080 x 1920 or larger, 9:16)

## Release notes for 1.0.0

First release. Silences spam and political texts using filter rules and an on-device spam model.
