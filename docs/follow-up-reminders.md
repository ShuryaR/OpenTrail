# Follow-up Reminders

OneBook rings the phone when a follow-up call from the CRM is due, even with the app closed or no internet.

## What rings

- Open tasks assigned to the signed-in rep whose title is a call: `CB`, `FU`, `Call …`, `Follow-up Call: …`.
- Any other due task shows an ordinary notification and does not ring.
- Several calls due together ring once and show as a list.

## When

- At the time on the task. A task with only a date rings at 10:00 AM. The CRM stores such dates as midnight, so a task set for exactly midnight counts as having no time.
- Only between 9:30 AM and 7:00 PM. Anything outside waits for the next working time. Every day counts, weekends too.
- All three times can be changed in **Settings → Follow-up reminders**.
- During a call it waits and checks again every 2 minutes.
- It rings for 30 seconds. If nobody answers, a notification stays and it rings once more 15 minutes later.
- Tasks more than 24 hours late do not ring.

The ringing follows the phone's silent and vibrate switch.

## The buttons

| Button | Effect |
|---|---|
| Call now | Calls on the work SIM. It does not ring again for that due date. The task stays open until the rep closes it. |
| Snooze | 10 minutes, 1 hour, or tomorrow. Only on this phone; the CRM date does not change. |
| Done | Marks the task Done in the CRM. Without internet it is sent on the next sync. |

## How it works

`FollowUpReminders` sets one Android alarm, for the next task due. It is set again when tasks, settings or the sign-in change, and after a restart, app update or clock change. It is the kind a clock app sets, because Vivo delays others while the screen is off, so the phone shows its alarm icon. The 15-minute background sync also reads tasks, so a new task can take 15 minutes or more to reach the phone. Create a follow-up a little ahead of its time.

`ReminderReceiver` runs when the alarm fires, `ReminderRingService` plays the ringtone, and `ReminderActivity` is the full screen.

## If it does not ring

1. Press **Test: ring in 10 seconds** in Settings and lock the phone.
2. Allow notifications, and full screens in setup step 7 (Android 14+).
3. Allow Auto launch and unrestricted battery. Many phones block a closed app without them.
4. A force-stopped app cannot ring until it is opened again.
