<?php
/* FitSync Admin - multi-factor sign-in pop-up (included by login.php).
   Needs: $pending, $error, $info, $canResend, $wait, $mfaStart.
   Working methods: email code, Tap Yes on a signed-in phone/tablet, Tap Yes via the account email.
   UI only: passkey and account recovery (Try another way).
   Forgot password is real: it emails a reset link to the typed address and saves the new password in Firebase.
   Needs for it: $fpStart ('' or fp1..fp4), $fpToken, $fpEmail. */
$req = $pending['req'] ?? null;
?>
<!-- Multi-factor sign-in pop-up -->
<div class="dim" id="mfa" role="dialog" aria-modal="true" aria-labelledby="mfa-title" data-live="1"<?= $pending ? ' data-pending="1" data-start="' . e($mfaStart) . '"' . ($req ? ' data-poll="1"' : '') : ' hidden' ?><?= !empty($fpStart) ? ' data-open-now="' . e($fpStart) . '"' : '' ?>>
  <div class="modal mfa">
    <div class="mh">
      <button class="mx" id="mfa-back" type="button" aria-label="Back"><svg viewBox="0 0 24 24"><path d="M5 5l14 14M19 5L5 19"/></svg></button>
      <h2 id="mfa-title">Choose how to sign in</h2>
    </div>

    <div class="mb">

<?php if ($pending): ?>
      <!-- 1. Chooser -->
      <div class="mfa-screen" data-screen="chooser" data-title="Choose how to sign in">
        <div class="mfa-who"><i><?= e(strtoupper(substr((string)$pending['email'], 0, 2))) ?></i><?= e(mask_email((string)$pending['email'])) ?></div>
        <?php if ($error && $mfaStart === 'chooser'): ?><p class="msg bad" role="alert" style="margin:2px 0 10px;text-align:left"><?= e($error) ?></p><?php endif; ?>
        <p class="lead">Choose how you want to sign in:</p>

        <button class="mfa-opt" type="button" data-go="passkey">
          <span class="ic"><svg viewBox="0 0 24 24"><circle cx="9" cy="8" r="4"/><path d="M2 21a7 7 0 0 1 10.5-6"/><circle cx="18" cy="15" r="2.5"/><path d="M18 17.5V22l1.6-1.3L18 19.4"/></svg></span>
          <span class="tx"><b>Use your passkey</b></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>

        <button class="mfa-opt" type="submit" form="tap-device-form">
          <span class="ic"><svg viewBox="0 0 24 24"><rect x="7" y="2" width="10" height="20" rx="2"/><path d="M9.7 11.5l1.8 1.8 2.9-3.1"/></svg></span>
          <span class="tx"><b>Tap <u style="text-decoration:none;color:var(--yel)">Yes</u> on your phone or tablet</b><small>We'll send a prompt to your signed-in device</small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>

        <button class="mfa-opt" type="submit" form="email-code-form">
          <span class="ic"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/></svg></span>
          <span class="tx"><b>Get a verification code at <?= e(mask_email((string)$pending['email'])) ?></b><small>Sent to your email · Expires in 10 minutes</small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>

        <button class="mfa-opt" type="submit" form="tap-email-form">
          <span class="ic"><svg viewBox="0 0 24 24"><rect x="2.5" y="5" width="13" height="10" rx="2"/><path d="m2.8 6.5 6.2 4.5 6.2-4.5"/><rect x="15" y="10" width="6.5" height="11" rx="1.5"/><path d="M17 17.5h2.5"/></svg></span>
          <span class="tx"><b>Tap <u style="text-decoration:none;color:var(--yel)">Yes</u> on the device your recovery email is signed into</b><small>We'll email an approval request to <?= e(mask_email((string)$pending['email'])) ?></small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>

        <button class="mfa-opt another" type="button" data-go="another">
          <span class="ic"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M9.6 9.3a2.5 2.5 0 1 1 3.4 2.3c-.7.3-1 .8-1 1.5M12 16.6v.01"/></svg></span>
          <span class="tx"><b>Try another way</b><small>Can't use any of these? Get back into your account</small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>
      </div>

      <!-- 2. Passkey -->
      <div class="mfa-screen mfa-c" data-screen="passkey" data-title="Use your passkey" hidden>
        <div class="pk-ring"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="7.5" cy="16.5" r="4.5"/><circle cx="6.2" cy="17.8" r="1" fill="currentColor" stroke="none"/><path d="M10.8 13.2 20.5 3.5M16.5 7.5l3 3M13.8 10.2l2.2 2.2"/></svg></div>
        <p class="lead">Use your passkey to continue</p>
        <div class="wait"><i></i><i></i><i></i><span>Waiting for your device…</span></div>
        <button class="btn" type="button" data-unavail>Continue with passkey</button>
        <button class="link" type="button" data-go="another">Try another way</button>
      </div>

      <!-- 3. Tap Yes on a phone or tablet that is already signed in (working; also emails a heads-up) -->
<?php if ($req && $req['kind'] === 'device'): ?>
      <div class="mfa-screen mfa-c" data-screen="tapyes" data-title="Check your phone" hidden>
        <div class="phone"><div class="q">Are you<br>signing in?</div><span class="y">Yes</span><span class="n">No, it's not me</span></div>
        <p class="lead">Tap <b style="color:var(--yel)">Yes</b> on your phone or tablet</p>
        <p class="sub2">Open FitSync Admin on a device that is already signed in to this account. A prompt will appear there. Tap Yes if it shows this number:</p>
        <div class="num-match"><?= (int)$req['num'] ?></div>
        <?php if ($error): ?><p class="msg bad" role="alert" style="margin:8px 0 0"><?= e($error) ?></p><?php endif; ?>
        <p class="msg bad mfa-poll-msg" role="alert" hidden></p>
        <div class="wait"><i></i><i></i><i></i><span>Waiting for approval…</span></div>
        <p class="small">We also emailed a heads-up to <?= e(mask_email((string)$pending['email'])) ?>. No device signed in?</p>
        <button class="btn gh" type="submit" form="tap-email-form">Email me an approval link instead</button>
        <button class="btn gh" type="submit" form="tap-device-form">Resend prompt</button>
        <button class="link" type="button" data-go="another">Try another way</button>
      </div>
<?php endif; ?>

      <!-- 5. Email verification code (the working step) -->
      <div class="mfa-screen mfa-c" data-screen="emailcode" data-title="Verification code" hidden>
        <div class="shield" aria-hidden="true"><svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/></svg></div>
        <p class="lead">We want to make sure it's you. Enter the code we sent to your email:</p>
        <div class="mailto"><?= e(mask_email((string)$pending['email'])) ?></div>
        <?php if (is_local() && !empty($pending['dev_code'])): ?><p class="msg bad" role="status" style="margin:-6px 0 12px">DEV (localhost only): email failed, your code is <b><?= e((string)$pending['dev_code']) ?></b></p><?php endif; ?>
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
          <button class="btn gh" type="button" data-go="another">Try another way</button>
          <button class="btn gh" form="otp-cancel">Back to sign in</button>
        </form>
      </div>

      <!-- 6. Tap Yes on the device your recovery email is signed into (working: approval link by email) -->
<?php if ($req && $req['kind'] === 'email'): ?>
      <div class="mfa-screen mfa-c" data-screen="recemail" data-title="Check your email" hidden>
        <div class="phone mail"><div class="q">Approve<br>sign-in?</div><span class="y">Yes</span><span class="n">No, it's not me</span></div>
        <p class="lead">Tap <b style="color:var(--yel)">Yes</b> on the device your recovery email is signed into</p>
        <div class="mailto"><?= e(mask_email((string)$pending['email'])) ?></div>
        <p class="sub2">We emailed an approval request. Open it on that device, tap Yes, and check it shows this number:</p>
        <div class="num-match"><?= (int)$req['num'] ?></div>
        <?php if ($error): ?><p class="msg bad" role="alert" style="margin:8px 0 0"><?= e($error) ?></p><?php endif; ?>
        <p class="msg bad mfa-poll-msg" role="alert" hidden></p>
        <div class="wait"><i></i><i></i><i></i><span>Waiting for approval…</span></div>
        <button class="btn gh" type="submit" form="tap-email-form">Resend email</button>
        <button class="link" type="button" data-go="another">Try another way</button>
      </div>
<?php endif; ?>

<?php endif; ?>

      <!-- 7. Try another way (forgotten account) -->
      <div class="mfa-screen" data-screen="another" data-title="Try another way" hidden>
        <p class="lead" style="margin-bottom:4px">Can't use any of those? Let's get you back into your account.</p>

        <button class="mfa-opt" type="button" data-go="findacct">
          <span class="ic"><svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="6.5"/><path d="m20 20-4.2-4.2"/></svg></span>
          <span class="tx"><b>I forgot which account I used</b><small>Find your account with a recovery email or phone</small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>
        <button class="mfa-opt" type="button" data-go="fp1">
          <span class="ic"><svg viewBox="0 0 24 24"><rect x="4" y="10" width="16" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3M12 15v2"/></svg></span>
          <span class="tx"><b>I forgot my password</b><small>Reset it with a link sent to your email</small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>
        <button class="mfa-opt" type="button" data-go="admin">
          <span class="ic"><svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/></svg></span>
          <span class="tx"><b>Ask an administrator</b><small>Have your gym administrator reset your access</small></span>
          <svg class="go" viewBox="0 0 24 24"><path d="m9 6 6 6-6 6"/></svg>
        </button>
        <button class="link" type="button" <?= $pending ? 'data-go="chooser"' : 'data-close' ?>>Back to sign-in options</button>
      </div>

      <!-- 7a. Find account -->
      <div class="mfa-screen mfa-c" data-screen="findacct" data-title="Find your account" hidden>
        <div class="shield" aria-hidden="true"><svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="6.5"/><path d="m20 20-4.2-4.2"/></svg></div>
        <p class="lead">Enter the recovery email or phone number linked to your account</p>
        <div style="text-align:left"><label for="fa">Recovery email or phone</label>
        <input id="fa" type="text" placeholder="name@email.com or 09•• ••• ••34" autocomplete="off"></div>
        <button class="btn" type="button" data-go="found">Find my account</button>
        <button class="link" type="button" data-go="another">Back</button>
      </div>

      <!-- 7b. Account found -->
      <div class="mfa-screen mfa-c" data-screen="found" data-title="Account found" hidden>
        <div class="done-ic"><svg viewBox="0 0 24 24"><path d="m5 12.5 4.5 4.5L19 7.5"/></svg></div>
        <p class="lead">We found an account</p>
        <div class="mfa-who" style="margin:10px auto 0"><i>AD</i>ad•••@fitsync.ph</div>
        <p class="sub2">Is this your account? Continue to sign in, or reset the password if you don't remember it.</p>
        <button class="btn" type="button" data-close>Continue to sign in</button>
        <button class="btn gh" type="button" data-go="fp1">Forgot password</button>
      </div>

      <!-- 7c. Ask administrator -->
      <div class="mfa-screen mfa-c" data-screen="admin" data-title="Ask an administrator" hidden>
        <div class="shield" aria-hidden="true"><svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/></svg></div>
        <p class="lead">Your gym administrator can reset your sign-in</p>
        <div class="help-list">Tell them <b>the email on your account</b> and ask them to remove your sign-in methods or send you a new invite. You'll be asked to set up 2-Step Verification again.</div>
        <button class="btn" type="button" <?= $pending ? 'data-go="chooser"' : 'data-close' ?>>Back to sign-in options</button>
      </div>

      <!-- 8. Forgot password: email (real) -->
      <div class="mfa-screen mfa-c" data-screen="fp1" data-title="Forgot password" hidden>
        <div class="shield" aria-hidden="true"><svg viewBox="0 0 24 24"><rect x="4" y="10" width="16" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3M12 15v2"/></svg></div>
        <p class="lead">Forgot your password?</p>
        <p class="sub2">Enter your account email and we'll send you a link to reset it.</p>
        <?php if (!empty($fpStart) && $fpStart === 'fp1' && $error): ?><p class="msg bad" role="alert" style="margin:0 0 10px"><?= e($error) ?></p><?php endif; ?>
        <form method="post" autocomplete="off">
          <?= csrf_field() ?><input type="hidden" name="action" value="fp_send">
          <div style="text-align:left"><label for="fpe">Email</label>
          <input id="fpe" name="fp_email" type="email" required maxlength="160" placeholder="you@example.com" autocomplete="off" value="<?= e($fpEmail ?? '') ?>"></div>
          <button class="btn" type="submit">Send reset link</button>
        </form>
        <button class="link" type="button" data-back-login>Back to sign in</button>
      </div>

      <!-- 8b. Check your email -->
      <div class="mfa-screen mfa-c" data-screen="fp2" data-title="Check your email" hidden>
        <div class="shield" aria-hidden="true"><svg viewBox="0 0 24 24"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/></svg></div>
        <p class="lead">If this is a registered login, a reset link is on its way to</p>
        <div class="mailto"><?= e(mask_email((string)($fpEmail ?? ''))) ?></div>
        <?php if (!empty($fpStart) && $fpStart === 'fp2' && $error): ?><p class="msg bad" role="alert" style="margin:0 0 10px"><?= e($error) ?></p><?php endif; ?>
        <p class="sub2">Open the email and tap the link. It expires in 30 minutes. Check your spam folder if you don't see it.</p>
        <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="fp_resend"><button class="link" type="submit">Resend email</button></form>
        <button class="link" type="button" data-go="fp1" style="margin-top:6px">Use a different email</button>
        <button class="link" type="button" data-back-login style="margin-top:6px">Back to sign in</button>
      </div>

      <!-- 8c. New password (opened from the emailed link; saved in Firebase) -->
      <div class="mfa-screen" data-screen="fp3" data-title="Create new password" hidden>
        <form method="post" autocomplete="off">
          <?= csrf_field() ?><input type="hidden" name="action" value="fp_reset"><input type="hidden" name="rt" value="<?= e($fpToken ?? '') ?>">
          <p class="lead" style="margin-bottom:2px">Choose a strong password you don't use anywhere else.</p>
          <?php if (!empty($fpStart) && $fpStart === 'fp3' && $error): ?><p class="msg bad" role="alert" style="margin:6px 0"><?= e($error) ?></p><?php endif; ?>
          <label for="np1">New password</label>
          <div class="pw"><input id="np1" name="np1" type="password" required minlength="8" maxlength="128" autocomplete="new-password" data-pw><button class="eye" type="button" aria-label="Show password" data-eye><svg viewBox="0 0 24 24"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/></svg></button></div>
          <div class="meter" id="meter"><i></i><i></i><i></i><i></i></div>
          <div class="meter-l" id="meter-l">Use at least 8 characters</div>
          <ul class="req" id="req"><li data-r="len">At least 8 characters</li><li data-r="mix">Upper and lower case letters</li><li data-r="num">A number or symbol</li></ul>
          <label for="np2">Confirm password</label>
          <div class="pw"><input id="np2" name="np2" type="password" required maxlength="128" autocomplete="new-password"></div>
          <button class="btn" type="submit">Update password</button>
        </form>
      </div>

      <!-- 8d. Done -->
      <div class="mfa-screen mfa-c" data-screen="fp4" data-title="Password updated" hidden>
        <div class="done-ic"><svg viewBox="0 0 24 24"><path d="m5 12.5 4.5 4.5L19 7.5"/></svg></div>
        <p class="lead">Your password was updated</p>
        <p class="sub2">You can now sign in with your new password.</p>
        <button class="btn" type="button" data-back-login>Back to sign in</button>
      </div>

    </div>
  </div>
</div>
<?php if ($pending): ?>
<form method="post" id="otp-cancel" hidden><?= csrf_field() ?><input type="hidden" name="action" value="cancel"></form>
<form method="post" id="otp-resend-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="resend"></form>
<form method="post" id="email-code-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="email_code"></form>
<form method="post" id="tap-device-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="tap_start"><input type="hidden" name="kind" value="device"></form>
<form method="post" id="tap-email-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="tap_start"><input type="hidden" name="kind" value="email"></form>
<form method="post" id="tap-done-form" hidden><?= csrf_field() ?><input type="hidden" name="action" value="tap_done"></form>
<?php endif; ?>
