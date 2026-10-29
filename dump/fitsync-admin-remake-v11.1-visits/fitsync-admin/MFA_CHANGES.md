# Multi-factor sign-in (pop-up)

After the password is right, login.php opens "Choose how to sign in":

| Option | Status |
|---|---|
| Use your passkey | UI only (key icon, no WebAuthn yet) |
| Tap Yes on your phone or tablet | **Works.** A prompt appears on any device already signed in to the same account (assets/signin-prompt.js -> signin_prompt.php). Both screens show the same 2-digit number. A heads-up email with the number is also sent (best effort) so you hear about it even if no device is signed in, and the screen offers "Email me an approval link instead". |
| Get a verification code at (email) | **Works.** The code is emailed only when this option is chosen. |
| Tap Yes on the device your recovery email is signed into | **Works.** The account email gets an "Approve this sign-in?" link (approve.php) with Yes / No. |
| Try another way / Forgot password | UI only |

The 2-Step Verification (authenticator app) option was removed.

New files: includes/signin.php, includes/mfa_modal.php, approve.php, signin_prompt.php, assets/mfa.css, assets/mfa.js, assets/signin-prompt.js, mfa-preview.html (static design preview).
Changed: login.php, includes/bootstrap.php (background polling no longer keeps a session alive), includes/layout.php, config.php (`app_url`).

Requests are stored at `signin_req/<account hash>/<id>` (5 minutes, single answer). Set `app_url` in config.php (e.g. 'https://admin.yourgym.com/') so the emailed link always points to your real site.
To reset "Trust this device": delete the `fitsync_td` cookie, or the `trusted` node in the database.

Fix: answering a request (Yes / No, from approve.php or the signed-in device) used update() on a Firestore field path and threw "Something went wrong"; sr_answer() now writes the record with set().

## Password changes (email verification + Forgot password)

**Account page (account.php) - changing a password now needs an email code.**
Typing a new password and pressing Save no longer saves it straight away. A 6-digit code is emailed to the signed-in admin
(valid 10 minutes, 5 tries, resend limited). The password is saved in Firebase Authentication only after the code is entered.
Staff logins also get a "your password was changed" email. Other edits (name, phone, email) still save immediately.

**Forgot password (login page) is now real.** Before, the pop-up was a preview: it sent nothing and "Update password" only
showed a success screen, so the old password kept working.
- The reset link is emailed to the address that was typed, but only if it is a registered admin/staff login (config.php `admin_emails`)
  that exists in Firebase Authentication. The screen gives the same answer for any address, so it cannot be used to find out who has an account
  or to send email to strangers.
- The link (`login.php?reset=...`) is single use, valid 30 minutes, stored hashed at `pwreset/<hash>`, one email per minute per account.
- The new password (8+ chars, upper + lower case, number or symbol) is saved in Firebase Authentication, and a "password changed" email is sent.

New: includes/pwverify.php. Changed: account.php, login.php, includes/mfa_modal.php, includes/authadmin.php (getUserByEmail), assets/mfa.js.
