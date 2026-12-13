# Squelch — Project Plan & Progress

_Last updated: 2026-10-15 · Current build: **v0.4.0** (build 4)_

## 1. Goal

**Squelch** is a free, **open-source (MIT)** Android app that **silently blocks** unwanted text messages: political ads and fundraising asks, business-financing spam, scams, and so on.

**It learns entirely on the phone.** Nothing is uploaded. There are no accounts and no server.

**How it works:**
- **Blocking:** known spam is blocked silently. Every message that gets through has a **Report spam** button.
- **Learning:**
  - Each report trains Squelch's on-device model.
  - Each "Not spam" correction un-trains it.
- **Day-one protection:** a **built-in starter model** gives every new install useful blocking from the start.
- **Community rules:** an optional, **download-only public rules file** shares community knowledge without sharing anyone's messages. See §3.

**Hard requirement:**
- **No notification of any kind for spam:** a message identified as spam must not notify the user in any way. That means no sound, no vibration, no heads-up pop-up, no status-bar icon, no lock-screen entry, and no screen wake.
- **Every setup:** this must hold for ringer on, vibrate only, silent, Do Not Disturb, and any per-app or per-conversation notification overrides.
- **Real messages unaffected:** legitimate messages must still notify exactly as the user's ringer and DND settings dictate.

---

## 2. The core Android constraint (read this first)

Android has **no public SMS-filtering API** for third-party apps. iOS has `ILMessageFilterExtension`; Android does not. That decides most of the architecture.

### Option A: NotificationListenerService "mute and re-alert" ✅ *Chosen; validated in Phase 0*
1. The user sets their SMS app's incoming-message notifications (Google Messages, Samsung Messages, and so on) to **Silent** in system settings.
   - The channel must be **Silent, not Off**. A channel that is turned off never posts, so Squelch would never see the message.
2. Squelch holds **Notification Access** (`NotificationListenerService`) and sees every incoming message notification (sender and text).
3. **Spam:** Squelch cancels the silent notification. Nothing notifies.
4. **Not spam:** Squelch posts its **own** notification on an alerting channel. It reuses the original notification's tap action and Reply/Mark-as-read actions, and adds **Report spam**. Android applies the user's ringer mode and DND to that channel automatically.

**Strengths:**
- ✅ Works with **RCS** as well as SMS/MMS. RCS never reaches third-party SMS broadcasts, so this is the only approach that covers it.
- ✅ No restricted Play Store permissions (no `READ_SMS` or `RECEIVE_SMS`).
- ✅ The user keeps their existing messaging app.

**Limitations and risks:**
- ⚠️ **Images:** MMS/RCS images aren't reliably available from notifications. Users can share an image message to Squelch through the **share sheet** (Option C).
- ⚠️ **If Squelch stops:** if it's killed or loses notification access, legitimate texts arrive silently. A health check and a warning are required.
- ⚠️ **Manual setup:** setup takes several manual steps, so onboarding must walk users through them one at a time (see Phase 1).
- ⚠️ **Restricted settings (Android 13+):** if the APK is installed from a downloaded file, notification access is blocked until the user goes to App info → ⋮ → **Allow restricted settings**. Play Store and F-Droid installs aren't affected. *(Hit in Phase 0 testing.)*
- ⚠️ **Hidden default SMS app (Android 11+):** package visibility hides the default SMS app unless the manifest declares `<queries>`. *(Hit in Phase 0; fixed in the prototype.)*
- ⚠️ **OTP redaction (Android 15+):** notifications containing one-time passcodes are redacted from listeners. Treat redacted content as "not spam" and re-alert.

**Remaining gaps:**
- **Per-conversation overrides:** a conversation marked "Priority" can override the silenced app channel. Squelch detects this: listeners can read each notification's effective importance. *(Detection is in the prototype since v0.3.0.)*
- **Unread badge:** the SMS app still stores the message, so its unread count may increase. **Accepted limitation.**
- **Brief visual window:** the silent notification exists for ~250 ms before cancellation (measured). It didn't reach a Garmin watch in testing. Other wearables are untested.

### Option B: Become the default SMS app 🚫 *Ruled out*
This project is a filter, not a messaging app. Option B would also lose RCS and need a full messaging UI.

### Option C: Share-sheet intake (supplement)
- **How:** long-press a message in the SMS app, tap **Share**, and pick Squelch. Squelch receives the text and/or image and treats it as a report.
- **Why:** this is the only reliable way to capture images without restricted permissions.

### Squelch never replies to senders
- **No "STOP" replies, ever:** a reply confirms the number is live.
- **No read receipts:** blocked messages are reviewed in **Squelch's** inbox, so Google Messages never opens them and never sends an RCS read receipt. Tapping through to Messages may send one, and the UI says so.
- **The only outgoing message is the optional carrier report to 7726** (§7). It goes to the carrier, not the spammer.

---

## 3. How blocking decisions are made (all on the device)

Everything runs locally. The **only** network use is the optional download of the public rules file.

**Layers, checked in order:**
1. **Allowlist:** contacts and numbers the user marked "Not spam" always get through.
2. **Personal blocklist:** senders the user reported, plus number **ranges** learned from reports.
3. **Learned classifier:** scores the message text.
   - **Starting point:** the built-in starter model.
   - **Personalization:** every Report spam / Not spam updates it on the phone.
4. **Public rules file (optional):** shared keywords, patterns, link domains, and number ranges.
5. **User controls:**
   - **Categories:** per-category toggles (Political / Financing / Scam / Other).
   - **Sensitivity:** a sensitivity setting.
   - **Blocked inbox:** shows **why** each message was blocked.

### What the samples show (110 real spam texts, Jul 2025 – Oct 2026)
- **Numbers rotate constantly:** **83 SMS came from 75 different numbers.** A blocklist of exact numbers barely helps.
- **Some numbers come in sequential ranges,** e.g. `+1202988xxxx` (×6) and `+1904533649x` (×5). Range patterns can help.
- **Content is highly templated:**
  - **Political fundraising:** "chip in", "special election", "Rush a donation", "flip the House", campaign link domains.
  - **Business financing:** "100k payback 112k", "I can wire in an hour".
- **Messages address the recipient by full name** ("Hi [first] [last]…"). Example data must be anonymized before it's shared.
- **23 of the 27 MMS contain images,** so image-only spam exists. OCR is a later addition.

### Learned classifier
- **Approach:** a lightweight linear text classifier (naive Bayes or logistic regression).
  - **Features:** words, character n-grams, link domains, and number-range patterns.
  - **Size:** trains in milliseconds on the phone, needs no ML library, and fits in a few hundred KB.
  - **TensorFlow Lite:** considered only if accuracy demands it.
- **Explainability:** every block shows its top reasons, e.g. *"chip in"*, *link: shawn-4ga.com*, *number range +1202988…*.
- **False positives cost more than missed spam:** the default threshold is conservative.
  - Blocked messages are always reviewable.
  - "Not spam" immediately allowlists the sender and retrains.

### Built-in starter model
- **Training data:** curated example messages, starting with the maintainer's 110 samples, **anonymized**:
  - recipient names, numbers, and addresses removed
  - tracking-link paths stripped down to the domain
- **Delivery:** the trained model ships inside the APK and is updated with app releases.
- **Not included:** your own flags are never bundled into it.

### Public rules file (optional, download-only)
- **What it is:** a versioned JSON file in the public GitHub repo. It contains keywords/regex patterns, link domains, number ranges, and starter-model weight updates.
- **No personal data:** it contains **no message content and no personal data**.
- **How the app gets it:**
  - **Schedule:** the app fetches it over HTTPS periodically, on Wi-Fi by default.
  - **Integrity:** it verifies a signature, so a hijacked URL can't push malicious rules.
  - **Settings:** users can turn updates off, or point the app at a **different rules URL** (self-hosting).
- **Contributions are voluntary and happen outside the app's data flow:**
  - **Where:** people submit anonymized examples or proposed rules through GitHub.
  - **Optional helper:** a later "Share example" button could open a pre-filled, redacted GitHub issue that the user reviews before sending.
  - **Review:** the maintainer curates and publishes.
- **License:** MIT, like the rest of the project (§4).

### Latency (measured, Pixel 4a)
- **Listener speed:** the listener sees a notification **~220 ms** after the SMS app posts it. Spam is cancelled at **~250 ms**.
- **Decision time:** the on-device check adds < 30 ms.
- **Spam never leaks:** the SMS app's channel is silent, so latency can't let spam make noise. It only delays legitimate alerts by ~¼ s.
- **No network in the hot path:** that sidesteps Doze network restrictions and keeps message content on the phone.

---

## 4. Infrastructure (no server)

| Need | Solution | Cost |
|---|---|---|
| Code, issues, releases | Public **GitHub** repo | $0 |
| Public rules file | Versioned file in the repo (raw URL or GitHub Releases), signed | $0 |
| Project page + privacy policy | **GitHub Pages** | $0 |
| Self-hosting | Any static HTTPS host can serve a rules file; the app has a "rules source URL" setting | — |
| Domain (optional) | See below | ~$10–20/yr |

- **Privacy policy:** essentially "Squelch collects nothing." Message processing and learning stay on the device. The only network request downloads the public rules file.
- **Distribution:** Google Play and **F-Droid**. F-Droid suits a tracker-free, open-source app. Play Integrity and device registration are no longer needed.
- **License:** **MIT** (`LICENSE` at the repo root). It covers the code, the rules files, and the starter-model data.
  - **Attribution required:** anyone may reuse Squelch for any purpose, including closed or commercial forks, as long as they keep the copyright and license notice.
  - **History:** the project was public domain (The Unlicense) until 2026-11-28.
- **Domain:** availability was checked 2026-10-15 via registry RDAP.
  - **Taken:** `squelch.app`, `getsquelch.app`, `squelch.com`, `squelchapp.com`, `squelch.org`, `squelch.dev`.
  - **Unregistered:** `squelchtexts.com/.org/.app`, `squelchspam.com/.app`, `squelchsms.app`, `getsquelch.com`, `usesquelch.app`, `squelchapp.org`. Some may still be premium-priced.
  - **Who registers:** the owner registers it personally, e.g. at Cloudflare Registrar or Porkbun.
  - **Timing:** hold off until the trademark check is done.
- **Superseded:** the earlier server plan (FastAPI/Supabase, uploads, moderation) was dropped on 2026-10-15. It's preserved in git history.

---

## 5. Roadmap & progress

### Phase 0: Research & prototype ✅ (mostly done)
- [x] Write the NotificationListener prototype (`android/`); test plan in `android/README.md`
- [x] Set up the toolchain (JDK 17, Android SDK 35, Gradle 8.10.2) and build the debug APK
- [x] Install on a test device: Pixel 4a, Android 14, Google Messages (USB adb)
- [x] Spam produces **no notification of any kind** with Google Messages set to Silent (2026-10-15):
  - [x] **Vibrate mode:** spam blocked silently; a normal message re-alerted
  - [x] **Ring mode:** spam silent; a normal message rang
  - [x] **Silent mode / DND:** normal messages followed the user's rules
  - [x] **Garmin watch:** did **not** buzz for spam
  - [ ] Unmuted baseline (Test 1): skipped, low value
- [x] Re-posted alert carries the original Reply action and opens the right conversation
- [x] Measured latency: ~220 ms to callback, ~250 ms to cancel. Google Messages posts on `bugle_default_channel` with 2 actions.
- [x] App name: **Squelch**
- [x] Icon: the **knob bubble** (v0.12.0): a squash-orange speech bubble that is also a radio squelch knob, pointer turned all the way down.
  - **Where:** adaptive launcher icon (with a themed monochrome layer), notification icon, and in-app header. Sources in `art/`.
  - **Earlier versions:** the noir lips and inverted Wi-Fi designs are in git history.
- [x] Version shown at the top of the app. Bump `versionCode`/`versionName` in `android/app/build.gradle.kts` for every build.
- [x] **Report spam** on every allowed message: blocks the sender, saves the message locally, dismisses both notifications (v0.3.0)
- [x] Detects when the SMS app isn't actually silent (warning in the log) (v0.3.0)
- [x] Guided first-run setup in the prototype (v0.5.0):
  - **One step per screen:** a step counter, title, why-text, and one button. Nothing else is visible until all 3 steps are done.
  - **Auto-advance:** each step advances when the user returns from Settings.
  - **Shortcut:** step 2 opens Squelch's own notification-access toggle directly.
  - **Extra help:** the "restricted settings" hint appears only if the user comes back without access.
  - **Re-check:** step 3 re-opens if a later message shows the SMS app still makes sound.
- [x] **Field failure fixed (2026-10-16, v0.9.0):** a full day of texts arrived with no notification from anyone.
  - **Cause:** Google Messages' notifications had been switched **Off entirely** at the app level, not set to Silent. Android then never posts them, so Squelch saw nothing.
  - **Why setup missed it:** step 3 assumed success when nothing was showing to check, and Android doesn't let one app see whether another app's notifications are off.
  - **Step 3 wording:** "keep Messages notifications on, set only Incoming messages to Silent", plus a "don't turn off all notifications" warning.
  - **Main-screen banner:** shows "Waiting for your next text to confirm…" until a silent Messages notification is actually seen.
  - **Watchdog job** (every 6 h, persists across reboots):
    - **Access revoked:** warns "Squelch is off".
    - **Listener dropped:** asks Android to reconnect the listener.
    - **Quiet day:** warns "Squelch hasn't seen a text in a day" after 24 h with no texts. The main screen then offers an "Open Messages settings" fix.
- [x] **Spam box** (v0.6.0):
  - **What's in it:** every blocked or reported message, with sender, time, text, and the reason ("Sender you reported", "Contains …").
  - **Not spam:** removes the message, unblocks the sender, and adds them to an allowlist that overrides all rules.
  - **Hand-editing removed:** the keyword and sender editors are gone. Blocks now come only from reports, plus (later) the learned model and the downloaded rules file. `TESTSPAM` remains as a built-in test rule.
- [x] Local git repo; `samples/` and `apk/` are ignored
- [x] Spam samples exported to `samples/` (findings in §3)
- [x] License decided: MIT (changed from The Unlicense on 2026-11-28 to require attribution)
- [ ] Test with Samsung Messages
- [ ] Trademark search for "Squelch": USPTO, Classes 9/42, plus a Google Play name check
- [ ] Package ID: still `com.politicaladblocker.prototype`. Choose the final one, e.g. based on the domain. Changing it installs as a separate app.

### Phase 1: Android MVP (Kotlin, Jetpack Compose)
- [ ] Project setup: Kotlin, Compose, Room (local DB), WorkManager (rules sync)
- [ ] **Guided setup, one step at a time:**
  - [ ] **One screen per step:** 1) allow Squelch's alerts, 2) notification access, 3) silence the SMS app.
  - [ ] **Progress:** each step's button disappears once that step is done.
  - [ ] **Nothing else until setup is complete:** no other settings or information is shown before the last step.
  - [ ] **Notification-access warning:** prepare the user for Android's alarming confirmation dialog. Include the "Allow restricted settings" hint for sideloaded installs.
  - [ ] **Verify silencing automatically:** confirm step 3 from the observed notification importance, not just a tap.
- [ ] NotificationListenerService: parse incoming SMS app notifications
- [ ] Decision engine: allowlist → personal blocklist → classifier → public rules
- [ ] Silent cancel for spam; re-alert for good messages, with **Report spam** on every one
- [ ] Blocked inbox: reasons shown, **Not spam** button (allowlists and retrains)
- [ ] Health monitor: warn if notification access is revoked or the listener dies *(prototype watchdog in v0.9.0; port to the MVP)*
- [ ] Share-sheet intake (text and images) as a report
- [ ] Carrier report setting, **on by default**: after a report, open Messages with a pre-filled forward to **7726**
- [ ] Complaint helper for **commercial** spam: pre-filled FTC/donotcall.gov complaint (see §7)
- [ ] Settings: categories, sensitivity, allowlist, 7726, rules updates on/off, rules source URL

### Phase 2: On-device learning & starter model
*Built in the prototype (v0.10.0, 2026-10-16). `TESTSPAM` is gone; Squelch now filters on the model.*
- [x] **Feature extraction** (`SpamModel.kt`):
  - **Text:** words and two-word phrases, after Unicode normalization, so 𝗯𝗼𝗹𝗱 text reads as plain text.
  - **Links:** domain, lookalike-hyphen domains, and the domain ending.
  - **Other:** dollar amounts, and the sender's number range or short code.
- [x] **Classifier:** naive Bayes over feature presence.
  - **Bias fixes:** counts are normalized per class, so long spam doesn't make common words look spammy, and the prior leans "wanted" (~10% spam).
  - **Noise filter:** features seen only once are ignored.
  - **Threshold:** block at ≥ 95%.
- [x] **Learning from the user:**
  - **Report spam:** teaches "spam" and blocks the sender.
  - **Not spam:** undoes any earlier spam lesson from that message, teaches "wanted", and allowlists the sender.
  - **Weight:** user lessons count 2× and are stored separately (`user_model.json`), so starter-model updates don't erase them.
- [x] **Saved contacts are never blocked by the model,** only by an explicit report.
- [x] **Explanations:** blocked texts show e.g. *Looks like spam (99%): "chip in", link to an4fl.com, lookalike link*.
- [x] **Anonymizer** (`tools/build-starter-corpus.ps1`):
  - **What it replaces:** names, street address, town (including inside domains), employer.
  - **Links:** cut back to the domain.
  - **Safety check:** the build fails if any redacted term survives.
- [x] **Starter dataset** (`app/src/main/assets/starter_corpus.tsv`): 360 messages.
  - **169 spam:** the 107 anonymized samples, plus hand-written fundraising from both parties, scams, and cold sales.
  - **191 wanted:** hand-written personal texts, codes, alerts, and reminders, including texts that mention money, ballots, and "chip in".
  - **Sources:** `tools/starter/`.
- [x] **Evaluation** (`SpamModelTest`, leave-one-out, so every text is scored by a model that never saw it):
  - **At the 95% threshold:** catches **86% of spam** (146/169) with **0 of 191 wanted texts wrongly blocked**.
  - **Political and financing spam:** caught almost entirely.
  - **Misses:** mostly one-off scam types (warranty, Medicare, "is this Linda?"). Reports teach these.
- [ ] Check the model on real incoming texts for a week; tune the threshold.
- [ ] (Later) OCR for image-only spam
- [ ] (Later) OCR for image-only spam

### Phase 3: Public rules file
- [ ] Rules format spec (JSON, versioned) and signing
- [ ] Publish in the public repo; app fetch on Wi-Fi with signature verification
- [ ] Contribution process (GitHub issues/PRs with anonymized examples) and curation workflow
- [ ] (Optional) "Share example" button that opens a pre-filled, redacted GitHub issue

### Phase 4: Launch
- [ ] Public GitHub repo with `LICENSE` (MIT)
- [ ] Privacy policy page (GitHub Pages): "collects nothing"
- [ ] Closed beta (Play internal testing track)
- [ ] Play Store listing, data safety form, notification-access disclosure
- [ ] F-Droid submission
- [ ] Public release

### Phase 5 (later): Unwanted calls
- [ ] `CallScreeningService` (Android 10+): Android **has** a real API for calls. It can silently reject or silence calls from unknown numbers without replacing the dialer.
- [ ] Share the classifier and blocklists with text blocking; add a "report this call" flow

---

## 6. Design principles

> "It's my phone, and I never gave you permission to contact me."

**Basic, no frills.** Squelch is minimalist, free, open source, and powered by the public. It blocks unwanted texts (and later calls) **regardless of political affiliation**.

**What that means in practice:**
- **Screens:**
  - **Setup first:** a step-by-step setup with nothing else visible until it's done.
  - **Then one main screen:** protection status, blocked count, the blocked inbox, and settings.
- **Look:**
  - **Components:** stock Material 3, the system font, Material You colors, automatic light/dark.
  - **Graphics:** the only artwork is the knob-bubble icon; its squash orange (`#F28C28`) is the app's accent color.
- **Private by construction:**
  - **No accounts, ads, analytics, trackers, or in-app purchases.**
  - **Nothing leaves the phone.**
  - **Works fully offline;** rule updates are optional.
- **Nonpartisan by construction:**
  - **Neutral categories:** Political, Financing, Scam, Other.
  - **No party lists:** no party- or candidate-specific lists; every campaign's texts are treated identically.
- **Plain language:** no legal claims we can't back up (see the do-not-call note in §7).
- **Transparent:** public code, and every blocked message shows *why* it was blocked.
- **Accessibility:** TalkBack labels, large-text support, sufficient contrast.

---

## 7. Questions

### Resolved (2026-10-15)
| Question | Answer | What it changes |
|---|---|---|
| Server or local? | **Local-first.** No uploads; on-device learning plus a built-in starter model plus an optional download-only public rules file | Server plan dropped; privacy policy is "collects nothing" |
| License | **MIT** (was The Unlicense until 2026-11-28) | `LICENSE` at the repo root; rules and data covered too |
| App name | **Squelch** | Trademark check and package ID still to do |
| Roles (blocker/reporter) | Moot: there are no uploads, so there's one mode for everyone | §1 |
| Make the content rules public? | Yes, the public rules file is open (MIT) | §3 |
| Hosting | No server. GitHub (repo, releases, rules file, Pages) | §4 |
| Auto-reply "STOP"? | **No.** Never respond. | §2 |
| 7726 carrier reporting | A setting, **on by default** | Note below |
| Monetization | **Free** | $0 infrastructure |
| Become the SMS app (Option B)? | **No** | Unread badge is an accepted limitation |
| Piggyback on Google Messages' "Report spam and block?" prompt? | **Not possible.** It's inside Google Messages; other apps can't intercept it or read the result. | Squelch's own **Report spam** button on every allowed message (done in v0.3.0). Still to check: whether Google's "suspected spam" label shows up in the notification data as a signal. |

**7726 note:**
- **No silent sending:** an app that isn't the default SMS app can't send texts silently, and Google Play restricts `SEND_SMS`.
- **In practice:** after a report, Squelch opens Google Messages with the spam text pre-filled to 7726, and the user taps **Send**.
- **Second step:** the carrier replies asking for the spammer's number, so Squelch copies the number to the clipboard.
- **Coverage:** AT&T, T-Mobile, and Verizon all support 7726.

### Do-not-call registry
- **No lookup:** the National Do Not Call Registry has no public lookup, and seller access is restricted to compliance scrubbing.
- **Political texts are exempt:**
  - The do-not-call rules cover **telemarketing**, meaning commercial sales calls and texts. The FCC confirmed in 2023 that they cover texts.
  - **Political, charitable, and survey messages are exempt.**
- **Where Squelch can help:** with **commercial** spam such as business-financing offers. A complaint helper can pre-fill **donotcall.gov** / **reportfraud.ftc.gov** reports. Users can note "my number is on the registry since [date]".
- **App copy:** the app can say "you didn't ask for this," but must not claim a political text violated the do-not-call list.

### Still open
- **Calls (Phase 5):** confirm they're in scope.
- **Domain:** register one, and which? Decide after the trademark check.
- **Trademark:** do a first-pass conflict search for "Squelch"? A paid clearance search by an attorney?
- **Notes inbox item "Change the …"** (below) is unfinished.

## 8. Decisions log
| Date | Decision | Reason |
|---|---|---|
| 2026-10-15 | Android only for v1 | Scope |
| 2026-10-15 | NotificationListener mute-and-re-alert (**confirmed by the prototype**: silent in every ringer mode and on a Garmin watch; reply and open work) | Only non-SMS-app approach that suppresses spam notifications and covers RCS |
| 2026-10-15 | Requirement: spam produces **no notification of any kind**, for every ringer and DND setup | Must work for all users |
| 2026-10-15 | Go/no-go decision on the device; no network in the hot path | Latency, Doze, privacy |
| 2026-10-15 | Free, minimalist, nonpartisan design (§6) | Project values |
| 2026-10-15 | Never reply to senders | Replies confirm a live number |
| 2026-10-15 | 7726 report: on by default, user taps Send | Non-SMS apps can't send silently |
| 2026-10-15 | Option B (become the default SMS app) ruled out | Filter only |
| 2026-10-15 | Do-not-call: no registry lookup; complaint helper for commercial spam only | No public API; political texts exempt |
| 2026-10-15 | Name: **Squelch**; noir side-profile icon | Owner's choice |
| 2026-10-15 | **Local-first pivot:** no server, no uploads; on-device learning plus a built-in starter model plus an optional download-only public rules file | Privacy; $0 to run; the samples show content patterns matter more than shared number lists |
| 2026-10-15 | **Public domain** (The Unlicense) for code, rules, and data | Owner's choice: "basically public domain" |
| 2026-10-15 | Report spam button on every allowed message | Google Messages' own spam prompt can't be hooked |
| 2026-11-28 | Keep "fully silent" (SMS app silenced, Squelch re-alerts); listener fails open on errors | Owner's choice over "leave Messages alerting, just dismiss spam" |
| 2026-11-28 | Recent messages list with a Spam button; Filter rules screen | Flag spam after the fact; show users exactly what's being filtered |
| 2026-11-28 | Icon: "knob bubble" (speech bubble + squelch knob turned all the way down), sources in `art/` | Replaces the inverted Wi-Fi icon |
| 2026-11-28 | **License changed to MIT** | Owner wants reuse and resale allowed, with attribution required |
| 2026-11-28 | Starter model v2: filler-word unigrams dropped; anonymizer removes names instead of writing "friend"; +36 real spam and +14 real wanted texts (from the owner's Archived and Spam folders, hand-anonymized) and +14 hand-written wanted texts. Leave-one-out at 95%: 88% of spam caught, 0/205 wanted blocked | "but", "friend", "like" were top spam signals: an anonymizer artifact and text-length bias |
| 2026-11-28 | Blocked phrases (defaults: business loan, legal fund, free roof checks, help your business), user-editable; switch to train the model without the built-in examples; "Forget what Squelch learned" | Owner wants some phrases blocked from day one, and users free to train their own model |
| 2026-11-28 | History rewritten to remove the maintainer's personal details; pre-commit and commit-msg hooks (`.githooks/`) block terms listed in the local, untracked `.git/info/private-terms`; corpus builder gained `-Phones` | Personal details had been committed as a script usage example and inside a sample text |
| 2026-11-28 | Main screen is three sections: Recent Messages (n), Squelched Messages (n), Message Filters, each its own screen | Simpler main screen |
| 2026-11-30 | The hand-anonymized real texts (36 spam, 14 wanted) were removed from the repo and its history before review; starter corpus is now 169 spam, 191 wanted. Leave-one-out at 95%: 86% of spam caught, 0/191 wanted blocked | Real texts are only added after the owner has reviewed them |
| 2026-12-11 | v0.14.0: main-screen icon opens About with a GitHub link; badge on it counts texts blocked since Squelched Messages was last opened | Launcher icons on Pixel can't show numbers without a notification |
| 2026-12-12 | Recent Messages keeps every text, blocked and allowed (a brief let-through-only version was dropped before release); reports from the alert and "Not spam" now update the text's label there | Owner wants the full picture in Squelch. Removing blocked texts from Google Messages itself isn't possible for a notification listener (no API; only UI automation via Accessibility would do it) |
| 2026-12-12 | v0.14.1: the badge's "last seen" time starts at first run instead of 0 | After upgrading, the badge counted every text ever blocked |
| 2026-12-12 | v1.0.0 (build 22) prepared for Google Play: targetSdk/compileSdk 36; release signing read from an untracked `android/keystore.properties`; Play-style prominent disclosure with "Agree and continue" before notification access; privacy policy (`docs/privacy.md`); store listing text and graphics (`store/`); two corpus rows rewritten to drop a recipient's name and a pitch that described the maintainer's job | Play requires API 36 for new apps and an in-app disclosure for reading message content; the corpus rows were identifying |

---

## Notes inbox (owner's raw notes; integrated items marked)

A user must go through these steps:
* Must allow notifications,
Press 1. Allow the app for "Device and app notification". It's a big confirmation. → *Phase 1 guided setup*

App review:
* Change the app name to "Squelch" → *done (v0.2.0)*
* Add a version so I can monitor the changes. Let's put it at the top for now. → *done (v0.2.0)*
* I'd like a female lips icon art with a finger in front of the lips. Like 1950s noir. But just black and white. Make the lips and finger a side profile view. → *done (side profile in v0.4.0)*
* Once we grant access to notifications, make the button go away. Help the user progress and succeed one step at a time. Don't show any other settings or info until the user has completed all steps → *Phase 1 guided setup*
* Register for a trademark → *Phase 0, open*
* When a text message is allowed through, but is suspicious, the android os pops up a window that says 'report this message as spam and block?'. Can we either take over this pop up or piggy back on it so that our app can ingest the data for future blocking if the user presses 'report as spam'? → *answered in §7; Report spam button done (v0.3.0)*

Can squelch do anything for inbound spam phone calls?

Time to forget 'testspam', I want the system to work. Change it so that it is actively filtering incoming messages based on the example data and the user's feedback (marked as spam, etc).

Create a sub menu or view that allows a user to see how the filter works. For example, if I clicked on the button I Would see all the 