## On-device notifications (added 2026-10-27)

The phone now also shows notifications by itself, so the bar still gets them when the FCM push fails or the website's PC is off.

- `notify/InboxWatcher` (started by `FitSyncApp` at login, stopped at logout) listens to `notifications/{uid}/items`.
  A new item that has not appeared in the notification bar 10 seconds later (push failed / no token / phone blocked it)
  is shown by the app. Works while the app is open or still alive in the background. Old unread items are not re-shown.
- `notify/ReminderScheduler` + `ReminderReceiver` set Android alarms for the same reminders as `notif_run_schedule()`:
  visit 1 day (fires 23 h 50 min before) and 1 hour (55 min before), membership `exp7` / `exp3` / `expired` at 9:00 AM
  Manila time. They use the website's exact IDs and wording (`v-1d-<visit>-<sec>`, `v-1h-…`, `m-exp7-<date>`, …), so the
  same reminder never shows twice. They fire with the app closed and the PC off, and respect the *Visit reminders* switch.
  Cancelling/moving a visit or renewing cancels/replaces the alarms.
- `notify/BootReceiver` sets the alarms again after a restart or app update.
- Every path (FCM, watcher, alarm) goes through `NotificationHelper.show()`, which records the inbox ID, so each
  notification appears once.

Still needs the website: announcements and payment updates reach a fully closed app only through the FCM push.