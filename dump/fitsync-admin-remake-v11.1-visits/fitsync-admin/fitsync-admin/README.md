# FitSync Admin
**FitSync: A Fitness Facility Management System with QR Code-Based Attendance Monitoring and Visit Scheduling**
Staff admin panel built with **PHP** and **Firebase** (Realtime Database + Authentication).

## Features
- Staff sign-in with Firebase Authentication (email/password) and two roles: **admin** and **staff**
- **2-step verification**: after the password, a 6-digit code is emailed to the staff member (pop-up on the sign-in page, resend, optional *Trust this device for 30 days*)
- **Overview**: members, scheduled visits, expiring memberships, live "inside" count, capacity bar, open/close gym, busiest time
- **Members**: search, plan filter, add / edit / remove, extend 30 days, QR code per member
- **Visits**: schedule a visit (member, date, time slot), check in or cancel
- **Check-ins**: scan the member's QR with the camera (or type the ID). First scan = check in, next scan = check out. Blocks expired passes, closed gym and full capacity
- **Walk-ins**: one shared walk-in QR (plus backup QRs). Scanning it on Check-ins opens the **walk-in desk**: add a name, collect payment, then **Start** the timer (Pause / Resume / Stop). Time is kept on the server, so it survives a refresh; a 5-minute warning and a time-is-up alarm appear on every page, and the session closes itself when the time ends. Walk-ins count toward gym capacity
- **Rates**: the gym's rate board (Gym, Walk-in, Personal coach, Lockers). Admins press *Edit rates* to change durations, prices and descriptions, or add / remove rates. **Gym rates are the membership plans** (member form, plan filter, *Extend N days*); renaming a duration renames the plan on existing members. The walk-in rate sets the walk-in price and session length
- **Payments**: cash received at the front desk (no online payment). The amount always comes from the Rates page. Walk-ins pay at the desk before their timer starts; members renew by paying a Gym rate, which extends their membership. Each payment has a printable receipt, an editable name/note, and admins can **Void** (with a reason, undoing a renewal if nothing changed it since) and **Delete** voided ones
- **Notices**: reminders or announcements written to `notifications/{memberId}` for the member app
- **Audit log** (admin only): who did what, when and from which IP

## How to open and navigate the system

### A. Open the website
1. Open the **XAMPP Control Panel** and click **Start** next to **Apache**.
2. Open your browser and go to:
   `http://localhost/fitsync-admin/login.php`
   (If you used `php -S localhost:8000` instead, go to `http://localhost:8000/login.php`.)
3. Sign in with the staff email and password you created in Firebase Authentication.
4. You land on **Overview**. To leave, click **Sign out** at the bottom of the left menu.

Opening any other page without signing in sends you back to the login page.

### B. Page map (left menu; bottom bar on a phone)
| Menu | Address | What you do there |
|---|---|---|
| Overview | `index.php` | See totals, who is inside, capacity, busiest time. Admin: open/close gym, set capacity |
| Members | `members.php` | Search and filter members. Click a row to open the member |
| Add / edit member | `member.php` | **Members → Add member**, or click a member. Edit details, see the QR code, extend 30 days, remove (admin) |
| Visits | `visits.php` | Schedule a visit, check a member in, or cancel |
| Check-ins | `checkins.php` | Scan a QR code or type a member ID. See who came in and out. The walk-in QR opens the walk-in desk |
| Walk-ins | `walkins.php` | Walk-in QR codes, walk-in desk (add / start / pause / stop), timers and today's sessions |
| Payments | `payments.php` | Cash payments, receipts, totals. Admin: void / delete |
| Rates | `rates.php` | The rate board. Admin: *Edit rates* |
| Notices | `notices.php` | Send reminders and announcements |
| Audit log | `audit.php` | Admin only: history of who did what |

### C. Common tasks, click by click
- **Add a new member:** Members → **Add member** → fill in the form → **Save member**. The new member's ID and QR code appear on the next screen.
- **Check a member in at the front desk:** Check-ins → click **Use camera** and show the member's QR code (or type the ID, e.g. `FS-2026-501`) → **Scan**. Scan again when they leave to check them out.
- **Schedule a visit:** Visits → choose the member, date and time → **Add**. When they arrive, click **Check in** on that row.
- **Renew a membership:** Members → click the member → **Extend 30 days** (or change the expiration date and **Save member**).
- **Remind members who are about to expire:** Notices → type *Membership reminder* → Send to *Members expiring within 7 days* (admin) → **Send notice**.
- **Check in a walk-in:** Check-ins → scan the shared walk-in QR (or type `FS-WALKIN`) → the walk-in desk opens → type a name → **+ Add** → collect the payment shown → **Start (paid)**. Use **Pause** / **Stop** when needed. You can also open it from Walk-ins → **Open walk-in desk**.
- **Take a payment:** Payments → **+ New payment** → choose what they pay for (price fills in) → type the cash received → **Record payment** → print the receipt. For a member, pick them to renew their membership (or press **Collect payment** on their page). Walk-ins: **Collect payment** in the walk-in desk.
- **Fix a payment mistake:** Payments → **Edit** (name / note) or, admin, **Void** and record a new one.
- **Change a price or duration:** Rates → **Edit rates** (admin) → change the number, unit or price (each change saves right away) → **Done editing**.
- **Make a backup walk-in QR:** Walk-ins → **+ Backup QR** (admin). To disable a damaged one, press **Remove** next to it.
- **Open or close the gym:** Overview → **Close gym** / **Open gym** (admin).

### D. If the page will not open
- "This site can't be reached": Apache is not started in XAMPP, or the folder is not in `C:\xampp\htdocs\`.
- Blank page or "Something went wrong": run `C:\xampp\php\php.exe scripts\check.php` from the project folder. It tells you what is missing.
- "Wrong email or password": the user is not in Firebase Authentication, or the email is not listed in `admin_emails` in `config.php`. Five wrong tries lock the account for 15 minutes.
- "Your session ended": you were inactive for 30 minutes. Sign in again.

## Requirements
- PHP 8.0+ with `curl`, `openssl` and `mbstring` enabled (XAMPP has them; if not, remove the `;` before the line in `php.ini`)
- A Firebase project
- **No Composer needed.** The app has its own small Firebase client (`includes/firebase.php`).

## Setup
1. **Firebase console**
   - Build → **Authentication** → enable **Email/Password**, then add each staff user.
   - Build → **Realtime Database** → create a database, then paste `database.rules.json` into the **Rules** tab and publish (locks out all browser/app clients; the PHP server uses the service account, which bypasses rules).
   - Project settings → **Service accounts** → *Generate new private key*. Save the JSON **outside the web root** if you can (see Security below).
   - Project settings → General → copy the **Web API key**.
2. **Edit `config.php`**: `service_account` path, `database_url`, `web_api_key`, and the `admin_emails` map (email → `admin` or `staff`). Every listed email must also exist in Firebase Authentication.
3. **Check your setup**: `php scripts/check.php` (with XAMPP: `C:\xampp\php\php.exe scripts\check.php`). It tells you exactly what is wrong, if anything.
4. **(Optional) sample data**: `php seed.php`
5. **(Recommended) self-host the two JS libraries**: `php scripts/install-vendor.php`
6. **Run**
   - XAMPP: copy the folder to `htdocs/fitsync-admin` and open `http://localhost/fitsync-admin/login.php`
   - or: `php -S localhost:8000` in this folder, then `http://localhost:8000/login.php` (local testing only: `.htaccess` is ignored by the built-in server)

## Roles
| | admin | staff |
|---|:--:|:--:|
| View members, visits, check-ins | ✔ | ✔ |
| Add / edit members, extend pass | ✔ | ✔ |
| Schedule / cancel visits, check in/out | ✔ | ✔ |
| Notice to one member | ✔ | ✔ |
| Delete a member | ✔ | ✖ |
| Run the walk-in desk (add / start / pause / stop) | ✔ | ✔ |
| Edit rates, add / remove backup walk-in QR | ✔ | ✖ |
| Record a payment, edit its name / note, print a receipt | ✔ | ✔ |
| Void or delete a payment, delete a walk-in or visit | ✔ | ✖ |
| Open/close gym, change capacity | ✔ | ✖ |
| Bulk notices (all / expiring) | ✔ | ✖ |
| View audit log | ✔ | ✖ |

Roles are enforced on the server for every request, not just hidden in the interface.

## Security: what is built in
**Authentication & sessions**
- Passwords are checked by Firebase Authentication; this app never stores or sees stored passwords.
- Only emails listed in `config.php` can enter, even if they have a Firebase account.
- Sessions: HttpOnly, SameSite=Strict, `Secure` on HTTPS, strict mode, ID regenerated on login (stops session fixation).
- Idle timeout (30 min) and hard limit (8 h), both configurable. A session is also dropped if it shows up with a different browser fingerprint.
- Login lockout: 5 failed attempts locks that IP and that email for 15 minutes (stored in Firebase, so it survives restarts). Failures also add a small random delay, and the error message never says whether the email or the password was wrong.
- Sign-out is a CSRF-protected POST.

**Request protection**
- CSRF token on every state-changing form (constant-time comparison).
- All output is HTML-escaped; Content-Security-Policy uses a per-request nonce for scripts, blocks framing, plugins and foreign form targets.
- Headers: `X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy: no-referrer`, `Permissions-Policy` (camera only for this site), `Cache-Control: no-store` (so pages with member data are not cached), HSTS on HTTPS.
- HTTPS is forced outside localhost (`force_https`); set `allowed_hosts` in production.

**Data**
- Every input is trimmed, length-limited and validated on the server (member ID format, dates, email, phone, plan list). Member IDs must match `FS-YYYY-NNN`, so nothing can be used to reach other database paths.
- Database rules deny all direct client access; only the server (service account) reads and writes.
- Errors are logged to the PHP error log and never shown to the browser, so keys and paths don't leak.
- Audit log records logins (and failures/lockouts), member create/edit/extend/delete, check-ins, visits, notices and gym changes.

## Security: what you must do when you deploy
1. **Use HTTPS.** Camera scanning and secure cookies both require it. Free certificates: Let's Encrypt, or Cloudflare.
2. **Keep the service account key private.** Put it outside the web root and point `service_account` to it. Never commit it (`.gitignore` already excludes it) and never email or chat it. If it ever leaks: Firebase console → Service accounts → delete the key and generate a new one.
3. **Rotate the Web API key** if it is exposed publicly, and restrict it in Google Cloud Console → APIs & Services → Credentials (limit to *Identity Toolkit API*, and to your server's IP if it has a fixed one).
4. **Use strong staff passwords** and turn on Firebase's password policy. Give each person their own account, never a shared one. Remove the account from `admin_emails` and Firebase Authentication when someone leaves.
5. Keep the **admin** role to as few people as possible.
6. Set `allowed_hosts`, and leave `trust_proxy` as `false` unless you are really behind a trusted proxy.
7. Review the **Audit log** regularly.
8. Keep PHP updated (XAMPP releases include security fixes).
9. Back up the database (Realtime Database → Backups, or export the JSON regularly).
10. Member data (names, phones, birthdates, addresses) is personal data. In the Philippines this falls under the **Data Privacy Act of 2012 (RA 10173)**: collect only what you need, tell members how it is used, restrict who can see it, and delete it when it is no longer needed.

## Notes
- Camera scanning needs **HTTPS or localhost** and camera permission. Manual ID entry always works.
- Everything is read and filtered in PHP, which is fine for a gym-sized dataset. For thousands of members, add `.indexOn` rules and query by child.

## Database layout (Realtime Database)
```
members/{FS-2026-501}   fn, ln, email, phone, bd, type, exp, region, city, brgy, inside, created, created_by
visits/{pushId}         mid, date (Y-m-d), slot, st (Scheduled | Checked in | Cancelled), created
checkins/{pushId}       mid, in (unix), out (unix, 0 while inside), by   (walk-in sessions are logged here too, mid = WALK-0001, walk = 1)
notices/{pushId}        type, body, to, count, at, by
notifications/{mid}/{pushId}   type, body, at, read     <- for the member mobile app
settings/gym            open, cap, hours
payments/{pushId}       no (PAY-000001), item, cat, amount, tendered, change, method (Cash), mid, wid, payer, status (paid | void), note, at, by, void_*
rates/{id}              cat (Gym | Walk-in | Coach | Locker), name, days, mins, price, desc, ord
walkins/{WALK-0001}     name, status (waiting | running | paused | done), rem (seconds left), t0, price, created, by, ck, ended, reason
walkqr/{code}           label, ord      <- shared walk-in QR codes (FS-WALKIN, FS-WALKIN-B1, ...)
audit/{pushId}          who, action, target, detail, ip, at
security/throttle/...   login-attempt counters (hashed keys)
```
The member QR code encodes the member ID (e.g. `FS-2026-501`).

## Files
```
login.php / logout.php     staff authentication
index.php                  Overview
members.php / member.php   member list, profile, add/edit, QR
visits.php                 visit scheduling
checkins.php               QR / manual check-in and check-out log
walkins.php                walk-in QR codes, desk, timers
payments.php               payments, receipts, totals
rates.php                  rate board (view / admin edit)
notices.php                notifications
audit.php                  audit log (admin)
includes/firebase.php      built-in Firebase client (service-account sign-in + Realtime Database REST)
includes/bootstrap.php     security layer, helpers, check-in logic
includes/walkin.php        rates + walk-in sessions + walk-in QR (data layer)
includes/payments.php      cash payments + receipt (data layer)
scripts/check.php          setup self-test
includes/layout.php        shared sidebar layout
scripts/install-vendor.php optional: self-host JS libraries
assets/                    style.css, app.js
```

## Using Cloud Firestore instead of Realtime Database

1. Firebase console > Build > **Firestore Database** > Create database (production mode; pick a nearby location such as `asia-southeast1`).
2. Paste `firestore.rules` into the Rules tab and Publish. The app uses the service account, which bypasses rules, so everything else stays locked.
3. In `config.php` add:
   ```php
   'database' => 'firestore',
   // 'firestore_database' => '(default)',   // only if you created a named database
   ```
4. (Optional, to keep existing data) `php scripts/migrate-to-firestore.php` while `database_url` is still in config.php.
5. `php scripts/check.php` - it should say it connected to Cloud Firestore.

Data layout: collections `members`, `visits`, `checkins`, `notices`, `audit`, `throttle`, `payments`, `rates`, `walkins`, `walkqr`, the document `settings/gym`, and each member's inbox at `notifications/<member id>/items/<id>`.
Set `'database' => 'rtdb'` (or remove the line) to go back to Realtime Database.


## 2-step verification (email code)
1. Open `config.php` and fill in the `'mail'` block. For Gmail: Google Account → Security → 2-Step Verification → **App passwords**, create one, then put your address in `user` and the 16-character password in `pass`.
2. Run `php scripts/check.php` - it confirms mail is configured.
3. Sign in: after the password you get a pop-up asking for the 6-digit code that was emailed to you. Codes expire after 10 minutes, 5 wrong tries cancel the sign-in, *Resend Code* waits 30 seconds.
4. *Trust this device* stores a hashed token in the database collection `trusted` and a cookie for 30 days. Delete a document in `trusted` to revoke a device.
5. To turn it off: `'twofa_enabled' => false`. For local testing without email, set `'twofa_dev_log' => true` (localhost only): the code is written to the PHP error log.

## Look & feel
The interface follows the FitSync Admin UI v4 design (Bright Fitness red / yellow / ink). Only `assets/style.css`, `assets/logo.png`, `includes/layout.php` and the page markup changed - the Firebase connection, database code and `config.php` keys are untouched.
