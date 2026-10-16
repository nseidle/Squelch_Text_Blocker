# Unwanted Text Blocker — Project Plan & Progress

_Last updated: 2026-10-15_

## 1. Goal

A **free, open-source** Android app that lets users **silently block** and **flag** unwanted text messages (political ads and fundraising asks, business-financing spam, scams, and so on). Flagged messages (sender, text, images) go to a server. We analyze them there and use what we learn to improve blocking for everyone. See §6 for the design principles.

**One app, with an optional contributor mode:**

| Mode | Behavior | Data sent to server |
|---|---|---|
| **Everyone** (default) | Known spam is blocked silently. **Any user can flag** a message that got through. | Only messages the user flags (redacted). Optional "not spam" feedback. |
| **Reporter** (opt-in toggle) | Same as above, **plus** shares the messages that were blocked, so the shared rules learn faster | Flagged **and** blocked messages (redacted) |

_Per the answers in §7, there's no separate "blocker" role. Every user blocks and can flag; reporter is simply "also share what was blocked." This interpretation still needs confirming (see §7)._

**Hard requirement:** a message that matches a known spam pattern must **not notify the user in any way**. That means no sound, no vibration, no heads-up pop-up, no status-bar icon, no lock-screen entry, and no screen wake. This must hold for **every user setup**: ringer on, vibrate only, silent, Do Not Disturb, and any per-app or per-conversation notification overrides. Legitimate messages must still notify exactly as the user's ringer and DND settings dictate.

---

## 2. The core Android constraint (read this first)

Android has **no public SMS-filtering API** for third-party apps. iOS has `ILMessageFilterExtension`; Android does not. That decides most of the architecture. There are three ways to keep spam from notifying:

### Option A: NotificationListenerService "mute and re-alert" ✅ *Recommended for MVP*
1. The user sets the notification channel(s) of their SMS app (Google Messages, Samsung Messages, and so on) to **Silent** in system settings. Those notifications then post with no sound, vibration, or pop-up.
   - The channel must be **Silent, not Off**. A channel that is turned off never posts, so our app would never see the message.
2. Our app holds **Notification Access** (`NotificationListenerService`) and sees every incoming message notification (sender and text).
3. **Spam:** we cancel the silent notification and log it. Nothing notifies.
4. **Not spam:** we post our **own** notification on an alerting channel, re-using the original notification's tap action and reply action. Android applies the user's ringer mode and DND to our channel automatically, so ring, vibrate, and silent users all get their normal behavior.

**Requirement gaps to verify in Phase 0:**
- **Brief visual presence:** a silent notification may appear in the shade or status bar for a few milliseconds before we cancel it. The prototype logs how long this window is.
- **Screen wake and lock screen:** silent notifications shouldn't wake the screen, but this needs testing on each OEM.
- **Per-conversation overrides:** on Android 11+, a conversation the user marked as "Priority" or gave custom sound settings can override the muted app channel. Onboarding must check for and reset these.
- **Unread badge:** the SMS app still stores the message, so its icon badge or unread count may increase. Only Option B could prevent that, and Option B is ruled out, so this is an **accepted limitation**.

- ✅ Works with **RCS** as well as SMS/MMS, because RCS never reaches third-party SMS broadcasts and this is the only approach that covers it
- ✅ No restricted Play Store permissions (no `READ_SMS` or `RECEIVE_SMS`)
- ✅ The user keeps their existing messaging app
- ⚠️ We don't get MMS/RCS images reliably. Reporters attach images through the **share sheet** instead (see Option C).
- ⚠️ If our app is killed or loses notification access, legitimate texts arrive silently. We need a health check and a warning.
- ⚠️ Setup takes several manual steps (grant access, mute the channel), so onboarding has to walk the user through them.
- ⚠️ **Restricted settings (Android 13+):** if the APK is installed from a downloaded file, notification access is blocked until the user goes to App info → ⋮ → **Allow restricted settings**. Play Store and F-Droid installs aren't affected. Any direct-APK distribution (e.g. a beta from a website) needs this step in onboarding. *(Hit during Phase 0 testing, 2026-10-15.)*
- ⚠️ Android 15+ redacts OTP-containing notifications from listeners. That doesn't matter for spam, but OTP texts must still alert. Treat redacted content as "not spam" and re-alert.

### Option B: Become the default SMS app (full replacement)
- Only the default SMS app receives `SMS_DELIVER`, can write to the system block list (`BlockedNumberContract`), and fully controls notifications.
- ❌ It's a large build: we'd need a full messaging UI, MMS handling, group threads, and so on.
- ❌ **No RCS**, because third-party apps can't do RCS. Users would lose typing indicators, high-res media, and similar features.
- ❌ Google Play requires a Permissions Declaration for SMS permissions.
- 🚫 **Ruled out (2026-10-15).** This project is a filter, not a messaging app.

### Option C: Share-sheet reporting (supplement for reporters)
- A reporter long-presses a message in their SMS app, taps **Share**, and picks our app. We receive the text and/or images.
- This is the most reliable way to capture **images** without restricted permissions.
- Optional for a closed reporter beta distributed outside the Play Store: `READ_SMS` lets us pull MMS parts directly.

**Decision:** Build **A + C**. B is ruled out. If A proves unreliable on some phones, we document the limitation rather than building an SMS app.

### The app never replies to senders
- **No "STOP" replies:** the app never sends one, automatically or otherwise. A reply confirms the number is live.
- **No read receipts:** blocked messages are reviewed in **our** inbox, so Google Messages never opens them and never sends an RCS read receipt to the sender. Tapping through to the conversation in Messages may send one, and the UI should say so.
- **The only outgoing message is the optional carrier report to 7726** (see §7). It goes to the carrier, not the spammer.

---

## 3. How blocking decisions are made (on-device)

For blocker users, classification should run **on the phone**. Their message content should never leave the device by default.

1. **Sender blocklist**: numbers and short codes synced from the server (incremental, versioned).
2. **Content rules**: keyword/regex patterns synced from the server, e.g. "Reply STOP to opt out" + donation link domains, "pre-approved for $…".
3. **URL/domain blocklist**: fundraising and spam link domains (e.g. known P2P texting and donation redirect domains).
4. **(Later) On-device ML model**: a small TensorFlow Lite text classifier trained on reporter data and shipped as a downloadable model file.
5. **User controls**: per-category toggles (political / financing / scam / other), a personal allowlist, and a "review blocked" inbox.

> Spam senders rotate numbers constantly, especially political P2P platforms and 10DLC campaigns. **Content and URL signals will matter more than phone numbers.**

### Latency budget: text arrives → go/no-go decision

| Step | Local decision (recommended) | Server lookup, warm connection | Server lookup, cold connection or poor signal |
|---|---|---|---|
| SMS app receives the text and posts its notification | 50–300 ms (outside our control) | same | same |
| Our listener gets the callback | 5–50 ms est.; **~220 ms measured** (Pixel 4a) | same | same |
| Radio wake from idle (LTE/5G) | — | 0–100 ms | 50–200 ms |
| DNS + TCP + TLS handshake | — | 0 (connection reused) | 100–400 ms |
| Network round trip to a nearby region | — | 30–100 ms | 100–500 ms+ |
| Server lookup (indexed Postgres, or cache) | — | 5–20 ms | 5–20 ms |
| Decision on the device (hash set + keyword rules; small ML model adds 5–30 ms) | < 1–30 ms | same | same |
| **Total from our callback to decision** | **~10–80 ms** | **~50–250 ms** | **~300 ms–2 s, or fails** |
| With LLM classification on the server | — | +0.5–3 s | +0.5–3 s |

Notes:
- **With the "mute and re-alert" design, latency never leaks spam.** The SMS app's notification is already silent, so a slow decision only **delays the alert for legitimate messages**.
- **Doze and App Standby** can block our network access while the phone is idle, so a server-only design would fail exactly when the phone is asleep in a pocket.
- **Privacy:** a server lookup for blocker users would send their incoming numbers or content off the device.
- **Decision:** make the go/no-go decision **on the device** from the synced blocklist. The server is never in the hot path. An optional later extension: for *unknown* senders only, send a **hashed number** to the server with a ~1 s timeout and **fail open** (alert) if it doesn't answer, and cache the result locally.
- The prototype logs the "seen X ms after post" and "cancelled X ms after post" figures, so we can replace these estimates with real measurements.

---

## 4. Server recommendation

### Recommended stack (MVP)

| Piece | Choice | Why |
|---|---|---|
| API | **Python + FastAPI** | Same language as the analysis and ML work that comes later |
| Database | **PostgreSQL** (managed: Neon, Supabase, or Railway Postgres) | Relational data, JSONB for flexible fields, full-text search |
| Image storage | **Cloudflare R2** (S3-compatible, no egress fees) | Cheap blob storage; upload with pre-signed URLs |
| Hosting | **Fly.io** or **Railway** | Simple container deploys with low starting cost |
| Background jobs | A worker process (e.g. `arq` or Celery with Redis), or plain cron to start | Classification, clustering, blocklist builds |
| Device auth | Anonymous device registration + **Play Integrity API** | Blocks fake clients from flooding fake reports |
| Blocklist distribution | Versioned JSON/protobuf files on R2 behind a CDN | Phones fetch deltas cheaply, so the API isn't hit on every sync |
| Post-processing | Batch LLM classification (e.g. Claude) + embeddings for clustering | Auto-categorize reports and find campaign clusters |

**All-in-one alternative:** **Supabase** (Postgres + auth + storage + edge functions) with a separate Python worker for analysis. It's faster to stand up, though harder to customize later.

### Running cost (the app is free)
- **Blocklist downloads stay cheap as users grow:** every phone syncs the blocklist, and that's the traffic that grows with users. Serving it as static files from R2/CDN (no egress fees) keeps it cheap. The API only handles flag uploads, which are a small fraction of traffic.
- **Early cost:** the managed Postgres free tier, the R2 free tier, and a small API host should run **~$0–25/month** through the beta.
- **Funding options, if needed later:** GitHub Sponsors, Open Collective, or donations. The app itself has no ads and no paid tier.
- **LLM post-processing is the main variable cost.** Run it in batches on new or unclustered messages only, and cap the monthly spend.

### Open source implications
- **Repo:** a public repo for the app, the server, and the rule format. We need to choose a license (see §7).
- **Distribution:** **F-Droid** is a natural fit alongside Google Play. However, **Play Integrity isn't available on F-Droid builds**, so abuse protection can't rely on it alone. Reporter reputation, consensus thresholds, and rate limits must carry most of the weight.
- **Published rules:** the published blocklist and rules are visible to spammers too. Numbers rotate anyway, so a public sender list costs little. Content rules are more sensitive, so decide whether they're public (see §7).

### Draft data model
- `devices`: id, role (reporter/blocker), created_at, integrity_verdict, reputation_score
- `senders`: number/short code (normalized E.164), first_seen, report_count, status
- `messages`: id, content_hash (dedupe), body (redacted), urls[], received_at
- `reports`: id, device_id, message_id, sender_id, user_label (category), created_at
- `media`: id, message_id, r2_key, mime_type, perceptual_hash
- `labels`: message_id, category, source (user / llm / admin), confidence
- `campaigns`: cluster of related messages (same template, rotating numbers)
- `blocklist_versions`: version, created_at, artifact_url, diff_from

### Draft API
- `POST /v1/devices/register`: integrity token in, device token out
- `POST /v1/reports`: sender, body, received_at, category
- `POST /v1/media/upload-url`: returns a pre-signed R2 URL
- `GET /v1/blocklist?since=<version>`: delta or full snapshot (or straight from the CDN)
- `POST /v1/feedback`: false positive / missed spam (from blocker users)

### Trust and abuse
- **Report poisoning:** someone could mass-report a legitimate number, like a pharmacy or school. Mitigations:
  - Require N independent reporters before a sender is blocklisted.
  - Weight reports by reporter reputation.
  - Give false-positive feedback a heavy weight.
  - Add a manual admin review queue for disputed senders.
- Rate-limit per device.

### Privacy (important: this is message content)
- Upload only messages the reporter **explicitly flags**. Never bulk-upload an inbox.
- **Redact before upload** where possible: the recipient's own name, phone, and address. Many political texts open with "Hi [first name]…".
- **Tracking URLs are often unique per recipient**, so the server should strip query strings or hash them.
- Never store the reporter's own phone number.
- Publish a privacy policy, add a data retention period, and let users delete their submitted reports.

---

## 5. Roadmap & progress

### Phase 0: Research & decisions
- [x] Write the NotificationListener prototype app (`android/`); see `android/README.md` for the test plan
- [x] Set up the toolchain (JDK 17, Android SDK 35, Gradle 8.10.2) and build the debug APK (2026-10-15)
- [x] Install the prototype on a test device: Pixel 4a, Android 14, Google Messages; installed over USB with adb (2026-10-15)
- [x] Confirm spam produces **no notification of any kind** with Google Messages set to Silent, in all ringer modes (2026-10-15, Pixel 4a)
  - [x] **Vibrate mode:** `TESTSPAM` blocked with no alert; normal message re-alerted
  - [x] **Ring mode:** spam silent; normal message rang
  - [x] **Silent mode / DND:** normal message followed the silent/DND rules
  - [x] **Smartwatch (Garmin Connect):** watch did **not** buzz for spam. The ~250 ms window was not long enough for Garmin to forward it.
  - [ ] Baseline with the channel *not* muted (Test 1): skipped, low value since muting is the design
- [x] Confirm the re-posted notification carries the original reply action and opens the right conversation (2026-10-15)
- [x] Measure the callback and cancel latency: **listener sees the notification ~220 ms after post; spam cancelled ~250 ms after post** (Pixel 4a, 2 samples). Slower than the 5–50 ms estimate in §3, but the channel is muted, so the only effects are a ~¼ s delay on legitimate alerts and a ~¼ s window in which the silent notification exists.
  - Google Messages posts incoming texts on channel `bugle_default_channel`. Its notifications carry 2 actions (Reply, Mark as read).
- [ ] Test with Samsung Messages as well as Google Messages
- [ ] Decide the hosting stack (FastAPI + Neon + R2 + Fly.io vs. Supabase)
- [ ] Pick the app name and register the package ID
- [ ] Draft the privacy policy

### Phase 1: Android MVP (Kotlin, Jetpack Compose)
- [ ] Project setup: Kotlin, Compose, Room (local DB), WorkManager (sync), Hilt (DI)
- [ ] Onboarding: role choice, notification access grant, guided muting of the SMS app channel
- [ ] NotificationListenerService: parse incoming SMS app notifications
- [ ] Spam decision engine: local blocklist, keyword rules, allowlist
- [ ] Silent-cancel for spam; re-alert notification for good messages
- [ ] "Blocked messages" review screen (with "not spam" button)
- [ ] Health monitor: alert the user if notification access is revoked or the listener dies
- [ ] Flag (all users): a flag action on our re-posted notifications, a flag button in the app, and share-sheet intake (text and images)
- [ ] Reporter mode toggle: also upload blocked messages (redacted)
- [ ] Carrier report setting, **on by default**: after flagging, open Messages with a pre-filled forward to **7726**
- [ ] Optional do-not-call self-attestation in settings (see §7)
- [ ] Settings: per-category toggles, allowlist, reporter mode, 7726 setting

### Phase 2: Server MVP
- [ ] Repo, Docker setup, CI
- [ ] Postgres schema and migrations (Alembic)
- [ ] Device registration with Play Integrity verification
- [ ] Report intake endpoint and R2 pre-signed image uploads
- [ ] Blocklist builder job: threshold-based sender plus content-rule export
- [ ] Versioned blocklist publishing to R2/CDN
- [ ] Basic admin dashboard: review queue, top senders, recent reports

### Phase 3: Learning & post-processing
- [ ] LLM batch categorization of reports (political / financing / scam / other)
- [ ] Embedding-based clustering to detect campaigns sent from rotating numbers
- [ ] URL/domain extraction and a domain reputation list
- [ ] Image analysis: perceptual hashing, OCR on image-only spam
- [ ] Train a small on-device text classifier (TFLite) and ship it via model download

### Phase 4: Launch
- [ ] Choose a license and publish the public repo
- [ ] Closed beta with reporters (Play internal testing track)
- [ ] Play Store listing, data safety form, notification-access disclosure
- [ ] F-Droid submission
- [ ] Measure false positives and missed-spam rates
- [ ] Public release

### Phase 5 (later): Unwanted calls
- [ ] Use Android's `CallScreeningService` (Android 10+, the call-screening role). Unlike texts, Android **has** a real API for calls. It can silently reject or silence calls from numbers not in the user's contacts, without replacing the dialer.
- [ ] Share the blocklist and server with text blocking; add a "flag this call" flow

---

## 6. Design principles

> "It's my phone, and I never gave you permission to contact me."

**Basic, no frills.** The app is minimalist, free, open source, and powered by the public. It blocks unwanted texts (and later calls) **regardless of political affiliation**.

**What that means in practice:**
- **Screens:**
  - **One main screen:** protection status (on, or setup needed), blocked count, the blocked inbox, and settings.
  - **Setup:** onboarding covers only the required steps. No carousels, no mascots.
- **Look:**
  - **Stock components:** stock Material 3 components, the system font, and the phone's own Material You colors.
  - **Themes:** automatic light/dark.
  - **Graphics:** no custom illustrations or branding beyond a simple icon.
- **Nothing extra:**
  - **No commercial features:** no accounts, ads, analytics, trackers, or in-app purchases.
  - **Offline:** works without a network after the first blocklist sync.
- **Nonpartisan by construction:**
  - **Neutral categories:** Political, Financing, Scam, Other.
  - **No party lists:** there are no party- or candidate-specific lists, and every campaign's texts are treated identically.
  - **Labels:** the category is chosen by the flagger and checked by consensus. The app never decides by party.
- **Plain language:** short, direct copy. No legal claims we can't back up (see the do-not-call note in §7).
- **Transparent:**
  - **Code:** the code is public.
  - **Explanations:** blocked messages show *why* they were blocked ("matched sender list", "matched keyword", and so on).
- **Accessibility:** TalkBack labels, large-text support, sufficient contrast.

---

## 7. Questions

### Resolved (2026-10-15)
| Question | Answer | What it changes |
|---|---|---|
| Should blockers optionally share anonymized content? | Yes. Every user can flag spam that gets through; sharing more is what makes someone a reporter. | The separate "blocker" role is gone; see the modes table in §1 |
| Auto-reply "STOP"? | **No.** Never respond; a reply tells spammers the number is live. | The app never messages senders (§2) |
| Forward reports to carrier spam reporting (7726)? | A settings checkbox, **on by default** | See the note below |
| Monetization? | **Free** | Keep hosting cheap: static blocklist delivery, batch LLM jobs (§4) |
| Option B (become the SMS app)? | **No.** This is a filter, not an SMS app. | Option B ruled out; the unread badge is an accepted limitation (§2) |

**7726 note:**
- **No silent sending:** an app that isn't the default SMS app can't send texts silently. Google Play also restricts the `SEND_SMS` permission.
- **What "on by default" means in practice:** after a flag, the app opens Google Messages with the spam text pre-filled to 7726, and the user taps **Send**.
- **Second step:** the carrier replies asking for the spammer's number, so the app should copy that number to the clipboard for the reply.
- **Coverage:** AT&T, T-Mobile, and Verizon all support 7726.

### Do-not-call registry check (asked 2026-10-15)
*"For a reporter that opts in, can we check the do-not-call database to verify they are on the list? This would give weight to the texts that violate the FTC rules."*

**Answer:** we can't check it automatically, but we can still record it, and it's most useful for commercial spam:

- **No public lookup:** the National Do Not Call Registry has no public lookup API. Consumers verify their own number at **donotcall.gov**, which confirms by email. Seller access to the registry is legally restricted to compliance scrubbing, so we can't use it to look up users.
- **What we can do:**
  - Let the user **self-attest**: "My number is on the Do Not Call Registry since [date]", with a link to donotcall.gov to check.
  - Store that as a flag on their reports.
- **Political texts are exempt:**
  - The do-not-call rules cover **telemarketing**, meaning commercial sales calls and texts. The FCC confirmed in 2023 that do-not-call protections cover texts.
  - **Political campaign, charitable, and survey messages are exempt**, so a do-not-call registration doesn't make a political text illegal. Most political P2P texting also avoids the federal "autodialer" consent rules.
- **Where it helps:** **business-financing and other commercial spam**. A self-attested registered number plus a commercial solicitation is a likely violation. The app could help users file a complaint (pre-filled details for **donotcall.gov** / **reportfraud.ftc.gov**), and aggregate counts would strengthen complaints against repeat senders.
- **App copy must match the law:** this is why §6 says "no legal claims we can't back up." The app can say "you didn't ask for this," but shouldn't tell users a political text violated the do-not-call list.

### Still open
- **Roles:** confirm the §1 interpretation: everyone blocks and flags; reporter mode = "also share blocked messages."
- **License:** GPL-3.0 (forks must stay open) or Apache-2.0/MIT (more permissive)? I lean toward GPL-3.0 for a community-powered tool.
- **Rules:** should the content rules be public alongside the code, or only the compiled blocklist?
- **App name.**
- **Calls (Phase 5):** confirm they're in scope. The design statement mentions calls.

## 8. Decisions log
| Date | Decision | Reason |
|---|---|---|
| 2026-10-15 | Android only for v1 | Scope |
| 2026-10-15 | Use the NotificationListener mute-and-re-alert approach (**confirmed by the Phase 0 prototype**: spam silent in every ringer mode and on a Garmin watch; reply and open work) | Only non-default-SMS-app approach that suppresses spam notifications and covers RCS |
| 2026-10-15 | Requirement: spam must produce **no notification of any kind**, for every ringer and DND setup (not just "no buzz") | The app must work for all users, not only those with the ringer off |
| 2026-10-15 | Go/no-go decision happens on the device; the server is not in the hot path | Latency, Doze network restrictions, and privacy (see §3 latency budget) |
| 2026-10-15 | App is free and open source; minimalist, nonpartisan design (§6) | Project values |
| 2026-10-15 | The app never replies to senders (no STOP replies) | Replies confirm a live number |
| 2026-10-15 | 7726 carrier report: setting on by default, user taps Send | Non-SMS apps can't send texts silently |
| 2026-10-15 | Option B (become the default SMS app) ruled out | Filter only; the unread badge is an accepted limitation |
| 2026-10-15 | Do-not-call status: user self-attests; there is no registry lookup | No public API; seller access is restricted; political texts are exempt |

A user must go through these steps:
* Must allow notifications,
Press 1. Allow the app for "Device and app notification". It's a big confirmation.

App review:
* Change the app name to "Squelch"
* Add a version so I can monitor the changes. Let's put it at the top for now.
* I'd like a female lips icon art with a finger in front of the lips. Like 1950s noir. But just black and white. Make the lips and finger a side profile view.


* Once we grant access to notifications, make the button go away. Help the user progress and succeed one step at a time. Don't show any other settings or info until the user has completed all steps 
* Register for a trademark
* When a text message is allowed through, but is suspicious, the android os pops up a window that says 'report this message as spam and block?'. Can we either take over this pop up or piggy back on it so that our app can ingest the data for future blocking if the user presses 'report as spam'?
* Change the 



