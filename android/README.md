# Phase 0 Prototype: Notification Listener

This is a throwaway app that tests the "mute and re-alert" approach. For the rationale, see `../PROGRESS.md` §2.

**What it does:**
- Watches notifications from the default SMS app, plus Google Messages and Samsung Messages.
- Cancels notifications that match a blocked keyword or sender.
- For every other message, posts its own alerting notification.
- Logs each decision with timing data.

## Build & install
1. Install **Android Studio**. It bundles the JDK and Android SDK.
2. Choose **File → Open**, select this `android/` folder, and let Gradle sync. If Studio offers to upgrade the AGP or Gradle versions, accepting is fine.
3. On the phone, enable **Developer options → USB debugging**, connect the phone, and click **Run**.

## One-time setup in the app
1. Tap **Grant notification access** and enable "Spam Text Prototype".
   - If Android says the setting is **restricted** (Android 13+ blocks this for apps installed from a downloaded APK): go to **Settings → Apps → Spam Text Prototype → ⋮ → Allow restricted settings**, confirm, then try again.
2. Allow notifications when the app asks.
3. Check that the status block shows `granted`, `true`, and `yes`.

The default blocked keyword is `TESTSPAM`. To send test texts, use a second phone, Google Voice, or a friend.

## Test script
Record the result of each test in `PROGRESS.md`. Run Tests 1–2 in **each ringer mode**: ring, vibrate, and silent.

| # | Setup | Action | Expected | Watch for |
|---|---|---|---|---|
| 1 | SMS app channel **unchanged** | Text containing `TESTSPAM` | Phone still alerts. This is the baseline that shows why muting is needed. | Log: "seen X ms after post" |
| 2 | Tap **Open SMS app notification settings** and set incoming-message channel(s) to **Silent** (not Off) | Text containing `TESTSPAM` | **Nothing at all**: no sound, vibration, pop-up, status-bar icon, or screen wake | Any flash in the status bar? Does the screen wake? Did the unread badge increase? |
| 3 | Same as Test 2 | Normal text | Our "Message alerts" notification rings or vibrates according to the ringer mode | Delay vs. normal |
| 4 | Same as Test 2 | Tap our alert | Opens the correct conversation in the SMS app | |
| 5 | Same as Test 2 | Use **Reply** on our alert | Reply is sent; our alert disappears | Stuck "sending" spinner? |
| 6 | Turn on **Hide original** | Normal text | Only our alert is visible | |
| 7 | Same as Test 2 | Add a blocked sender (number or contact name), then text from it | Blocked silently | Does the log show a number or a name? |
| 8 | Same as Test 2 | Send an RCS chat, a group MMS, and an image message | Each is detected and handled | Log contents for each type |
| 9 | Same as Test 2 | Turn on Do Not Disturb, then send a normal text | Our alert follows DND rules | |
| 10 | Same as Test 2 | Reboot the phone, or force-stop the app | Log shows "Listener connected" again | How long until it reconnects? |
| 11 | A conversation marked **Priority** in the SMS app | `TESTSPAM` from that contact | Should still be silent | The per-conversation override risk |
| 12 | Same as Test 2, with a **smartwatch** paired (e.g. Garmin) | Text containing `TESTSPAM` | Watch does **not** buzz | Wearable apps also read notifications and may forward one before we cancel it |

**Notes:**
- The log shows the channel ID of each SMS notification, so you can see exactly which channels need muting.
- **Share log** exports the log as text.
- Logcat tag: `SpamProto`.
