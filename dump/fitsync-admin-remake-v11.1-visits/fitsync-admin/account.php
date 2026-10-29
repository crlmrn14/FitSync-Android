<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';
require_once __DIR__ . '/includes/authadmin.php';
require_once __DIR__ . '/includes/pwverify.php';   // emailed code before a password is changed
require_admin();

$uid = trim((string)($_GET['uid'] ?? ''));
if ($uid === '' || !valid_uid($uid)) {        // blocks path tricks like ../ before touching Firebase
    flash('Account not found.', 'err');
    redirect('accounts.php');
}

try {
    $a = auth_admin()->getUser($uid);
} catch (Throwable $t) {
    flash($t->getMessage(), 'err');
    redirect('accounts.php');
}
if ($a === null) {
    flash('Account not found. It may have been deleted.', 'err');
    redirect('accounts.php');
}

// The profile the app saved for this login (Firestore "users/{uid}"). Staff logins have none.
$p = db()->getReference('users/' . $uid)->getValue();
$hasProfile = is_array($p) && $p;
$p = $hasProfile ? $p : [];

// Staff / admin logins listed in config.php are protected so nobody gets locked out of this site by accident.
$isStaff = role_for_email($a['email']) !== null;

$here = 'account.php?uid=' . urlencode($uid);

// ---- actions ----
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)($_POST['action'] ?? 'save');

    try {
        /* ---- DELETE: login + app profile ---- */
        if ($act === 'delete') {
            if ($isStaff) {
                flash('This is a staff/admin login listed in config.php. It cannot be deleted here.', 'err');
                redirect($here);
            }
            auth_admin()->deleteUser($uid);
            $note = '';
            try {
                if ($hasProfile) db()->getReference('users/' . $uid)->remove();
                $mid = strtoupper((string)($p['memberId'] ?? ''));
                if ($mid !== '' && valid_member_id($mid)) db()->getReference('notifications/' . $mid)->remove();
            } catch (Throwable $t) {
                $note = ' The login was deleted, but the profile could not be removed: ' . $t->getMessage();
            }
            flash('Account deleted.' . $note, $note === '' ? 'ok' : 'err');
            redirect('accounts.php');
        }

        /* ---- DISABLE / ENABLE the login ---- */
        if ($act === 'toggle') {
            if ($isStaff) {
                flash('Staff/admin logins cannot be disabled here.', 'err');
                redirect($here);
            }
            $disable = !$a['disabled'];
            auth_admin()->updateUser($uid, ['disableUser' => $disable]);
            if ($hasProfile) db()->getReference('users/' . $uid)->update(['accountStatus' => $disable ? 'inactive' : 'active']);
            flash($disable ? 'Account disabled. They can no longer sign in to the app.' : 'Account enabled.');
            redirect($here);
        }

        /* ---- PASSWORD CHANGE, step 2: the code that was emailed to the signed-in admin ---- */
        if ($act === 'pw_cancel') {
            unset($_SESSION['pwchg']);
            flash('Password change cancelled. Nothing was changed.');
            redirect($here);
        }
        if ($act === 'pw_verify' || $act === 'pw_resend') {
            $c = $_SESSION['pwchg'] ?? null;
            if (!is_array($c) || ($c['uid'] ?? '') !== $uid || time() > (int)($c['exp'] ?? 0)) {
                unset($_SESSION['pwchg']);
                flash('The verification expired. Save the new password again to get a new code.', 'err');
                redirect($here);
            }
            $to = (string)($_SESSION['admin'] ?? '');
            if ($act === 'pw_resend') {
                if (time() - (int)($c['sent'] ?? 0) < 30) {
                    flash('Please wait a few seconds before asking for another code.', 'err');
                } elseif ((int)($c['resends'] ?? 0) >= 3) {
                    flash('Too many codes requested. Cancel and try again later.', 'err');
                } elseif (($n = pwchg_issue($to)) === null) {
                    flash('We could not email the code. Check the mail settings in config.php.', 'err');
                } else {
                    $_SESSION['pwchg'] = $n + ['uid' => $uid, 'upd' => $c['upd'], 'prof' => $c['prof'], 'resends' => (int)($c['resends'] ?? 0) + 1];
                    flash('A new code was sent to ' . mask_email($to) . '.');
                }
                redirect($here);
            }
            $code = preg_replace('/\D/', '', (string)($_POST['code'] ?? ''));
            if (strlen($code) !== 6 || !pwchg_code_ok($c, $code)) {
                $left = PWCHG_MAX_TRIES - ((int)($c['tries'] ?? 0) + 1);
                audit('account.pw_code_failed', $to, $a['email']);
                if ($left <= 0) {
                    unset($_SESSION['pwchg']);
                    flash('Too many wrong codes. The password was NOT changed.', 'err');
                } else {
                    $_SESSION['pwchg']['tries'] = (int)($c['tries'] ?? 0) + 1;
                    flash('That code is not right. ' . $left . ' tries left.', 'err');
                }
                redirect($here);
            }
            // Code is right: now the new password is really saved in Firebase Authentication
            auth_admin()->updateUser($uid, (array)$c['upd']);
            if ($hasProfile) db()->getReference('users/' . $uid)->update((array)$c['prof']);
            unset($_SESSION['pwchg']);
            audit('account.pw_changed', $to, $a['email']);
            if ($isStaff) pw_changed_notice((string)$a['email'], $to);   // tell the staff member their login password changed
            flash('Account updated (password changed).');
            redirect($here);
        }

        /* ---- SAVE (update details / email / password) ---- */
        $fn = clean_text((string)($_POST['fn'] ?? ''), 60);
        $ln = clean_text((string)($_POST['ln'] ?? ''), 60);
        $phone = clean_text((string)($_POST['phone'] ?? ''), 30);
        $email = strtolower(clean_text((string)($_POST['email'] ?? ''), 160));
        $pw = (string)($_POST['password'] ?? '');

        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            flash('Enter a valid email address.', 'err');
            redirect($here);
        }
        if ($isStaff && strcasecmp($email, $a['email']) !== 0) {
            flash('The email of a staff/admin login cannot be changed here (it is listed in config.php).', 'err');
            redirect($here);
        }
        if ($pw !== '' && (strlen($pw) < 6 || strlen($pw) > 128)) {
            flash('The new password must be 6 to 128 characters. Leave it empty to keep the current one.', 'err');
            redirect($here);
        }

        $upd = [
            'displayName'   => trim($fn . ' ' . $ln),
            'emailVerified' => !empty($_POST['verified']),
        ];
        if (strcasecmp($email, $a['email']) !== 0) $upd['email'] = $email;
        if ($pw !== '') $upd['password'] = $pw;
        $prof = ['firstName' => $fn, 'lastName' => $ln, 'phone' => $phone, 'email' => $email];

        // Changing a password needs email verification first: a code goes to the signed-in admin's own email,
        // and nothing is saved until it is entered.
        if ($pw !== '') {
            $to = (string)($_SESSION['admin'] ?? '');
            $c = pwchg_issue($to);
            if ($c === null) {
                $m = 'We could not email the verification code to ' . mask_email($to) . '. The password was NOT changed. Check the mail settings in config.php.';
                if (is_local() && !empty($GLOBALS['MAIL_LAST_ERROR'])) $m .= ' [Reason, shown only on localhost: ' . $GLOBALS['MAIL_LAST_ERROR'] . ']';
                flash($m, 'err');
                redirect($here);
            }
            $_SESSION['pwchg'] = $c + ['uid' => $uid, 'upd' => $upd, 'prof' => $prof, 'resends' => 0];
            audit('account.pw_code_sent', $to, $a['email']);
            flash('We emailed a 6-digit code to ' . mask_email($to) . '. Enter it below to finish changing the password.');
            redirect($here);
        }

        auth_admin()->updateUser($uid, $upd);
        if ($hasProfile) db()->getReference('users/' . $uid)->update($prof);
        flash('Account updated.');
        redirect($here);
    } catch (Throwable $t) {
        flash($t->getMessage(), 'err');
        redirect($here);
    }
}

$fnVal = $hasProfile ? (string)($p['firstName'] ?? '') : $a['name'];
$lnVal = $hasProfile ? (string)($p['lastName'] ?? '') : '';
$phoneVal = (string)($p['phone'] ?? '');
$full = trim($fnVal . ' ' . $lnVal);
$when = fn(int $t) => $t > 0 ? date('M j, Y · g:i A', $t) : '—';
$mid = (string)($p['memberId'] ?? '');

page_start('Account', 'accounts');
?>
<a class="back" href="accounts.php">← Back to accounts</a>
<div class="top"><div>
  <h1><?= e($full !== '' ? $full : ($a['email'] !== '' ? $a['email'] : 'Account')) ?></h1>
  <p class="sub"><?= e($a['email']) ?></p></div>
  <div>
    <?= $a['disabled'] ? '<span class="pill bad">Disabled</span>' : '<span class="pill ok">Active</span>' ?>
    <?php if ($isStaff): ?> <span class="pill gr">Staff login</span><?php endif; ?>
  </div>
</div>

<?php
$pc = $_SESSION['pwchg'] ?? null;
if (is_array($pc) && ($pc['uid'] ?? '') === $uid && time() <= (int)($pc['exp'] ?? 0)): ?>
<form class="card" method="post" autocomplete="off" style="border:1px solid var(--yel);margin-bottom:16px">
  <?= csrf_field() ?>
  <div class="t">Verify it's you to change this password</div>
  <p class="m" style="margin:6px 0 12px">We emailed a 6-digit code to <b><?= e(mask_email((string)($_SESSION['admin'] ?? ''))) ?></b>. The new password is only saved after you enter it. It expires in 10 minutes.</p>
  <div class="fg"><div class="w"><label for="pw_code">Verification code</label>
    <input id="pw_code" name="code" type="text" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="6-digit code" autocomplete="one-time-code" required autofocus></div></div>
  <div class="acts">
    <button class="btn gh" name="action" value="pw_cancel" formnovalidate>Cancel</button>
    <button class="btn gh" name="action" value="pw_resend" formnovalidate>Resend code</button>
    <button class="btn" name="action" value="pw_verify">Verify and change password</button>
  </div>
</form>
<?php endif; ?>

<?php if (!$hasProfile && !$isStaff): ?>
<div class="card"><strong>No profile.</strong> This login has no member profile in the app database (the sign-up may not have finished).
  You can still edit or delete the login.</div>
<?php endif; ?>

<div class="g g2">
  <form class="card" method="post" autocomplete="off">
    <?= csrf_field() ?><input type="hidden" name="action" value="save">
    <div class="t">Edit account</div>
    <div class="fg">
      <div><label for="f_fn">First name</label><input id="f_fn" name="fn" maxlength="60" value="<?= e($fnVal) ?>"></div>
      <div><label for="f_ln">Last name</label><input id="f_ln" name="ln" maxlength="60" value="<?= e($lnVal) ?>"></div>
      <div><label for="f_email">Email (login)</label><input id="f_email" name="email" type="email" maxlength="160" value="<?= e($a['email']) ?>"<?= $isStaff ? ' readonly' : '' ?>></div>
      <div><label for="f_phone">Phone number</label><input id="f_phone" name="phone" maxlength="30" value="<?= e($phoneVal) ?>"<?= $hasProfile ? '' : ' disabled' ?>></div>
      <div class="w"><label for="f_pw">New password</label><input id="f_pw" name="password" type="password" minlength="6" maxlength="128" autocomplete="new-password" placeholder="Leave empty to keep the current password. A code will be emailed to you to confirm a change."></div>
    </div>
    <label style="display:flex;gap:8px;align-items:center;margin-top:14px"><input type="checkbox" name="verified" value="1" style="width:auto"<?= $a['verified'] ? ' checked' : '' ?>> Email verified</label>
    <div class="acts"><a class="btn gh" href="accounts.php">Cancel</a><button class="btn">Save changes</button></div>
  </form>

  <div class="card">
    <div class="t">Account info</div>
    <div class="kv"><div class="m">Member ID</div><?= $mid !== '' ? '<span class="mono">' . e($mid) . '</span>' : '—' ?></div>
    <div class="kv"><div class="m">Account ID (UID)</div><span class="mono" style="word-break:break-all"><?= e($uid) ?></span></div>
    <div class="kv"><div class="m">Created</div><?= e($when($a['created'])) ?></div>
    <div class="kv"><div class="m">Last sign-in</div><?= e($when($a['last'])) ?></div>
    <div class="kv"><div class="m">Sign-in method</div><?= e($a['providers'] ? implode(', ', $a['providers']) : '—') ?></div>
    <div class="kv"><div class="m">Email verified</div><?= $a['verified'] ? 'Yes' : 'No' ?></div>
    <?php if ($hasProfile): ?>
    <div class="kv"><div class="m">Membership</div><?= !empty($p['membershipExp']) ? e((string)($p['membershipType'] ?? '')) . ' · expires ' . e(fmt_date((string)$p['membershipExp'])) : 'No plan yet' ?></div>
    <?php endif; ?>

    <div class="acts" style="justify-content:flex-start">
      <?php if ($hasProfile && $mid !== ''): ?><a class="btn gh sm" href="member.php?id=<?= urlencode($mid) ?>">Open member page</a><?php endif; ?>
      <?php if (!$isStaff): ?>
      <form method="post" class="inline" data-confirm="<?= $a['disabled'] ? 'Enable' : 'Disable' ?> this account?">
        <?= csrf_field() ?><input type="hidden" name="action" value="toggle"><button class="btn gh sm"><?= $a['disabled'] ? 'Enable account' : 'Disable account' ?></button></form>
      <form method="post" class="inline" data-confirm="Delete <?= e($full !== '' ? $full : $a['email']) ?> permanently? Their app login and profile will be removed. This cannot be undone.">
        <?= csrf_field() ?><input type="hidden" name="action" value="delete"><button class="btn gh sm" style="color:var(--bad)">Delete account</button></form>
      <?php else: ?>
      <span class="m">Staff/admin logins can’t be disabled or deleted here.</span>
      <?php endif; ?>
    </div>
  </div>
</div>
<?php page_end();
