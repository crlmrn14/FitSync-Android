<?php
declare(strict_types=1);
require __DIR__ . '/includes/bootstrap.php';
require __DIR__ . '/includes/mailer.php';       // 2-step verification (email code)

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

    /* ---------- 2-step: resend code ---------- */
    if ($action === 'resend' && $p) {
        $wait = OTP_RESEND_WAIT - (time() - (int)$p['sent']);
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

            // Password is right: hold the sign-in as "pending" and email a 6-digit code.
            session_regenerate_id(true);
            $_SESSION = [];
            $_SESSION['pending'] = [
                'email' => $email, 'role' => $role, 'uid' => $uid,
                'salt' => bin2hex(random_bytes(16)), 'born' => time(), 'attempts' => 0,
            ];
            if (twofa_issue($email)) {
                audit('login.2fa_sent', $email);
                redirect('login.php');
            }
            unset($_SESSION['pending']);
            audit('login.2fa_mail_failed', $email);
            $error = 'We could not email your verification code. Check the mail settings in config.php, or ask the administrator.';
        } else {
            throttle_fail($email);
            audit('login.failed', $email);
            usleep(random_int(200000, 500000));              // small delay slows guessing
            $error = $generic;
        }
    }
}

$pending = $_SESSION['pending'] ?? null;
$gym = (string)cfg('gym_name');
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
</head>
<body>
<section class="login">
  <div class="hero">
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
      <label for="password">Password</label>
      <input id="password" name="password" type="password" required maxlength="200" autocomplete="current-password">
      <button class="btn w" style="margin-top:20px;padding:12px">Log in</button>
      <p class="m" style="margin-top:14px">Authorized staff only. Activity on this system is logged.</p>
    </form>
  </div>
</section>

<?php if ($pending):
    $wait = max(0, OTP_RESEND_WAIT - (time() - (int)$pending['sent']));
    $canResend = ($pending['resends'] ?? 0) < OTP_MAX_RESENDS;
?>
<!-- 2-step verification pop-up -->
<div class="dim" role="dialog" aria-modal="true" aria-labelledby="otp-title">
  <div class="modal">
    <div class="mh">
      <button class="mx" form="otp-cancel" id="otp-close" aria-label="Close"><svg viewBox="0 0 24 24"><path d="M5 5l14 14M19 5L5 19"/></svg></button>
      <h2 id="otp-title">2-Step Verification</h2>
    </div>
    <div class="mb">
      <div class="shield" aria-hidden="true"><svg viewBox="0 0 24 24"><path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><rect x="9" y="11" width="6" height="5" rx="1"/><path d="M10 11V9.5a2 2 0 0 1 4 0V11"/></svg></div>
      <p class="lead">We want to make sure it's you. Enter the code we sent to your email:</p>
      <div class="mailto"><?= e(mask_email((string)$pending['email'])) ?></div>
      <?php if ($error): ?><p class="msg bad" role="alert" style="margin:-6px 0 12px"><?= e($error) ?></p><?php endif; ?>
      <?php if ($info): ?><p class="msg ok" role="status" style="margin:-6px 0 12px"><?= e($info) ?></p><?php endif; ?>

      <form method="post" id="otp-form" autocomplete="off">
        <?= csrf_field() ?><input type="hidden" name="action" value="verify">
        <input class="code" id="otp" name="code" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="Enter 6-digit Code" autocomplete="one-time-code" aria-label="6-digit code" required>
        <label class="trust"><input type="checkbox" name="trust" value="1" checked><span><b>Trust this device for <?= (int)(cfg('twofa_trust_days') ?: 30) ?> days</b><small>You won't be asked for a code again when you log in from this browser.</small></span></label>
        <?php if ($canResend): ?>
        <button class="link" id="otp-resend" form="otp-resend-form" data-wait="<?= $wait ?>" data-label="Resend Code">Resend Code</button>
        <?php endif; ?>
        <button class="btn" id="otp-verify" type="submit" disabled>Verify</button>
        <button class="btn gh" form="otp-cancel">Back to sign in</button>
      </form>
    </div>
  </div>
</div>
<form method="post" id="otp-cancel" hidden><?= csrf_field() ?><input type="hidden" name="action" value="cancel"></form>
<form method="post" id="otp-resend-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="resend"></form>
<?php endif; ?>
<script src="assets/app.js?v=<?= (int)@filemtime(__DIR__ . '/assets/app.js') ?>"></script>
</body>
</html>
