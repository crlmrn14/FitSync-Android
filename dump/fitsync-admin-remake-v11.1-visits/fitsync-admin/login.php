<?php
declare(strict_types=1);
require __DIR__ . '/includes/bootstrap.php';
require __DIR__ . '/includes/theme.php';   // Appearance page: the applied theme also styles this page
require __DIR__ . '/includes/mailer.php';       // 2-step verification (email code)
require __DIR__ . '/includes/signin.php';       // "Tap Yes" approvals
require __DIR__ . '/includes/pwverify.php';     // Forgot password (emailed reset link)
require_once __DIR__ . '/includes/authadmin.php';

if (!empty($_SESSION['admin'])) redirect('index.php');

const OTP_MAX_TRIES = 5;      // wrong codes before the sign-in is cancelled
const OTP_MAX_RESENDS = 3;
const OTP_RESEND_WAIT = 30;   // seconds between "Resend Code" presses
const OTP_LIFETIME = 900;     // the whole verification step must finish within 15 minutes

/** Final step: the person is fully authenticated. Same session setup as before 2-step was added. */
function finish_login(string $email, string $role, string $uid): void
{
    session_regenerate_id(true);                 // prevents session fixation
    $_SESSION = [];
    $_SESSION['admin'] = $email;
    $_SESSION['role']  = $role;
    $_SESSION['uid']   = $uid;
    $_SESSION['born']  = time();
    $_SESSION['last']  = time();
    $_SESSION['ua']    = hash('sha256', $_SERVER['HTTP_USER_AGENT'] ?? '');
    throttle_clear($email);
    audit('login', $email, $role);
    redirect('index.php');
}

$error = '';
$info = '';
$flash = flash();
if ($flash) { if ($flash[1] === 'ok') $info = $flash[0]; else $error = $flash[0]; }

// A half-finished sign-in that is too old is discarded
if (!empty($_SESSION['pending']) && time() - (int)($_SESSION['pending']['born'] ?? 0) > OTP_LIFETIME) {
    unset($_SESSION['pending']);
    $error = 'Your verification timed out. Please sign in again.';
}

// Sign-in page asks "has my Tap Yes request been answered?" (answers only for the browser that started it)
if (($_GET['poll'] ?? '') === '1') {
    header('Content-Type: application/json; charset=utf-8');
    $pp = $_SESSION['pending'] ?? null;
    $st = ($pp && !empty($pp['req'])) ? sr_status((string)$pp['req']['user'], (string)$pp['req']['id']) : 'none';
    session_write_close();
    echo json_encode(['st' => $st]);
    exit;
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $action = (string)($_POST['action'] ?? 'login');
    $p = $_SESSION['pending'] ?? null;

    /* ---------- 2-step: close the pop-up / go back ---------- */
    if ($action === 'cancel') {
        if ($p) audit('login.2fa_cancel', (string)$p['email']);
        unset($_SESSION['pending']);
        redirect('login.php');
    }

    /* ---------- Forgot password: email a reset link to the address that was typed ---------- */
    if ($action === 'fp_send' || $action === 'fp_resend') {
        $typed = $action === 'fp_resend'
            ? (string)($_SESSION['fp_email'] ?? '')
            : strtolower(clean_text((string)($_POST['fp_email'] ?? ''), 160));
        $_SESSION['fp_show'] = 'fp1';
        if (!filter_var($typed, FILTER_VALIDATE_EMAIL)) {
            flash('Enter a valid email address.', 'err');
        } elseif ((int)($_SESSION['fp_sends'] ?? 0) >= 6) {
            flash('Too many reset requests. Please try again later.', 'err');
        } else {
            $_SESSION['fp_sends'] = (int)($_SESSION['fp_sends'] ?? 0) + 1;
            $_SESSION['fp_email'] = $typed;
            $_SESSION['fp_show'] = 'fp2';
            // Only registered admin/staff logins get an email (so this page cannot be used to spam other people),
            // and the answer on screen is the same either way.
            if (role_for_email($typed) !== null) {
                $u = null;
                try {
                    $u = auth_admin()->getUserByEmail($typed);
                } catch (Throwable $t) {
                    error_log('[FitSync] forgot password lookup failed: ' . $t->getMessage());
                }
                if ($u && empty($u['disabled'])) {
                    $res = fp_send($typed);
                    audit('login.pw_reset_' . $res, $typed);
                    if ($res === 'fail') {
                        $m = 'We could not send the reset email. Check the mail settings in config.php, or ask the administrator.';
                        if (is_local() && !empty($GLOBALS['MAIL_LAST_ERROR'])) $m .= ' [Reason, shown only on localhost: ' . $GLOBALS['MAIL_LAST_ERROR'] . ']';
                        flash($m, 'err');
                    } elseif ($res === 'wait') {
                        flash('A reset email was just sent. Please wait a minute before asking for another one.', 'err');
                    }
                } else {
                    audit('login.pw_reset_noaccount', $typed);
                }
            } else {
                audit('login.pw_reset_notallowed', $typed);
            }
        }
        redirect('login.php');
    }

    /* ---------- Forgot password: save the new password (reset link from the email) ---------- */
    if ($action === 'fp_reset') {
        $param = (string)($_POST['rt'] ?? '');
        $rec = fp_check($param);
        if (!$rec) {
            flash('That reset link is not valid or has expired. Request a new one.', 'err');
            $_SESSION['fp_show'] = 'fp1';
            redirect('login.php');
        }
        $pw = (string)($_POST['np1'] ?? '');
        $why = fp_password_problem($pw);
        if ($why === '' && !hash_equals($pw, (string)($_POST['np2'] ?? ''))) $why = 'The two passwords do not match.';
        if ($why !== '') {
            flash($why, 'err');
            redirect('login.php?reset=' . urlencode($param));
        }
        $em = strtolower((string)$rec['email']);
        try {
            $u = role_for_email($em) !== null ? auth_admin()->getUserByEmail($em) : null;
            if (!$u) throw new RuntimeException('This account is not allowed to sign in here.');
            auth_admin()->updateUser((string)$u['uid'], ['password' => $pw]);   // saved in Firebase Authentication
        } catch (Throwable $t) {
            error_log('[FitSync] password reset failed: ' . $t->getMessage());
            audit('login.pw_reset_failed', $em);
            flash('We could not save the new password: ' . $t->getMessage(), 'err');
            redirect('login.php?reset=' . urlencode($param));
        }
        fp_remove((string)$rec['key']);
        throttle_clear($em);
        audit('login.pw_reset_done', $em);
        pw_changed_notice($em, '');
        unset($_SESSION['fp_email'], $_SESSION['fp_sends']);
        $_SESSION['fp_show'] = 'fp4';
        redirect('login.php');
    }

    /* ---------- Email code: sent only when the person picks "Get a verification code" ---------- */
    if ($action === 'email_code' && $p) {
        $_SESSION['pending']['show'] = 'emailcode';
        if (!empty($p['hash']) && time() < (int)($p['exp'] ?? 0)) {
            // a valid code is already on its way; just show the form
        } elseif (twofa_issue((string)$p['email'])) {
            audit('login.2fa_sent', (string)$p['email']);
            flash('A code was sent to your email.');
        } else {
            audit('login.2fa_mail_failed', (string)$p['email']);
            $m = 'We could not email your verification code. Check the mail settings in config.php, or ask the administrator.';
            if (is_local() && !empty($GLOBALS['MAIL_LAST_ERROR'])) $m .= ' [Reason, shown only on localhost: ' . $GLOBALS['MAIL_LAST_ERROR'] . ']';
            flash($m, 'err');
            $_SESSION['pending']['show'] = 'chooser';
        }
        redirect('login.php');
    }

    /* ---------- Tap Yes: send the request (phone/tablet prompt or email link). Also used by "Resend". ---------- */
    if ($action === 'tap_start' && $p) {
        $kind = (($_POST['kind'] ?? '') === 'email') ? 'email' : 'device';
        $em = (string)$p['email'];
        if (($p['taps'] ?? 0) >= 6) {
            flash('Too many requests. Close this window and sign in again.', 'err');
            $_SESSION['pending']['show'] = 'chooser';
        } elseif (!empty($p['req']) && $p['req']['kind'] === $kind && time() - (int)$p['req']['at'] < 15 && sr_status((string)$p['req']['user'], (string)$p['req']['id']) === 'pending') {
            flash('Please wait a few seconds before sending another request.', 'err');   // same request is still waiting
        } else {
            if (!empty($p['req'])) sr_delete((string)$p['req']['user'], (string)$p['req']['id']);
            unset($_SESSION['pending']['req']);
            $r = sr_create($em, $kind);
            $_SESSION['pending']['taps'] = (int)($p['taps'] ?? 0) + 1;
            if ($kind === 'email' && !sr_mail($em, $r)) {
                sr_delete($r['user'], $r['id']);
                flash('We could not email the approval request. Check the mail settings in config.php, or use another way.', 'err');
                $_SESSION['pending']['show'] = 'chooser';
            } else {
                $_SESSION['pending']['req'] = ['id' => $r['id'], 'user' => $r['user'], 'kind' => $kind, 'num' => $r['num'], 'at' => time()];
                audit('login.tap_sent', $em, $kind);
                // The phone/tablet prompt lives inside the app, so also send a heads-up email (best effort) in case no device is signed in.
                if ($kind === 'device') {
                    $sent = sr_mail_device_notice($em, $r);
                    audit($sent ? 'login.tap_notice_sent' : 'login.tap_notice_failed', $em);
                }
            }
        }
        redirect('login.php');
    }

    /* ---------- Tap Yes: the request was approved, finish the sign-in ---------- */
    if ($action === 'tap_done' && $p && !empty($p['req'])) {
        $q = $p['req'];
        if (sr_status((string)$q['user'], (string)$q['id']) === 'approved') {
            sr_delete((string)$q['user'], (string)$q['id']);
            audit('login.tap_ok', (string)$p['email'], (string)$q['kind']);
            finish_login((string)$p['email'], (string)$p['role'], (string)$p['uid']);
        }
        flash('That request has not been approved yet.', 'err');
        redirect('login.php');
    }

    /* ---------- 2-step: resend code ---------- */
    if ($action === 'resend' && $p) {
        $wait = OTP_RESEND_WAIT - (time() - (int)($p['sent'] ?? 0));
        if ($wait > 0) {
            flash('Please wait ' . $wait . ' seconds before requesting another code.', 'err');
        } elseif (($p['resends'] ?? 0) >= OTP_MAX_RESENDS) {
            flash('Too many codes requested. Close this window and sign in again.', 'err');
        } elseif (twofa_issue((string)$p['email'])) {
            audit('login.2fa_resend', (string)$p['email']);
            flash('A new code was sent to your email.');
        } else {
            flash('We could not send the email. Please try again in a moment.', 'err');
        }
        redirect('login.php');
    }

    /* ---------- 2-step: verify code ---------- */
    if ($action === 'verify' && $p) {
        $email = (string)$p['email'];
        $code = preg_replace('/\D/', '', (string)($_POST['code'] ?? ''));
        if (throttle_locked($email) > 0) {
            unset($_SESSION['pending']);
            flash('Too many failed attempts. Try again in a few minutes.', 'err');
        } elseif (empty($p['hash'])) {
            flash('Choose "Get a verification code" first so we can email you one.', 'err');
        } elseif (strlen($code) !== 6) {
            flash('Enter the 6-digit code from your email.', 'err');
        } elseif (time() > (int)$p['exp']) {
            flash('That code has expired. Press Resend Code to get a new one.', 'err');
        } elseif (hash_equals((string)$p['hash'], hash_hmac('sha256', $code, (string)$p['salt']))) {
            if (!empty($_POST['trust'])) trust_this_device($email);
            audit('login.2fa_ok', $email, !empty($_POST['trust']) ? 'trusted device' : '');
            finish_login($email, (string)$p['role'], (string)$p['uid']);
        } else {
            $_SESSION['pending']['attempts'] = (int)($p['attempts'] ?? 0) + 1;
            throttle_fail($email);
            audit('login.2fa_failed', $email);
            if ($_SESSION['pending']['attempts'] >= OTP_MAX_TRIES) {
                unset($_SESSION['pending']);
                flash('Too many incorrect codes. Please sign in again.', 'err');
            } else {
                flash('That code is not right. ' . (OTP_MAX_TRIES - $_SESSION['pending']['attempts']) . ' tries left.', 'err');
            }
            usleep(random_int(200000, 500000));
        }
        redirect('login.php');
    }

    /* ---------- step 1: email + password (unchanged Firebase check) ---------- */
    unset($_SESSION['pending']);
    $email = strtolower(clean_text((string)($_POST['email'] ?? ''), 160));
    $pass  = (string)($_POST['password'] ?? '');
    $generic = 'Wrong email or password, or this account is not allowed. Check them and try again.';

    $wait = throttle_locked($email);
    if ($wait > 0) {
        $error = 'Too many failed attempts. Try again in ' . ceil($wait / 60) . ' minute(s).';
        audit('login.locked', $email);
    } elseif (!filter_var($email, FILTER_VALIDATE_EMAIL) || $pass === '' || strlen($pass) > 200) {
        $error = $generic;
    } else {
        $role = role_for_email($email);
        $uid = null;

        // Always ask Firebase (even for unlisted emails) so response time doesn't reveal who is allowed.
        $ch = curl_init('https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=' . urlencode((string)cfg('web_api_key')));
        curl_setopt_array($ch, [
            CURLOPT_POST => true,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_HTTPHEADER => ['Content-Type: application/json'],
            CURLOPT_POSTFIELDS => json_encode(['email' => $email, 'password' => $pass, 'returnSecureToken' => true]),
            CURLOPT_TIMEOUT => 15,
            CURLOPT_SSL_VERIFYPEER => true,
            CURLOPT_SSL_VERIFYHOST => 2,
        ]);
        $res = json_decode((string)curl_exec($ch), true);
        curl_close($ch);

        if ($role !== null && !empty($res['idToken'])) {
            $uid = (string)($res['localId'] ?? '');

            if (!twofa_enabled() || is_trusted_device($email)) {
                finish_login($email, $role, $uid);
            }

            // Password is right: hold the sign-in as "pending" until the person confirms it another way.
            session_regenerate_id(true);
            $_SESSION = [];
            $_SESSION['pending'] = [
                'email' => $email, 'role' => $role, 'uid' => $uid,
                'salt' => bin2hex(random_bytes(16)), 'born' => time(), 'attempts' => 0,
            ];
            // Nothing is emailed yet: the person picks how to sign in (passkey, Tap Yes, email code ...) on the pop-up.
            audit('login.2fa_options', $email);
            redirect('login.php');
        } else {
            throttle_fail($email);
            audit('login.failed', $email);
            usleep(random_int(200000, 500000));              // small delay slows guessing
            $error = $generic;
        }
    }
}

// A Tap Yes request that was declined or has run out is dropped, with a message
$show = (string)($_SESSION['pending']['show'] ?? '');   // one-time hint from the action just taken
unset($_SESSION['pending']['show']);
if (!empty($_SESSION['pending']['req'])) {
    $qs = sr_status((string)$_SESSION['pending']['req']['user'], (string)$_SESSION['pending']['req']['id']);
    if ($qs !== 'pending' && $qs !== 'approved') {
        unset($_SESSION['pending']['req']);
        $error = $qs === 'denied' ? 'That sign-in was declined on your device.' : 'That request expired. Please try again.';
        $show = 'chooser';
    }
}
$pending = $_SESSION['pending'] ?? null;

// Forgot password: which screen to open (reset link from the email, or the step just finished)
$fpStart = (string)($_SESSION['fp_show'] ?? '');
unset($_SESSION['fp_show']);
$fpToken = '';
if (isset($_GET['reset'])) {
    $fpToken = (string)$_GET['reset'];
    if (fp_check($fpToken)) {
        $fpStart = 'fp3';
    } else {
        $fpToken = '';
        $fpStart = 'fp1';
        $error = 'That reset link is not valid or has expired. Request a new one.';
    }
}
$fpEmail = (string)($_SESSION['fp_email'] ?? '');
$gym = (string)cfg('gym_name');
$theme = theme_live();
?>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<meta name="theme-color" content="#0A0A0A">
<title>Log in · FitSync Admin · <?= e($gym) ?></title>
<link rel="icon" type="image/png" href="assets/logo.png">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@600;700;800&family=Barlow:wght@400;500;600&display=swap">
<link rel="stylesheet" href="assets/style.css?v=<?= (int)@filemtime(__DIR__ . '/assets/style.css') ?>">
<link rel="stylesheet" href="assets/theme.css?v=<?= (int)@filemtime(__DIR__ . '/assets/theme.css') ?>">
<link rel="stylesheet" href="assets/hide-scrollbar.css">
<link rel="stylesheet" href="assets/mfa.css?v=<?= (int)@filemtime(__DIR__ . '/assets/mfa.css') ?>">
<?php if (($css = theme_css($theme)) !== ''): ?><style id="fs-theme"><?= $css ?></style><?php endif; ?>
</head>
<body>
<?= theme_layers($theme) ?>
<section class="login">
  <div class="hero<?= theme_aside_class($theme) ?>">
    <?= theme_side_deco($theme) ?>
    <div class="logo"><img class="lg" src="assets/logo.png" alt="<?= e($gym) ?>"><div><b><?= e($gym) ?></b><small>Front-desk console</small></div></div>
    <h2>Check in.<br><span>Train.</span><br>Repeat.</h2>
  </div>
  <div class="fw">
    <form method="post" autocomplete="on">
      <?= csrf_field() ?>
      <div class="lab">Staff access</div>
      <h1>Sign <em>in</em></h1>
      <?php if ($error && !$pending): ?><p class="msg bad" role="alert"><?= e($error) ?></p><?php endif; ?>
      <?php if ($info && !$pending): ?><p class="msg ok" role="status"><?= e($info) ?></p><?php endif; ?>
      <label for="email">Email</label>
      <input id="email" name="email" type="email" required maxlength="160" autocomplete="username" value="<?= e($pending['email'] ?? ($_POST['email'] ?? '')) ?>">
      <div class="pw-row"><label for="password">Password</label><a class="forgot" href="#" data-open="fp1">Forgot password?</a></div>
      <input id="password" name="password" type="password" required maxlength="200" autocomplete="current-password">
      <button class="btn w" style="margin-top:20px;padding:12px">Log in</button>
      <p class="m" style="margin-top:14px">Authorized staff only. Activity on this system is logged.</p>
    </form>
  </div>
</section>

<?php
$wait = $pending ? max(0, OTP_RESEND_WAIT - (time() - (int)($pending['sent'] ?? 0))) : 0;
// Which screen opens first: a waiting Tap Yes request, the email-code form (after a code message), or the options
$req = $pending['req'] ?? null;
$mfaStart = $req ? ($req['kind'] === 'email' ? 'recemail' : 'tapyes') : ($show !== '' ? $show : (($error || $info) ? 'emailcode' : 'chooser'));
$canResend = $pending && ($pending['resends'] ?? 0) < OTP_MAX_RESENDS;
require __DIR__ . '/includes/mfa_modal.php';   // "Choose how to sign in" pop-up + Forgot password (also shown for a pending 2-step sign-in)
?>
<?php if ($pending): ?>
<form method="post" id="otp-cancel" hidden><?= csrf_field() ?><input type="hidden" name="action" value="cancel"></form>
<form method="post" id="otp-resend-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="resend"></form>
<?php endif; ?>
<script src="assets/app.js?v=<?= (int)@filemtime(__DIR__ . '/assets/app.js') ?>"></script>
<script src="assets/mfa.js?v=<?= (int)@filemtime(__DIR__ . '/assets/mfa.js') ?>"></script>
</body>
</html>
