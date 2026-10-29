<?php
declare(strict_types=1);
/* =====================================================================
 * "Tap Yes" sign-in approvals (login.php, approve.php, signin_prompt.php)
 *
 * After the password is right, a person can approve the sign-in instead of typing a code:
 *   kind 'device' : a prompt appears on another device that is already signed in to FitSync Admin (same account).
 *   kind 'email'  : the account email gets a link; opening it on any device shows Yes / No.
 * Requests live in the database at signin_req/<hash of account>/<id>, last 5 minutes and can be answered once.
 * The sign-in page polls for the answer; only the browser that started the request (its session) can finish the sign-in.
 * ===================================================================== */

const SIGNIN_REQ_LIFETIME = 300;

function sr_user(string $email): string
{
    return substr(hash('sha256', strtolower($email) . '|' . ($GLOBALS['CFG']['web_api_key'] ?? '')), 0, 32);
}

function sr_path(string $user, string $id = ''): string
{
    return 'signin_req/' . $user . ($id !== '' ? '/' . $id : '');
}

/** Create a request. Returns id, secret token (for the email link), the 2-digit number both screens show, and the user key. */
function sr_create(string $email, string $kind): array
{
    $user = sr_user($email);
    $old = db()->getReference(sr_path($user))->getValue();
    if (is_array($old)) {   // tidy up expired / answered requests of this account
        foreach ($old as $k => $r) {
            if (!is_array($r) || (int)($r['exp'] ?? 0) < time() || ($r['st'] ?? '') !== 'pending') {
                db()->getReference(sr_path($user, (string)$k))->remove();
            }
        }
    }
    $id = bin2hex(random_bytes(12));
    $tok = bin2hex(random_bytes(32));
    $num = random_int(10, 99);
    db()->getReference(sr_path($user, $id))->set([
        'th'   => hash('sha256', $tok),
        'st'   => 'pending',
        'kind' => $kind,
        'num'  => $num,
        'at'   => time(),
        'exp'  => time() + SIGNIN_REQ_LIFETIME,
        'ip'   => client_ip(),
        'ua'   => mb_substr((string)($_SERVER['HTTP_USER_AGENT'] ?? ''), 0, 120),
    ]);
    return ['id' => $id, 'tok' => $tok, 'num' => $num, 'user' => $user, 'kind' => $kind];
}

function sr_get(string $user, string $id): ?array
{
    if (!preg_match('/^[a-f0-9]{32}$/', $user) || !preg_match('/^[a-f0-9]{24}$/', $id)) return null;
    $r = db()->getReference(sr_path($user, $id))->getValue();
    return is_array($r) ? $r : null;
}

/** 'pending' | 'approved' | 'denied' | 'expired' | 'none' */
function sr_status(string $user, string $id): string
{
    $r = sr_get($user, $id);
    if (!$r) return 'none';
    $st = (string)($r['st'] ?? 'pending');
    if ($st === 'pending' && (int)($r['exp'] ?? 0) < time()) return 'expired';
    return $st;
}

/** Answer a pending request. Returns false if it was already answered or has expired. */
function sr_answer(string $user, string $id, bool $yes): bool
{
    if (sr_status($user, $id) !== 'pending') return false;
    $r = sr_get($user, $id);
    if (!$r) return false;
    // set() the whole record instead of update(): on Firestore a request lives in a field of signin_req/<user>,
    // and update() only accepts document paths (it threw "Something went wrong" when Yes / No was tapped).
    db()->getReference(sr_path($user, $id))->set(array_merge($r, ['st' => $yes ? 'approved' : 'denied', 'ans' => time()]));
    return true;
}

function sr_delete(string $user, string $id): void
{
    if (preg_match('/^[a-f0-9]{24}$/', $id)) db()->getReference(sr_path($user, $id))->remove();
}

/** Pending 'device' prompts for an account, newest first (shown on the already signed-in device). */
function sr_prompts(string $email): array
{
    $user = sr_user($email);
    $all = db()->getReference(sr_path($user))->getValue();
    $out = [];
    if (!is_array($all)) return $out;
    foreach ($all as $id => $r) {
        if (!is_array($r) || ($r['kind'] ?? '') !== 'device' || ($r['st'] ?? '') !== 'pending' || (int)($r['exp'] ?? 0) < time()) continue;
        $out[] = ['id' => (string)$id, 'num' => (int)($r['num'] ?? 0), 'ip' => (string)($r['ip'] ?? ''), 'ua' => (string)($r['ua'] ?? ''), 'at' => (int)($r['at'] ?? 0)];
    }
    usort($out, fn($a, $b) => $b['at'] <=> $a['at']);
    return array_slice($out, 0, 1);
}

/** Absolute address of this admin folder (set 'app_url' in config.php for emailed links). */
function app_base_url(): string
{
    $u = trim((string)cfg('app_url'));
    if ($u !== '') return rtrim($u, '/') . '/';
    $host = (string)($_SERVER['HTTP_HOST'] ?? 'localhost');
    $dir = rtrim(str_replace('\\', '/', dirname((string)($_SERVER['SCRIPT_NAME'] ?? '/'))), '/');
    return (is_https() ? 'https' : 'http') . '://' . $host . $dir . '/';
}

/** Email the approval link. Returns false if the email could not be sent. */
function sr_mail(string $email, array $r): bool
{
    $gym = (string)cfg('gym_name');
    $link = app_base_url() . 'approve.php?u=' . $r['user'] . '&i=' . $r['id'] . '&t=' . $r['tok'];
    $text = "Someone is signing in to $gym FitSync Admin with your account.\n\nThe number on the sign-in screen is {$r['num']}.\nOpen this link and tap Yes only if that number matches:\n$link\n\nIt expires in 5 minutes. If this wasn't you, tap No or ignore this email and change your password.";
    $html = '<div style="font-family:Arial,sans-serif;background:#0A0A0A;padding:28px"><div style="max-width:420px;margin:auto;background:#171717;border-radius:16px;padding:28px;color:#fff;text-align:center">'
          . '<div style="font-size:13px;letter-spacing:2px;color:#9b9b9b;text-transform:uppercase">' . e($gym) . ' · FitSync Admin</div>'
          . '<h2 style="margin:10px 0 4px">Approve this sign-in?</h2><p style="color:#9b9b9b;margin:0 0 16px">Tap Yes only if the number matches your sign-in screen</p>'
          . '<div style="font-size:42px;font-weight:800;letter-spacing:6px;color:#FFE600;margin-bottom:18px">' . (int)$r['num'] . '</div>'
          . '<a href="' . e($link) . '" style="display:block;background:#FFE600;color:#0A0A0A;font-weight:700;text-decoration:none;border-radius:10px;padding:14px 0">Review sign-in</a>'
          . '<p style="color:#9b9b9b;font-size:13px;margin-top:18px">Expires in 5 minutes. If this wasn\'t you, tap No on the next page and change your password.</p></div></div>';
    return send_mail($email, 'Approve your ' . $gym . ' sign-in', $text, $html);
}

/** Heads-up email for a "device" prompt. The prompt itself appears inside FitSync Admin on an already signed-in device
 *  (it is not an email), so this notice makes sure the person still hears about it when no device is signed in.
 *  Best effort: returns false on failure, and the sign-in carries on either way. */
function sr_mail_device_notice(string $email, array $r): bool
{
    $gym = (string)cfg('gym_name');
    $text = "Someone entered your $gym FitSync Admin password and is waiting for approval.\n\nThe number on the sign-in screen is {$r['num']}.\nOpen FitSync Admin on a phone or tablet that is already signed in to this account, and tap Yes only if the prompt shows the same number.\n\nNo device signed in? Go back to the sign-in screen and choose \"Tap Yes on the device your recovery email is signed into\" to get an approval link, or use the emailed code.\n\nThe request expires in 5 minutes. If this wasn't you, ignore this email and change your password.";
    $html = '<div style="font-family:Arial,sans-serif;background:#0A0A0A;padding:28px"><div style="max-width:420px;margin:auto;background:#171717;border-radius:16px;padding:28px;color:#fff;text-align:center">'
          . '<div style="font-size:13px;letter-spacing:2px;color:#9b9b9b;text-transform:uppercase">' . e($gym) . ' · FitSync Admin</div>'
          . '<h2 style="margin:10px 0 4px">Sign-in waiting for approval</h2><p style="color:#9b9b9b;margin:0 0 16px">Open FitSync Admin on a device that is already signed in and tap Yes if it shows this number</p>'
          . '<div style="font-size:42px;font-weight:800;letter-spacing:6px;color:#FFE600;margin-bottom:18px">' . (int)$r['num'] . '</div>'
          . '<p style="color:#9b9b9b;font-size:13px;margin-top:18px">No device signed in? Go back to the sign-in screen and choose the recovery email option. Expires in 5 minutes. If this wasn\'t you, ignore this email and change your password.</p></div></div>';
    return send_mail($email, 'Sign-in waiting for approval · ' . $gym, $text, $html);
}
