# Android Glance notification

Glance shows one ongoing notification for the focus bot. On Android 16 and later the phone can show it as a Live Update.

## What Glance shows

- The bot avatar (the mascot mood follows the state), the bot name, and one state word.
- Working: the title is "<name> is working". The text shows the bot line, the activity word (Writing, Editing, Running, Searching, and so on), and "Step n of m" when the turn has at least two steps. A chronometer counts the time. Stop and Open chat are the actions.
- On Android 16 a turn with up to eight steps draws one bar segment per step with the bot face as the marker. Before Android 16, or with more steps, the bar is a plain progress bar or indeterminate.
- When other bots are active, up to two more lines show them: "<name>: <line or state word>". A tool approval shows none, so its whole text keeps its room.
- A plain tool approval shows its title and the whole text it covers. Deny, Allow once, and Open chat show only when the whole text fits and the layout measures at most six lines. Otherwise the notification offers Deny and Open chat.
- Question: up to two one-tap answers and Reply (a text box in the notification). Without options, Open chat shows too.
- Done: "<name> finished", the first sentence of the reply, then "m:ss - N files changed". Read reply opens the chat. Next task opens the chat with the message box focused. The notification leaves after eight seconds.
- Failed: the cause reads as a usage limit (with the reset time when known), a setup need, or a general failure. Try again shows only when the last message can go again.
- Allow once needs the phone unlocked. It answers once and never stores "Always allow".
- If a send fails, the notification keeps the ask and shows "Could not send. Open the chat to answer."
- Live call: the notification shows the last words of the caption, with Hang up, Mute or Unmute, and Speaker.
- Routine countdown: five minutes before a daily or one-time routine starts, a countdown notification shows with Run now and Open. The phone reads the routines when it goes live and every 15 minutes after. Routines on an interval get no countdown.

## Covered by unit tests

Run these on a build host (`<host>`), with a memory cap:

```bash
ssh <host> 'bash -lc "cd <repo>/android && systemd-run --user --scope -q -p MemoryMax=8G -p MemorySwapMax=0 ./gradlew --no-daemon --max-workers=4 :core:test --tests \"*Glance*\" :app:testDebugUnitTest --tests \"*Glance*\" --tests \"*Notification*\""'
```

| Class | What it proves |
|-------|----------------|
| `GlanceTest` (core) | Step, activity, failure and digest rules of the model |
| `GlanceNotificationTest` | Title, text, steps, activity words, chronometer, bar segments, chips, actions per state, crew lines, lock screen copy, no command text, authentication flag, Live Update request |
| `GlanceNotifierTest` | One notification only, none while not live, done entry leaves on time, a fast line posts at most once a second, crew and digest reach the notification, the mascot is drawn once per look |
| `GlanceActionsTest` | Allow and Deny answers, option and Reply answers, Stop, Try again, no action for a changed or stale request, failed send keeps the ask |
| `LiveCallServiceTest` | Caption text, lock screen copy, Hang up, Mute and Speaker actions |
| `RoutineCountdownTest` | Which routine counts down, the five-minute lead |
| `RoutineNotificationTest` | Countdown, silent channel, Run now and Open, lock screen copy, Live Update request |
| `RoutineCountdownObserverTest` | Alarm time, immediate post inside the window, 15-minute refresh, Run now, no post after the run time, cleanup when unpaired |

Robolectric 4.16.1 does not run SDK 36. The Live Update test runs on SDK 35 and passes the promotion level as a parameter.
Robolectric also does not measure text widths. The layout test uses hard line breaks to prove the line limit.

## Check on an emulator (Android 16)

1. Build and install the debug build: `./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
2. Grant the permission: `adb shell pm grant bot.seira.companion android.permission.POST_NOTIFICATIONS`.
3. Post a sample for each state. The sample receiver exists in debug builds only. It reads no session and uses no network.

```bash
adb shell am broadcast -n bot.seira.companion/bot.seira.companion.glance.GlanceDemoReceiver --es state needs
```

States: `working`, `working_steps`, `working_many`, `needs`, `needs_long`, `question`, `question_options`, `failed`, `failed_limit`, `failed_setup`, `done`, `done_summary`, `crew`, `could_not_send`, `clear`.

The routine countdown has its own sample receiver:

```bash
adb shell am broadcast -n bot.seira.companion/bot.seira.companion.routine.RoutineDemoReceiver --es minutes 4
```

Use `--es state clear` to remove it.

4. Open the shade: `adb shell cmd statusbar expand-notifications`. Capture with `adb exec-out screencap -p`.

## Screenshots

| State | Image |
|-------|-------|
| Working, status bar chip | `images/android-glance-working-statusbar.png` |
| Working, shade | `images/android-glance-working.png` |
| Needs you, three actions | `images/android-glance-needs.png` |
| Needs you, long text, two actions | `images/android-glance-needs_long.png` |
| Has a question | `images/android-glance-question.png` |
| Could not send | `images/android-glance-could_not_send.png` |

## Needs a real device

1. Allow once on the lock screen asks to unlock first.
2. Allow once with no network shows the could-not-send text.
3. Turn on large font sizes. Allow once must disappear for a long text.
