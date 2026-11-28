# iOS Glance Live Activity

Use a disposable simulator and synthetic data. Do not pair these checks with a
running desktop.

## Model and content

From `ios/`, run `swift test`. `GlanceTests` ports the shared Glance rules:
state rank, hold times, one ask per bot, text limits and the Allow once budget.
`GlanceContentTests` covers the content that the activity carries, its size
limit, and the checks behind the Allow once, Answer, Stop and Try again buttons.

A working bot shows its activity word, its clock and its steps. A question shows
at most two short options. A finished bot shows for eight seconds with its
summary, its time and its files. A stale finished bot keeps its summary. A failed bot shows its cause, and Try again
shows only when a retry is on offer. With more than one bot, the activity lists
at most two others and never offers Allow once.

Allow once shows only for an approval whose whole title and detail are printable
ASCII and fit the budget. A stale request, or an ask that is not an approval,
sends nothing.

## Live Activity layout

`GlanceActivityWidget` shows one activity for all bots: lock screen, expanded
island, compact and minimal. The expanded island and the lock screen use
`ViewThatFits(in: .vertical)`. If the full text does not fit, the title shows
with Deny and Open chat, and Allow once is hidden.

The expanded island is at most 160 pt high. A working bot shows one line of
text, then its activity word and "Step n of m" on one row, then thin step
segments. Stop and Open chat use the compact pill height, so they stay visible.

A finished bot updates the activity to the done content. The app ends the
activity about eight seconds later. When the stream stops first, the app ends
the activity at once with the done content. The system then removes it from the
lock screen when the eight seconds are over.

## Native UI

Run the workflow `ios.yml` with `ui_tests=true` and
`ui_test_classes=GlanceLiveActivityUITests`. The job creates a simulator of the
newest numbered iPhone Pro, so the Dynamic Island is there. The test launches
with `-store-preview -approval-preview -glance-preview`, sends the app home,
opens the island, and wakes the lock screen. A second test starts the app once
for each scene in `-glance-scene` (working, approval, question, done, failed,
crew, stale) and captures the compact island, the expanded island and the lock
screen. On the first scene the test taps Allow when the system asks to allow
Live Activities. The job uploads the captures as the artifact `glance-screenshots`.

In a debug build each scene writes what its activity request did into an
on-screen label with the identifier `glance-scene-report`: "started", each state
change, or the error of each failed request. The test attaches that text as
`Glance <scene>: report` and writes it into the test log.
The minimal form shows only beside the activity of another app, so no capture
covers it.

## Screenshots

The preview bot asks to run `git push origin fix/sidebar-search-collapse`.

| View | What it shows | Image |
|------|---------------|-------|
| Lock screen | Name, state word, title, the whole text, Deny, Allow once, Open chat | `images/ios-glance-lock-screen.png` |
| Expanded island | The text does not fit the island height, so only the title, Deny, and Open chat show | `images/ios-glance-island-expanded.png` |
| Compact island | Bot head and a state dot, no number | `images/ios-glance-island-compact.png` |

Capture names of the scene test: `Glance <scene>: compact`,
`Glance <scene>: expanded` and `Glance <scene>: lock screen`.

## Needs a real device

1. Allow once on the lock screen asks to unlock first.
2. Allow once and Deny reach the computer, and the activity updates.
3. A long approval shows only Deny and Open chat on every view.
4. The activity stays exact only while the app is alive. There is no push path.
5. Stop ends the work of the bot, and Try again sends the last message again.
6. A question answered with an option reaches the computer. A second tap does nothing.
7. Next task opens the chat with the message field ready.
8. After two minutes without an update, a working activity shows "Open Seira to see the latest."
   A finished activity keeps its summary.
9. A finished activity shows done in the island, then leaves the screen about eight seconds after the end.
