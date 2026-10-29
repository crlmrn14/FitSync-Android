<?php
declare(strict_types=1);
/* Page opened from the "Approve this sign-in?" email. No login needed: the secret token in the link is the proof.
   Shows the number + where the sign-in started, and two buttons: Yes / No. */
require __DIR__ . '/includes/bootstrap.php';
require __DIR__ . '/includes/mailer.php';
require __DIR__ . '/includes/signin.php';

$src = $_SERVER['REQUEST_METHOD'] === 'POST' ? $_POST : $_GET;
$u = (string)($src['u'] ?? '');
$i = (string)($src['i'] ?? '');
$t = (string)($src['t'] ?? '');
$gym = (string)cfg('gym_name');

$state = 'bad';        // bad | ask | yes | no | done
$r = null;
if (preg_match('/^[a-f0-9]{32}$/', $u) && preg_match('/^[a-f0-9]{24}$/', $i) && preg_match('/^[a-f0-9]{64}$/', $t)) {
    $r = sr_get($u, $i);
    if ($r && ($r['kind'] ?? '') === 'email' && hash_equals((string)($r['th'] ?? ''), hash('sha256', $t))) {
        $state = sr_status($u, $i) === 'pending' ? 'ask' : 'done';
    } else {
        $r = null;
    }
}

if ($state === 'ask' && $_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $yes = ($_POST['answer'] ?? '') === 'yes';
    $state = sr_answer($u, $i, $yes) ? ($yes ? 'yes' : 'no') : 'done';
}

$msgs = [
    'bad'  => ['Link not valid', 'This approval link is not valid. Go back to the sign-in screen and ask for a new one.'],
    'done' => ['Already answered', 'This request was already answered or has expired. You can close this page.'],
    'yes'  => ['Sign-in approved', 'Go back to the screen you are signing in on. It will continue by itself in a few seconds.'],
    'no'   => ['Sign-in declined', 'The sign-in was blocked. If this wasn\'t you, change your password right away.'],
];
?>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<meta name="theme-color" content="#0A0A0A">
<title>Approve sign-in · FitSync Admin · <?= e($gym) ?></title>
<link rel="icon" type="image/png" href="assets/logo.png">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@600;700;800&family=Barlow:wght@400;500;600&display=swap">
<link rel="stylesheet" href="assets/style.css?v=<?= (int)@filemtime(__DIR__ . '/assets/style.css') ?>">
<link rel="stylesheet" href="assets/mfa.css?v=<?= (int)@filemtime(__DIR__ . '/assets/mfa.css') ?>">
</head>
<body>
<div class="dim" style="position:static;min-height:100vh">
  <div class="modal mfa">
    <div class="mh"><h2><?= $state === 'ask' ? 'Approve sign-in?' : e($msgs[$state][0]) ?></h2></div>
    <div class="mb mfa-c">
<?php if ($state === 'ask'): ?>
      <div class="phone"><div class="q">Are you<br>signing in?</div><span class="y">Yes</span><span class="n">No, it's not me</span></div>
      <p class="lead">Someone is signing in to <b><?= e($gym) ?></b> FitSync Admin</p>
      <p class="sub2">Tap <b style="color:var(--yel)">Yes</b> only if this number matches the one on your sign-in screen:</p>
      <div class="num-match"><?= (int)($r['num'] ?? 0) ?></div>
      <p class="small">Started <?= e(date('M j, g:i A', (int)($r['at'] ?? time()))) ?> · IP <?= e((string)($r['ip'] ?? '')) ?></p>
      <form method="post">
        <?= csrf_field() ?>
        <input type="hidden" name="u" value="<?= e($u) ?>"><input type="hidden" name="i" value="<?= e($i) ?>"><input type="hidden" name="t" value="<?= e($t) ?>">
        <button class="btn" name="answer" value="yes">Yes, it's me</button>
        <button class="btn gh" name="answer" value="no">No, it's not me</button>
      </form>
<?php else: ?>
      <div class="<?= $state === 'yes' ? 'done-ic' : 'shield' ?>" aria-hidden="true"><svg viewBox="0 0 24 24"><?= $state === 'yes' ? '<path d="m5 12.5 4.5 4.5L19 7.5"/>' : '<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/>' ?></svg></div>
      <p class="lead"><?= e($msgs[$state][0]) ?></p>
      <p class="sub2"><?= e($msgs[$state][1]) ?></p>
<?php endif; ?>
    </div>
  </div>
</div>
</body>
</html>
