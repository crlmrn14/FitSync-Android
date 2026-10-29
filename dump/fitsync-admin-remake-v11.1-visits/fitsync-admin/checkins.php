<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$result = null;
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $code = strtoupper(scan_extract((string)($_POST['sid'] ?? '')));
    if (valid_pass_code($code, 'FSW')) {            // a walk-in ticket / QR: check that person in, start their timer
        $wpass = walkin_by_code($code);
        if ($wpass === null) {
            flash('That walk-in pass was not found.', 'err');
        } else {
            [$wok, $wmsg] = walkin_checkin((string)$wpass['id'], (string)$_SESSION['admin']);
            flash($wmsg, $wok ? 'ok' : 'err');
        }
        redirect('checkins.php');
    }
    if (valid_pass_code($code, 'FSR')) {            // the unpaid QR receipt made in the member app
        redirect('requests.php?code=' . urlencode($code));
    }
    if (walkqr_is_active($code) === 1) {            // the shared walk-in QR opens the walk-in desk
        redirect('walkins.php?desk=1');
    }
    if (strpos($code, 'FS-WALKIN') === 0) {
        flash('That walk-in QR is disabled — use an active one', 'err');
        redirect('checkins.php');
    }
    [$ok, $msg] = process_scan((string)($_POST['sid'] ?? ''));   // member ID (check in / out)
    flash($msg, $ok ? 'ok' : 'err');
    redirect('checkins.php');
}

$members = members();
$log = db()->getReference('checkins')->orderByKey()->limitToLast(100)->getValue() ?: [];
$log = array_reverse($log, true);
$walkNames = [];                                   // walk-in sessions appear in the log too
foreach (walkins_all() as $wid => $w) {
    $walkNames[$wid] = $w['name'];
}

page_start('Check-ins', 'checkins');
?>
<div class="top"><div><h1>Check-<em>ins</em></h1>
  <p class="sub">Open the camera and scan a member QR, a walk-in ticket or an app receipt, or type the code.</p></div>
  <?php if (face_enabled()): ?><a class="btn gh" href="facecheckin.php">Face check-in</a><?php endif; ?></div>

<div class="g g2">
  <div class="card">
    <div class="scanbox" id="sb"><div id="reader" hidden></div><i></i><i></i><i></i><i></i><u></u><span>Camera is off</span></div>
    <div class="acts" style="justify-content:center;margin-top:16px"><button class="btn" type="button" id="cam">Open camera</button></div>
    <form method="post" class="idin" id="scanform">
      <?= csrf_field() ?>
      <input id="sid" name="sid" placeholder="Member ID, walk-in pass or app receipt" aria-label="Member ID or pass code" list="ids" autocomplete="off" maxlength="300" autofocus required>
      <datalist id="ids"><?php foreach ($members as $m): ?><option value="<?= e($m['id']) ?>"><?= full_name($m) ?></option><?php endforeach; ?></datalist>
      <button class="btn gh">Enter</button>
    </form>
    <p class="m" style="margin-top:8px">Member QR toggles check-in / check-out. A walk-in ticket (FSW-…) checks that person in and starts their timer. An app receipt (FSR-…) opens the payment window. QR not scanning? Type its code above.</p>
  </div>

  <div class="card" data-live="recent">
    <div class="t">Recent check-ins</div>
    <?php if (!$log): ?><p class="m" style="margin-top:8px">No check-ins yet. Scan a QR to start.</p><?php endif; ?>
    <?php foreach (array_slice($log, 0, 10, true) as $c):
        $mid = (string)($c['mid'] ?? '');
        $isWalk = isset($walkNames[$mid]);
        $mm = $members[$mid] ?? null;
        if ($isWalk) {
            $ini = strtoupper(mb_substr($walkNames[$mid], 0, 1));
            $nameHtml = e($walkNames[$mid]) . ' <span class="m">(walk-in)</span>';
        } else {
            $ini = $mm ? strtoupper(mb_substr((string)($mm['fn'] ?? '?'), 0, 1) . mb_substr((string)($mm['ln'] ?? ''), 0, 1)) : '?';
            $nameHtml = full_name($mm);
        }
        $inPill = $isWalk ? '<span class="pill ok">Walk-in started</span>' : '<span class="pill ok">Inside</span>'; ?>
      <div class="row">
        <div class="av"><?= e($ini) ?></div>
        <div class="grow"><b><?= $nameHtml ?></b><div class="m"><?= date('D, M j · g:i A', (int)$c['in']) ?></div></div>
        <?= !empty($c['out']) ? '<span class="pill gr">Out ' . date('g:i A', (int)$c['out']) . '</span>' : $inPill ?>
      </div>
    <?php endforeach; ?>
  </div>
</div>

<div class="card tw" data-live="log"><table>
  <thead><tr><th>Member</th><th>Date</th><th>In</th><th>Out</th></tr></thead>
  <tbody>
  <?php if (!$log): ?><tr><td colspan="4" class="m">No check-ins yet.</td></tr><?php endif; ?>
  <?php foreach ($log as $c): $mid = (string)($c['mid'] ?? ''); ?>
    <tr>
      <td><b><?= isset($walkNames[$mid]) ? e($walkNames[$mid]) . ' <span class="m">(walk-in)</span>' : full_name($members[$mid] ?? null) ?></b></td>
      <td><?= date('D, M j', (int)$c['in']) ?></td>
      <td><?= date('g:i A', (int)$c['in']) ?></td>
      <td><?= !empty($c['out']) ? date('g:i A', (int)$c['out']) : '<span class="pill ok">Inside</span>' ?></td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>

<script src="<?= e(vendor_url('html5-qrcode.min.js', 'https://unpkg.com/html5-qrcode@2.3.8/html5-qrcode.min.js')) ?>"></script>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var btn = document.getElementById('cam'), box = document.getElementById('reader'), sb = document.getElementById('sb'), scanner = null, handled = false;
  btn.addEventListener('click', function () {
    if (scanner) { scanner.stop().then(function () { box.hidden = true; sb.classList.remove('on'); scanner = null; btn.textContent = 'Open camera'; }); return; }
    if (typeof Html5Qrcode === 'undefined') { alert('Camera scanner could not load. Type the ID instead.'); return; }
    box.hidden = false; sb.classList.add('on'); btn.textContent = 'Close camera';
    handled = false;
    scanner = new Html5Qrcode('reader');
    scanner.start({ facingMode: 'environment' }, { fps: 10, aspectRatio: 1 }, function (text) {
      if (handled) return;                       // the camera reports the same QR on many frames: submit once only
      handled = true;
      var send = function () {
        document.getElementById('sid').value = String(text).trim();
        document.getElementById('scanform').submit();
      };
      scanner.stop().then(send, send);
    }).catch(function () {
      box.hidden = true; sb.classList.remove('on'); scanner = null; btn.textContent = 'Open camera';
      alert('Could not open the camera. Camera access needs HTTPS or localhost, and permission to use it.');
    });
  });
})();
</script>
<?php page_end();