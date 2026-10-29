# Check-in scan fixes (member app QR -> admin Check-ins)

Copy these two files over the same paths in fitsync-admin (nothing else changes, no config edits needed):
  checkins.php
  includes/bootstrap.php   (only process_scan() changed; two small helper functions were added next to it)

Unchanged on purpose: QR format (plain memberId), valid_member_id(), the membership rules
(accountStatus active, membershipExp set, today-or-later in Asia/Manila), Firestore rules, the app.

## What changed
1. One scan at a time: process_scan() takes a file lock, so two scans of the same member that
   arrive together cannot create two check-in records.
2. Double-scan guard: a second scan of the same member within 15 seconds is refused with a clear message
   (no accidental check-in followed by instant check-out). Optional config.php line to change it:
   'scan_cooldown_seconds' => 15,   (0 turns it off)
3. Camera page: the scanner now submits only once per scan (it used to be able to submit several times
   because the camera reports the same QR on many frames).
4. Check-out is always allowed for a member who is inside, even if the plan expired or the account was
   deactivated meanwhile (before, they could get stuck "inside"). Rules still apply to CHECK-IN.
5. Consistency: an open session in the log is now treated as "inside" even if the inside flag is missing,
   and every open session is closed on check-out (no duplicate open sessions).
6. Forgot to scan out: a session left open from a previous day is closed at 23:59:59 of that day
   (marked auto: true, audit "checkout.auto"), and today's first scan is a CHECK-IN.
7. Clearer messages: "Ana Cruz checked in at 6:42 PM. Membership valid until Nov 5, 2026." and
   "Ana Cruz checked out at 8:05 PM (1h 23m inside)."
