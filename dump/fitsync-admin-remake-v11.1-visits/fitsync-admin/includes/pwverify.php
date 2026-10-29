<?php
declare(strict_types=1);
/* =====================================================================
 * Password helpers
 *
 *  1. Changing an account password in account.php: a 6-digit code is emailed to the signed-in admin first
 *     (pwchg_*). The password is only saved after the code is entered.
 *  2. "Forgot password?" on login.php: a reset link is emailed to the address that was typed, but only when
 *     that address is a registered admin/staff login (fp_*). The new password is saved in Firebase Authentication.
 * ===================================================================== */
require_once __DIR__ . '/mailer.php';
require_once __DIR__ . '/signin.php';

const PWCHG_LIFETIME = 600;     // emailed code is valid for 10 minutes
const PWCHG_MAX_TRIES = 5;      // wrong codes before the change is cancelled
const FP_LIFETIME = 1800;       // reset link is valid for 30 minutes
const FP_COOLDOWN = 60;         // seconds before another reset email can be sent for the same account

/** Same look as the sign-in emails. */
function pw_mail_html(string $title, string $lead, string $big, string $foot): string
{
    $gym = (string)cfg('gym_name');
    return '<div style="font-family:Arial,sans-serif;background:#0A0A0A;padding:28px"><div style="max-width:420px;margin:auto;background:#171717;border-radius:16px;padding:28px;color:#fff;text-align:center">'
         . '<div style="font-size:13px;letter-spacing:2px;color:#9b9b9b;text-transform:uppercase">' . e($gym) . ' · FitSync Admin</div>'
         . '<h2 style="margin:10px 0 4px">' . e($title) . '</h2><p style="color:#9b9b9b;margin:0 0 18px">' . e($lead) . '</p>'
         . $big
         . '<p style="color:#9b9b9b;font-size:13px;margin-top:18px">' . e($foot) . '</p></div></div>';
}

/** Server-side password rules for the forgot-password form (same rules the pop-up shows). */
function fp_password_problem(string $pw): string
{
    if (strlen($pw) < 8) return 'Use at least 8 characters.';
    if (strlen($pw) > 128) return 'Use 128 characters or fewer.';
    if (!preg_match('/[a-z]/', $pw) || !preg_match('/[A-Z]/', $pw)) return 'Use both upper and lower case letters.';
    if (!preg_match('/[\d\W_]/', $pw)) return 'Add a number or a symbol.';
    return '';
}

/* ---------------------------------------------------------------------
 * 1. Emailed code before a password is changed in account.php
 * ------------------------------------------------------------------- */

/** Email a fresh 6-digit code to $to. Returns the state to keep in the session, or null if the email could not be sent. */
function pwchg_issue(string $to): ?array
{
    $code = str_pad((string)random_int(0, 999999), 6, '0', STR_PAD_LEFT);
    $salt = bin2hex(random_bytes(16));
    $gym = (string)cfg('gym_name');
    $text = "Your $gym FitSync Admin password change code is $code.\n\nSomeone (hopefully you) is changing an account password in FitSync Admin. Enter this code to confirm it. It expires in 10 minutes.\n\nIf this was not you, do not share the code and change your own password.";
    $big = '<div style="font-size:38px;font-weight:800;letter-spacing:10px;color:#0A0A0A;background:#FFE600;border-radius:12px;padding:14px 0">' . $code . '</div>';
    $html = pw_mail_html('Confirm password change', 'Enter this code to confirm the new password', $big, 'Expires in 10 minutes. If this was not you, do not share the code and change your own password.');
    if (!send_mail($to, "$code is your $gym password change code", $text, $html)) return null;
    return ['hash' => hash_hmac('sha256', $code, $salt), 'salt' => $salt, 'exp' => time() + PWCHG_LIFETIME, 'sent' => time(), 'tries' => 0];
}

function pwchg_code_ok(array $c, string $code): bool
{
    return hash_equals((string)($c['hash'] ?? ''), hash_hmac('sha256', $code, (string)($c['salt'] ?? '')));
}

/** Tell an account holder that their password was changed (best effort). */
function pw_changed_notice(string $to, string $by): bool
{
    $gym = (string)cfg('gym_name');
    $text = "The password of your $gym FitSync Admin login was changed" . ($by !== '' ? " by $by" : '') . ".\n\nIf this was not you, contact your administrator right away.";
    $html = pw_mail_html('Password changed', 'The password of your login was changed' . ($by !== '' ? ' by ' . $by : ''), '', 'If this was not you, contact your administrator right away.');
    return send_mail($to, "Your $gym FitSync Admin password was changed", $text, $html);
}

/* ---------------------------------------------------------------------
 * 2. Forgot password (login.php)
 * ------------------------------------------------------------------- */

function fp_key(string $email): string
{
    return substr(hash('sha256', 'pwreset|' . strtolower($email) . '|' . (string)(cfg('web_api_key') ?? '')), 0, 32);
}

function fp_get(string $key): ?array
{
    if (!preg_match('/^[a-f0-9]{32}$/', $key)) return null;
    $r = db()->getReference('pwreset/' . $key)->getValue();
    return is_array($r) ? $r : null;
}

function fp_remove(string $key): void
{
    if (preg_match('/^[a-f0-9]{32}$/', $key)) db()->getReference('pwreset/' . $key)->remove();
}

/** Email a reset link to $email. Returns 'sent', 'wait' (one was sent a moment ago) or 'fail' (mail could not be sent). */
function fp_send(string $email): string
{
    $email = strtolower($email);
    $key = fp_key($email);
    $old = fp_get($key);
    if ($old && time() - (int)($old['at'] ?? 0) < FP_COOLDOWN) return 'wait';

    $tok = bin2hex(random_bytes(32));
    db()->getReference('pwreset/' . $key)->set([
        'email' => $email,
        'th'    => hash('sha256', $tok),
        'at'    => time(),
        'exp'   => time() + FP_LIFETIME,
        'ip'    => client_ip(),
    ]);

    $gym = (string)cfg('gym_name');
    $link = app_base_url() . 'login.php?reset=' . $key . '.' . $tok;
    $text = "Someone asked to reset the password of your $gym FitSync Admin login.\n\nOpen this link to choose a new password (valid for 30 minutes):\n$link\n\nIf this wasn't you, ignore this email. Your password stays the same.";
    $big = '<a href="' . e($link) . '" style="display:block;background:#FFE600;color:#0A0A0A;font-weight:700;text-decoration:none;border-radius:10px;padding:14px 0">Reset password</a>';
    $html = pw_mail_html('Reset your password', 'Tap the button to choose a new password', $big, 'This link expires in 30 minutes. If this was not you, ignore this email. Your password stays the same.');
    if (!send_mail($email, "Reset your $gym FitSync Admin password", $text, $html)) {
        fp_remove($key);
        return 'fail';
    }
    return 'sent';
}

/** Check the "key.token" value from a reset link. Returns the stored request (with 'key') or null. */
function fp_check(string $param): ?array
{
    if (!preg_match('/^([a-f0-9]{32})\.([a-f0-9]{64})$/', $param, $m)) return null;
    $r = fp_get($m[1]);
    if (!$r || (int)($r['exp'] ?? 0) < time()) return null;
    if (!hash_equals((string)($r['th'] ?? ''), hash('sha256', $m[2]))) return null;
    $r['key'] = $m[1];
    return $r;
}
