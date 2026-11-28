# iOS widgets and the New task control

Use a disposable simulator and synthetic data. Do not pair these checks with a
running desktop. The extension cannot be compiled or run on a Linux machine.

## Model

From `ios/`, run `swift test`. `WidgetDataTests` covers the snapshot:

- A snapshot written by version 1.2.2 still decodes. Every new field is optional.
- A working row carries its activity, its steps and the start of its turn.
- A change of line, activity or steps waits for the narration interval. A change of
  routines, chief, prompts or action result replaces the snapshot at once.
- The routines keep the next four, soonest first. The writer counts the routines
  left today from all routines. Without that count, the widget counts the four.
- An app write keeps the action result that the widget extension wrote.
- The prompts keep the last three. A prompt is trimmed. A prompt over 500 characters
  is not kept, because a chip sends the full text. A chip shows the first 80
  characters and an ellipsis.
- A failed action shows for 30 seconds. Other results show for 8 seconds.

`GlanceTests` checks that a new turn clears the progress of its thread.

## Widgets

Add each widget on a device or a simulator that runs iOS 17 or later. Quick task
and Routines need iOS 17. The Crew and Today widgets also work on iOS 16.

| Widget | Sizes | Check |
|--------|-------|-------|
| Crew | medium, large | Medium shows 3 bots, large shows 5. Each row opens its chat. Large shows New task and the microphone. A working row shows its words and its running clock. |
| Bot | small, medium | A working bot shows "Step n of m" when its plan has 2 or more tasks. |
| Today | large | The three numbers match the Crew. The timeline lists working bots and next routines. |
| Quick task | medium | New task opens the message field of the main bot. A chip sends its text to its bot and shows "Sent". |
| Routines | small, medium | The countdown runs without a reload. Run now starts the routine and shows "Started". |

The control "New task" shows in the Control Center on iOS 18. It opens the message
field of the main bot and sends nothing.

## Failure

Turn off the network and tap a chip or Run now. The widget shows that it could not
send, with Open chat. Open chat opens the chat of that bot. Nothing is sent twice.

## Links

`seira://new-task` opens the message field of the main bot. The link never starts a
call and never sends a message.
