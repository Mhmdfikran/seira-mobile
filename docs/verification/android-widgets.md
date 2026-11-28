# Android widgets and the New task tile

Seira has eight home screen widgets and two Quick Settings tiles. Every widget reads one snapshot on disk and never the live session. The app writes the snapshot when its state changes.

## The widgets

| Widget | Size | What it shows | What a tap does |
|--------|------|---------------|-----------------|
| Updates | 2x2, 4x2, 4x3 | Chats that need you, work, and review | Opens the chat |
| Needs you | 4x2 | One request: Deny, Allow once, up to two options, Open chat | Answers from the widget, or opens the chat |
| Crew | 4x2 | Up to three bots with a state ring and a running clock | Opens the chat |
| Bot | 2x2 | One bot you choose: head, name, line, clock, "Step n of m" | Opens that chat |
| Talk | 2x2 | A microphone button, and the call length during a call | Starts or ends the call |
| Today | 4x3 | Working now, waiting for you, routines left today, a short timeline, New task and microphone | Opens the composer or a call |
| Quick task | 4x1, 4x2 | New task field, microphone, last three prompts as chips (first 80 characters, then …) | A chip sends the whole prompt, up to 500 characters |
| Routines | 2x2, 4x2 | Countdown, name, next runs, Run now | Run now starts the routine |

Rules that hold on every widget:

- Allow once shows, and works, only when the whole request text fits the widget at its current size. The button and the callback ask the same question with the same size.
- Allow once never stores "Always allow".
- A failed answer, chip or Run now shows "Could not send" (or "Could not start"). Open chat stays.
- A chip shows "Sent" for a few seconds after it lands.
- The Today widget never shows a "done today" number.
- A widget redraws when the snapshot changes, when the app comes to the front, every 15 minutes while the phone is live, and after Run now.

## Covered by unit tests

Run these on a build host (`<host>`), with a memory cap:

```bash
ssh <host> 'bash -lc "cd <repo>/android && systemd-run --user --scope -q -p MemoryMax=8G -p MemorySwapMax=0 ./gradlew --no-daemon --max-workers=4 :core:test :app:testDebugUnitTest :app:assembleDebug"'
```

| Class | What it proves |
|-------|----------------|
| `WidgetSnapshotV2Test` | An older snapshot still decodes. New fields round trip. The builder fills routines, the count for today and the chief. Prompts keep three, trim to 80 characters and dedupe. Feedback notes run out |
| `WidgetActionsTest` | Deny, Allow once and options call the right endpoint. Allow once is refused when the text does not fit. A failed answer, chip or Run now leaves a note. Every call redraws |
| `WidgetContentTest` | What each widget shows, with and without room, after a failure, and when unpaired |
| `NewTaskTileTest` | The tile opens the composer of the chief, and the app when there is no chief |
| `NativeSurfacesManifestTest` | All eight receivers, their provider files, the Bot setup screen and both tiles |
| `RoutineCountdownObserverTest` | A failed Run now keeps the countdown, says "Could not start" and keeps Open |
| `GlanceTest` (core) | A refresh keeps the progress of a busy thread and drops it for an idle one |

## Check on an emulator

1. Build and install the debug build: `./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
2. Write a sample snapshot. The sample receiver exists in debug builds only. It reads no session and uses no network.

```bash
adb shell am broadcast -n bot.seira.companion/bot.seira.companion.widget.WidgetDemoReceiver --es state ask
```

States: `ask` (default), `question`, `quiet`, `clear`.

3. Long press the home screen, open Widgets, and add each widget of Seira. For each one, check the steps below.

| Widget | Steps |
|--------|-------|
| Needs you | With `ask`: Deny, Allow once and Open chat show. Open chat opens the chat. With `question`: the options show and Allow once does not. With `quiet`: the quiet line shows. Resize the widget to its smallest height: Allow once disappears |
| Crew | Up to three bots with rings. A working bot has a running clock. A tap opens its chat |
| Bot | Adding it opens the setup screen. Pick a bot. The widget shows its head, name and line. Tap opens that chat |
| Talk | Tap starts a call with the main bot. During the call the widget shows the call length. A second tap ends the call |
| Today | Three numbers. A short timeline. The New task field opens the composer of the main bot. The microphone starts a call |
| Quick task | Open the composer once and send a message. The message shows as a chip at 4x2. Tap the chip. "Sent" shows and the bot gets the message |
| Routines | The next routine counts down. Run now starts it and the widget redraws. At 4x2 the later runs show |
| Updates | Behaves as before |

4. Turn on airplane mode and tap Deny, a chip, or Run now. The widget shows "Could not send" or "Could not start" and keeps Open chat.
5. Pull down the Quick Settings, edit the tiles, and add New task. A tap opens the composer of the main bot with the keyboard ready. On a locked phone it asks to unlock first.
6. Send `--es state ask`, wait 5 seconds, then send `--es state question`. Both changes show within 5 seconds each, with no pause of 45 seconds. Two changes 5 s apart both show.
7. Check every row with a clock (Crew, Today, Bot, Routines, Talk). The name and the line show, and the clock sits at the end of the row.
8. Use `--es state clear` and check that all widgets say to open Seira to pair.

## Needs a real device

1. A widget on a launcher that draws round or large widgets keeps its text readable.
2. Large font sizes: Allow once disappears for a long request.
3. A chip sent without a network shows "Could not send".
