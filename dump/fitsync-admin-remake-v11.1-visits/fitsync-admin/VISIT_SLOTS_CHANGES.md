# Visit slots (matches the Android app's visit scheduling remake)

Every clock hour is one slot with 40 places. A visit at 10:20 or 10:50 counts in 10:00 AM – 10:59 AM.

## Visits page
* **Expected visits** board for any day (‹ › / date picker / Today), e.g.
  `10:00 AM – 10:59 AM | 3 Planned Visits  03/40` with each member, their exact time and Planned / Checked in / Missed.
  Check in and Cancel from the board.
* **Capacity strip**: every open hour of that day with its count (yellow from 80%, red when FULL).
* **Schedule a visit** now takes **any time** (not the old fixed list). Refused when the gym is closed, the time
  has passed, the member already has a visit in that hour, or the hour is full.
* Desk bookings and cancels change the visit **and** the app's slot counter in one Firestore transaction,
  so the desk and the app can never both take the last place.
* **Repair counts** appears when the app's counters (`slots/`) differ from the visits (e.g. visits booked
  before this update). It re-counts that day from the visits.
* The full visit list below now has a Slot column.

## Also fixed
* Checking a member in (scan, face, desk) now marks their planned visit for today as **Checked in** for app
  bookings too (before, it only matched desk bookings and only updated the desk's field).

## Settings
`config.php` → `visit_slots` (capacity 40; Mon–Fri 6 AM–10 PM; Sat–Sun 8 AM–6 PM).
**Keep it the same as `util/VisitSlots.java` in the app.** The old `slots` list is now only used by seed.php.

## Firestore rules (publish them)
`firestore.rules` has new `visits` + `slots` rules: a visit and its slot counter must change together, by
exactly one place, never past 40. Paste from the `rules_version` line into Firebase console > Firestore >
Rules, then test in the Rules Playground. Members on an older app version can no longer book (their bookings
would skip the counter) – everyone needs the new app.

## Files
New: `includes/visitslots.php`, this file. Changed: `visits.php`, `includes/firestore.php` (one-field query +
transactions), `includes/bootstrap.php` (loads slots, check-in fix), `config.php`, `firestore.rules`,
`assets/style.css` (Visits section at the end).

---

# Update: Visit Scheduling v3 (Expected visits board + Reports)

The Visits page now follows `visit scheduling preview v3.html` (same layout, wording and behaviour).

## Expected visits tab
* Planned visits are grouped by clock hour and keep their exact time (10:30 → 10 AM group, 11:00 → 11 AM group).
  The hour comes from the visit's `time`, so a visit the member edits in the app moves to its new hour.
* Date picker with ‹ › / Today, and All / Upcoming / Past filters plus "Show cancelled". Cancelled visits are
  never counted.
* Each hour is a collapsible section, **collapsed by default**. Heading, count and progress bar stay visible.
  Expand all / Collapse all; Enter or Space toggles a heading; clicking a chart column opens that hour.
  Open sections are remembered for the browser tab.
* Stat cards (planned, busiest planned hour, checked in, cancelled), Crowd anticipation chart and table, and
  the attendance-history note, as in the sample.
* Actual column: matched check-in / check-out time, "Hasn't checked in" (never "no-show").
* Kept from before: Check in (today's visits) and Cancel (upcoming visits) on each row, "Repair counts" when
  the app's counters disagree, and the desk "Schedule a visit for a member" form (folded at the bottom).
  A "Full · 40/40" pill shows on a full hour.
* **Live from the app**: every 45 s (only while the tab is visible) the page checks that day's slot counters.
  When the app books, edits or cancels a visit the board reloads, flashes the changed rows and opens their hours.
  This polling does not count as staff activity, so the idle sign-out still works.

## Reports tab
* Daily, weekly (Mon–Sun), monthly and custom range (up to 62 days).
* Total planned visits, total actual arrivals (check-in records only: members + walk-ins, each counted once),
  peak planned hour, hourly breakdown, planned vs actual, daily breakdown, historical pattern, notes.
* Planned vs actual only uses finished hours on days that have check-in records. Days without records show
  "Not available", never zero. Unmatched plans are "No matching check-in", never no-shows.
* **Print Report** uses `window.print()`; A4 layout; navigation, tabs, filters and buttons are hidden.

## Data and reads
* Same `visits`, `checkins`, `users` and `slots` collections and fields as the Android app; nothing new is stored.
* Only the days on screen are read (range query on `visits.date` and `checkins.in`; one field each, so no
  composite index). The member list is cached 2 minutes per session. The live check reads only that day's slot
  documents (at most one per hour).
* All dates and hours use Asia/Manila (from `config.php`), never the browser's clock.

## Files
New: `visits_api.php` (read-only JSON for the page), `assets/visits.css`, `assets/visits.js`.
Changed: `visits.php` (page markup; POST actions unchanged), `includes/visitslots.php` (day/report data,
check-in matching, hour from `time` first), `includes/firestore.php` (`queryRange`, `queryIn`),
`includes/bootstrap.php` (`visit_normalize()` shared by `visits_all()`).
Removed from the Visits page: the old capacity strip and the full "all visits" table.
