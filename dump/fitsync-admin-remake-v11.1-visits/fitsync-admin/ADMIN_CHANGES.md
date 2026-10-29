# Admin site - changes to reflect the Android app's users

## Do these first (one time)
1. **Use the same Firebase project as the app.** The app uses project `fitsync-0067`; this site was set to `fitsync-admin-11148`, so nothing could show up.
   - Firebase Console (fitsync-0067) > Project settings > Service accounts > Generate new private key.
   - Save the file as `firebase-service-account.json` in this folder (replace the old one; it is NOT included in the zip).
   - `config.php` `web_api_key` is already changed to the app project's key.
2. **Authentication (fitsync-0067) > Add user**: create the staff logins listed in `admin_emails` in config.php (the admin/staff sign in with these).
3. **Firestore > Rules**: paste `firestore.rules` from this folder and Publish (it replaces the app's rules file; it contains the `users` rules plus "everything else server-only").
4. Run `php scripts/check.php`, then open `http://localhost/fitsync-admin/login.php`.

## What changed
| File | Change |
|---|---|
| `includes/bootstrap.php` | `members()` now reads Firestore `users` (the app's collection) and converts app field names to the admin's short names; new `member_from_user()`, `member_doc()`, `new_member_id()` (replaces `next_member_id()`); `valid_member_id()` accepts `FS-A1B2C3D4` and the old `FS-2026-501`; status pill shows "No plan yet" / "Inactive"; `process_scan()` reads/writes `users` and refuses inactive or plan-less members |
| `member.php` | Rewritten for `users`: edits update only the allowed fields; email is read-only; Province field added; shows gender, joined date and source; "Deactivate/Reactivate" for admins; "Remove" only for members added at the desk; Extend hidden until a plan exists |
| `members.php` | Added "Joined" column and a "No plan yet (new sign-ups)" filter |
| `visits.php`, `notices.php` | Use the new member lookup; members without a plan are skipped/blocked |
| `config.php` | `web_api_key` set to the app project's key |
| `firestore.rules` | Merged: app `users` rules + server-only for the rest |

## Field map (Firestore users/{uid} -> admin)
firstName->fn, lastName->ln, birthdate->bd, barangay->brgy, memberId->id (QR), accountStatus->status.
Admin-only fields added to the same document: `membershipType`, `membershipExp`, `inside`, `source`.

## Not changed
`seed.php` still writes the old `members` collection (no longer shown). Old `members` data is ignored.
