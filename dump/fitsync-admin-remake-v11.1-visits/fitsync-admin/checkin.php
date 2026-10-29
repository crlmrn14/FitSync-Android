<?php
declare(strict_types=1);
/**
 * Customer self check-in. The QR on a paid walk-in ticket opens this page in the phone's normal camera
 * app - no FitSync app and no login. The code in the address (FSW-XXXXXXXX) is random and belongs to ONE
 * paid person; tapping the button checks them in and starts their timer. Nothing else on the site is reachable
 * from here. (Staff pages still need a login.)
 */
require __DIR__ . '/includes/bootstrap.php';

$gym = (string)(cfg('gym_name') ?: 'FitSync');
$code = strtoupper(trim((string)($_GET['c'] ?? '')));
$self = 'checkin.php?c=' . rawurlencode($code);

$_SESSION['pc_bad'] = (int)($_SESSION['pc_bad'] ?? 0);
$w = null;
$state = 'invalid';
if (valid_pass_code($code, 'FSW')) {
    if ($_SESSION['pc_bad'] >= 10) {
        $state = 'blocked';
    } else {
        $w = walkin_by_code($code);
        if ($w === null) {
            $_SESSION['pc_bad']++;
            usleep(400000);                          // slows down anyone guessing codes
        } else {
            $state = (string)$w['status'];
        }
    }
}

// the button: POST + CSRF (so a link preview or a scanner app that only opens the address cannot use up the pass)
if ($_SERVER['REQUEST_METHOD'] === 'POST' && $w !== null) {
    require_post();
    [$ok, $msg] = walkin_checkin((string)$w['id'], 'self-scan');
    $_SESSION['pc_msg'] = [$msg, $ok ? 'ok' : 'bad'];
    redirect($self);
}
$note = $_SESSION['pc_msg'] ?? null;
unset($_SESSION['pc_msg']);

$left = 0;
if ($w !== null && $state === 'running') {
    $left = walkin_remaining($w, time());
}
$mins = ($w !== null) ? (int)round(((int)pick($w, 'rem', 0)) / 60) : 0;
?>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex,nofollow">
<meta name="theme-color" content="#0A0A0A">
<title>Check in · <?= e($gym) ?></title>
<link rel="icon" type="image/png" href="assets/logo.png">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@600;700;800&family=Barlow:wght@400;500;600&display=swap">
<link rel="stylesheet" href="assets/style.css?v=<?= (int)@filemtime(__DIR__ . '/assets/style.css') ?>">
</head>
<body style="display:grid;place-items:center;min-height:100vh;padding:16px">
<main class="card" style="width:min(420px,100%);text-align:center;padding:28px 24px">
  <img src="assets/logo.png" alt="<?= e($gym) ?>" style="height:56px;margin:0 auto 6px;display:block">
  <div class="lab"><?= e($gym) ?></div>

  <?php if ($note): ?><p class="msg <?= e($note[1]) ?>" role="status"><?= e($note[0]) ?></p><?php endif; ?>

  <?php if ($state === 'ready'): ?>
    <h1 style="margin:10px 0 4px">Hi, <em><?= e((string)$w['name']) ?></em></h1>
    <p class="m">Your pass is paid (<?= e(wdur($mins)) ?>). Tap the button when you are at the gym. Your timer starts right away.</p>
    <form method="post"><?= csrf_field() ?>
      <button class="btn w" style="padding:14px;font-size:17px;margin-top:14px">Check me in</button></form>
  <?php elseif ($state === 'running'): ?>
    <h1 style="margin:10px 0 0">You are <em>checked in</em></h1>
    <p class="m"><?= e((string)$w['name']) ?> · time left</p>
    <div class="cd" id="cd" data-left="<?= (int)$left ?>"><?= e(fmt_cd($left)) ?></div>
    <p class="m">Enjoy your workout! Show this screen to the front desk if you need anything. The gym closes everyone at closing time.</p>
  <?php elseif ($state === 'paused'): ?>
    <h1 style="margin:10px 0 4px">Session <em>paused</em></h1>
    <p class="m">Please see the front desk to continue.</p>
  <?php elseif ($state === 'done'): ?>
    <h1 style="margin:10px 0 4px">Session <em>finished</em></h1>
    <p class="m"><?= (string)pick($w, 'reason', '') === 'cancelled' ? 'This pass was cancelled.' : 'This pass was already used. Thank you for training with us!' ?></p>
  <?php elseif ($state === 'waiting'): ?>
    <h1 style="margin:10px 0 4px">Not paid <em>yet</em></h1>
    <p class="m">Please pay at the front desk first.</p>
  <?php elseif ($state === 'blocked'): ?>
    <h1 style="margin:10px 0 4px">Too many <em>tries</em></h1>
    <p class="m">Please ask the front desk to check you in.</p>
  <?php else: ?>
    <h1 style="margin:10px 0 4px">QR not <em>recognised</em></h1>
    <p class="m">This code is not valid. Please ask the front desk for help.</p>
  <?php endif; ?>
</main>
<?php if ($state === 'running'): ?>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var el = document.getElementById('cd'), start = Date.now(), left = parseInt(el.getAttribute('data-left'), 10);
  function fmt(s) {
    var h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
    return (h > 0 ? h + ':' : '') + String(m).padStart(2, '0') + ':' + String(sec).padStart(2, '0');
  }
  function tick() {
    var s = Math.max(0, left - Math.floor((Date.now() - start) / 1000));
    el.textContent = s > 0 ? fmt(s) : 'Time is up';
  }
  setInterval(tick, 1000);
  tick();
})();
</script>
<?php endif; ?>
</body>
</html>
