<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$now = time();

/* ---------------- live status for the QR pop-up (polled every few seconds) ---------------- */
if (isset($_GET['poll'])) {
    $pref = strtoupper(trim((string)$_GET['poll']));
    $items = [];
    if (valid_walkin_id($pref) === 1 || valid_group_id($pref) === 1) {
        foreach (walkins_of(walkins_all(1), $pref) as $pid => $pw) {
            $items[] = ['id' => (string)$pid, 'st' => (string)$pw['status']];
        }
    }
    header('Content-Type: application/json');
    echo json_encode(['items' => $items]);
    exit;
}

/* ---------------- actions ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)pick($_POST, 'action', '');
    $wid = strtoupper(trim((string)pick($_POST, 'id', '')));

    // where to go afterwards (only pages of this screen are allowed)
    $target = 'walkins.php';
    $back = (string)pick($_POST, 'back', '');
    if (preg_match('/^walkins\.php(\?[A-Za-z0-9=&_\-]*)?$/', $back) === 1) {
        $target = $back;
    }

    $walk = walkins_all(1);

    if ($act === 'collect') {
        $r = wrate();
        $lead = clean_text((string)pick($_POST, 'name', ''), 60);
        $phone = clean_text((string)pick($_POST, 'phone', ''), 20);
        $noApp = 1;                       // every walk-in is staff-managed now: no QR, staff check in and out
        $checkNow = 0;
        if ((int)pick($_POST, 'checknow', 0) === 1) {
            $checkNow = 1;
        }
        $max = max(1, min(20, (int)(cfg('walkin_max_group') ?: 10)));
        $size = max(1, min($max, (int)pick($_POST, 'size', 1)));
        $guests = [];
        $gp = $_POST['guest'] ?? [];
        if (is_array($gp)) {
            foreach (array_slice($gp, 0, $size - 1) as $gname) {
                $guests[] = clean_text((string)$gname, 60);
            }
        }
        $amount = (int)$r['price'] * $size;
        $err = '';
        if ($lead === '') {
            $err = 'Enter the customer\'s name.';
        } elseif ($phone !== '' && preg_match('/^[0-9+\-\s()]{7,20}$/', $phone) !== 1) {
            $err = 'That phone number is not valid. Leave it empty if they have none.';
        } elseif (gym_is_open() === 0) {
            $err = 'The gym is closed. Open it from Overview before selling walk-in passes.';
        } elseif (walkin_session_seconds((int)$r['mins'] * 60, $now) <= 0) {
            $err = 'The gym has closed for today.';
        }
        $pay = null;
        if ($err === '') {
            [$pay, $err] = payment_from_post($amount);
        }
        if ($err !== '' || $pay === null) {
            flash($err, 'err');
            redirect('walkins.php?desk=1');
        }
        [$ref, $payId] = walkin_issue($lead, $phone, $size, $guests, $pay, $noApp);
        if ($noApp === 1) {
            // no app / no phone: no QR pop-up. Staff check them in (now or later from the list) and check them out.
            $madeIds = array_keys(walkins_of(walkins_all(1), $ref));
            $inCount = 0;
            $failMsg = '';
            if ($checkNow === 1) {
                foreach ($madeIds as $mid) {
                    [$cok, $cmsg] = walkin_checkin((string)$mid, (string)$_SESSION['admin']);
                    if ($cok === true) {
                        $inCount = $inCount + 1;
                    } elseif ($failMsg === '') {
                        $failMsg = $cmsg;
                    }
                }
            }
            if ($failMsg !== '') {
                flash('Paid ' . peso($amount) . '. ' . $failMsg . ' The pass is saved: press Check in on the list when ready.', 'err');
            } elseif ($inCount > 0) {
                flash('Paid ' . peso($amount) . ' · ' . $inCount . ' checked in, timer started. Press Check out on the list when they leave.');
            } else {
                flash('Paid ' . peso($amount) . ' · ' . count($madeIds) . ' pass' . (count($madeIds) > 1 ? 'es' : '') . ' saved. Press Check in on the list when they arrive.');
            }
            redirect('walkins.php');
        }
        flash('Paid ' . peso($amount) . ' · ' . $size . ' pass' . ($size > 1 ? 'es' : '') . ' ready. Ask each person to scan their QR.');
        redirect('walkins.php?pass=' . urlencode($ref));

    } elseif ($act === 'checkin') {
        if (valid_walkin_id($wid) === 0 || isset($walk[$wid]) === false) {
            flash('Walk-in not found.', 'err');
        } else {
            [$ok, $msg] = walkin_checkin($wid, (string)$_SESSION['admin']);
            flash($msg, $ok ? 'ok' : 'err');
        }

    } elseif ($act === 'start' || $act === 'pause' || $act === 'stop') {
        if (valid_walkin_id($wid) === 0 || isset($walk[$wid]) === false) {
            flash('Walk-in not found.', 'err');
            redirect($target);
        }
        $w = $walk[$wid];
        $st = $w['status'];
        if ($act === 'start' && $st === 'paused') {
            db()->getReference('walkins/' . $wid)->update(['status' => 'running', 't0' => $now]);
            flash('Resumed');
        } elseif ($act === 'pause' && $st === 'running') {
            db()->getReference('walkins/' . $wid)->update([
                'rem' => walkin_remaining($w, $now), 't0' => 0, 'status' => 'paused',
            ]);
            flash('Paused');
        } elseif ($act === 'stop' && ($st === 'running' || $st === 'paused')) {
            walkin_finish($wid, $w, 'stopped', $now);
            if ((int)pick($w, 'noapp', 0) === 1) {
                flash($w['name'] . ' (' . $wid . ') checked out.');
            } else {
                flash($w['name'] . ' (' . $wid . ') session stopped.');
            }
        } else {
            flash('That session has ended or is already in that state.', 'err');
        }
    }
    occupancy_sync();   // pause / resume / stop change who is inside
    redirect($target);
}

/* ---------------- data ---------------- */
$walk = walkins_all();
$r = wrate();
$price = (int)$r['price'];
$maxGroup = max(1, min(20, (int)(cfg('walkin_max_group') ?: 10)));

$list = $walk;
krsort($list, SORT_STRING);                 // newest first
$list = array_slice($list, 0, 80, true);

// which pop-up (if any) is open: desk, then pass (QR), then controls
$showDesk = ((string)pick($_GET, 'desk', '') === '1') ? 1 : 0;
$passRef = strtoupper(trim((string)pick($_GET, 'pass', '')));
$people = [];
if (valid_walkin_id($passRef) === 1 || valid_group_id($passRef) === 1) {
    $people = walkins_of($walk, $passRef);
}
if (count($people) === 0) {
    $passRef = '';
}
$ctl = strtoupper(trim((string)pick($_GET, 'w', '')));
if (valid_walkin_id($ctl) === 0 || isset($walk[$ctl]) === false) {
    $ctl = '';
}
if ($showDesk === 1) {
    $passRef = '';
    $ctl = '';
}
if ($passRef !== '') {
    $ctl = '';
}

/** Check in / Pause / Resume / Stop buttons for one walk-in. $back = page to return to. */
$buttons = function (array $w, string $back, string $mode) {
    $form = function (string $action, string $label, string $cls) use ($w, $back) {
        return '<form method="post" class="inline">' . csrf_field()
            . '<input type="hidden" name="action" value="' . $action . '">'
            . '<input type="hidden" name="id" value="' . e($w['id']) . '">'
            . '<input type="hidden" name="back" value="' . e($back) . '">'
            . '<button class="btn ' . $cls . '">' . $label . '</button></form>';
    };
    $noAppRow = 0;
    if ((int)pick($w, 'noapp', 0) === 1) {
        $noAppRow = 1;
    }
    $stopLabel = 'Stop';
    if ($noAppRow === 1) {
        $stopLabel = 'Check out';
    }
    $qrLink = '<a class="btn gh sm" href="walkins.php?pass=' . urlencode((string)(pick($w, 'grp', '') !== '' ? $w['grp'] : $w['id'])) . '">Show QR</a>';
    $s = $w['status'];
    if ($mode === 'row') {
        if ($s === 'ready') {
            if ($noAppRow === 1) {
                return $form('checkin', 'Check in', 'sm');
            }
            return $qrLink . $form('checkin', 'Check in', 'sm');
        }
        if ($s === 'running') {
            return $form('pause', 'Pause', 'gh sm') . $form('stop', $stopLabel, 'red sm');
        }
        if ($s === 'paused') {
            return $form('start', 'Resume', 'sm') . $form('stop', $stopLabel, 'red sm');
        }
        return '';
    }
    // big pop-up controls
    if ($s === 'ready' && $noAppRow === 1) {
        return '<p class="m">Paid. No app / no phone: staff check this person in and out.</p>'
            . str_replace('class="btn ', 'class="btn w ', $form('checkin', 'Check in now', ''));
    }
    if ($s === 'ready') {
        return '<p class="m">Paid. The customer scans their QR to check in, or you can check them in here.</p>'
            . '<div class="two">' . $qrLink . str_replace('class="btn ', 'class="btn w ', $form('checkin', 'Check in now', '')) . '</div>';
    }
    if ($s === 'running') {
        return '<div class="two">' . $form('pause', 'Pause', 'gh') . $form('stop', $stopLabel, 'red') . '</div>';
    }
    if ($s === 'paused') {
        return '<div class="two">' . $form('start', 'Resume', '') . $form('stop', $stopLabel, 'red') . '</div>';
    }
    return '<p class="m">This session has ended.</p>';
};

$stLabel = ['ready' => 'Paid · not scanned', 'running' => 'Checked in', 'paused' => 'Paused', 'done' => 'Finished', 'waiting' => 'Not paid'];

page_start('Walk-ins', 'walkins');
?>
<style>
.tks{display:grid;grid-template-columns:repeat(auto-fit,minmax(210px,1fr));gap:12px;margin:14px 0;text-align:center}
.tk{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:12px}
.tk .qr{margin:8px 0}
@media print{body *{visibility:hidden}.printarea,.printarea *{visibility:visible}.printarea{position:absolute;left:0;top:0;width:100%;background:#fff;color:#000;border:0;box-shadow:none}.noprint{display:none!important}.tk{border:1px solid #000!important;background:#fff!important;color:#000!important;break-inside:avoid}.tk .m{color:#333!important}}
</style>

<div class="top"><div><h1>Walk-<em>ins</em></h1>
  <p class="sub">Take the name and payment. Staff check each person in, and check them out when they leave. No QR and no app needed.</p></div>
  <a class="btn" href="walkins.php?desk=1">+ New walk-in</a></div>

<div class="card">
  <div class="t">How it works</div>
  <div class="kv"><b>1.</b> Press <b>New walk-in</b>, enter the name (phone is optional), and how many people are coming together.</div>
  <div class="kv"><b>2.</b> Collect one payment for everyone (<?= peso($price) ?> per person · <?= e(wdur((int)$r['mins'])) ?>). Choose cash or online.</div>
  <div class="kv"><b>3.</b> Staff check them in right after paying (or later with <b>Check in</b>) and press <b>Check out</b> when they leave. Nobody can stay past closing time. Non-members only.</div>
</div>

<div class="card tw" style="margin-top:16px"><table>
  <thead><tr><th>Walk-in</th><th>Paid</th><th>Time left</th><th>Status</th><th></th></tr></thead>
  <tbody>
  <?php if (count($list) === 0): ?><tr><td colspan="5" class="m">No walk-ins yet. Press “New walk-in”.</td></tr><?php endif; ?>
  <?php foreach ($list as $w): ?>
    <tr>
      <td><b><?= e($w['name']) ?></b><div class="m"><?= e($w['id']) ?><?= pick($w, 'grp', '') !== '' ? ' · ' . e((string)$w['grp']) : '' ?> · <?= date('g:i A', (int)pick($w, 'created', 0)) ?></div></td>
      <td><?= $w['status'] === 'waiting' ? '—' : peso($w['price']) ?><div class="m"><?= e((string)pick($w, 'method', '')) ?></div></td>
      <td><b class="mono" data-cd="<?= e($w['id']) ?>"><?= in_array($w['status'], ['running', 'paused'], true) ? fmt_cd(walkin_remaining($w, $now)) : '—' ?></b></td>
      <td><?= walkin_pill($w) ?></td>
      <td style="text-align:right"><div class="wbtns"><?= $buttons($w, 'walkins.php', 'row') ?><a class="btn sm" href="walkins.php?w=<?= urlencode($w['id']) ?>">Details</a></div></td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>

<?php if ($showDesk === 1): ?>
<div class="dim" id="dim"><div class="modal v4" style="width:min(460px,100%);text-align:left">
  <div class="lab">New walk-in</div><div class="t" style="font-size:30px">Walk-in desk</div>
  <p class="m"><?= e($r['name']) ?> · <?= peso($price) ?> per person · <?= e(wdur((int)$r['mins'])) ?></p>
  <form method="post" id="deskform" autocomplete="off"><?= csrf_field() ?><input type="hidden" name="action" value="collect">
    <label for="wn">Name</label>
    <input id="wn" name="name" required maxlength="60" autofocus placeholder="Customer name">
    <label for="wp">Phone number <span class="m">(optional)</span></label>
    <input id="wp" name="phone" maxlength="20" inputmode="tel" pattern="[0-9+\-\s()]{7,20}" placeholder="09XX XXX XXXX">
    <label for="wc">How many people? <span class="m">(one payment for everyone)</span></label>
    <input id="wc" name="size" type="number" min="1" max="<?= $maxGroup ?>" value="1" required>
    <div id="guests" hidden></div>
    <div class="kv" style="margin-top:12px"><b id="sum"><?= peso($price) ?> × 1 = <?= peso($price) ?></b></div>
    <?= payment_fields_html($price) ?>
    <label class="trust" style="margin:12px 0 0"><input type="checkbox" name="checknow" id="checknow" value="1" checked><span><b>Check in right after paying</b><small>Starts their timer now.</small></span></label>
    <button class="btn w" style="margin-top:14px" id="paybtn">Collect payment</button>
  </form>
  <a class="btn gh w" href="walkins.php">Close</a>
</div></div>
<script nonce="<?= e(nonce()) ?>">
<?= payment_fields_js() ?>
(function () {
  var price = <?= $price ?>, max = <?= $maxGroup ?>;
  var size = document.getElementById('wc'), box = document.getElementById('guests'), sum = document.getElementById('sum');
  function peso(n) { return '₱' + Number(n).toLocaleString('en-US'); }
  function paint() {
    var n = Math.max(1, Math.min(max, parseInt(size.value || '1', 10) || 1));
    sum.textContent = peso(price) + ' × ' + n + ' = ' + peso(price * n);
    if (window.pfSetAmount) { window.pfSetAmount(price * n); }
    var have = box.querySelectorAll('input').length;
    while (have > n - 1) { box.removeChild(box.lastChild); have--; }
    while (have < n - 1) {
      var inp = document.createElement('input');
      inp.name = 'guest[]'; inp.maxLength = 60; inp.placeholder = 'Person ' + (have + 2) + ' name (optional)';
      inp.style.marginTop = '6px';
      box.appendChild(inp); have++;
    }
    box.hidden = (n < 2);
  }
  size.addEventListener('input', paint);
  paint();
})();
</script>
<?php endif; ?>

<?php if ($passRef !== ''):
    $first = reset($people);
    $payId = (string)pick($first, 'pay', '');
    $allIn = true;
    foreach ($people as $pw) {
        if ($pw['status'] === 'ready') {
            $allIn = false;
        }
    }
    $backPass = 'walkins.php?pass=' . urlencode($passRef); ?>
<div class="dim" id="dim"><div class="modal v4 printarea" style="width:min(780px,100%)">
  <div class="lab"><?= count($people) > 1 ? 'Group of ' . count($people) . ' · one payment' : 'Walk-in' ?> · <?= e(cfg('gym_name')) ?></div>
  <div class="t" style="font-size:30px"><?= e((string)pick($first, 'lead', $first['name'])) ?></div>
  <p class="m noprint">Paid. Each person scans <b>their own</b> QR with the phone camera to check in. Their timer starts when they scan.</p>
  <?php if (public_url_is_local()): ?>
  <div class="msg bad noprint" style="margin:8px 0;text-align:left">These QR codes open <b><?= e(public_base_url()) ?></b>, which only works on this computer.
    For customer phones, add <code>'public_url' =&gt; 'https://your-address'</code> to config.php (your live domain, or this PC's Wi-Fi address). Until then staff can still scan the tickets on the Check-ins page.</div>
  <?php endif; ?>
  <div class="tks">
    <?php foreach ($people as $pw): $code = (string)pick($pw, 'code', ''); ?>
    <div class="tk">
      <b><?= e($pw['name']) ?></b>
      <div class="qr"><div data-qr="<?= e(pass_url($code)) ?>" data-size="170"></div><div style="text-align:center;margin-top:6px"><?= e($code) ?></div></div>
      <div class="m"><?= e(wdur((int)$r['mins'])) ?> · valid today</div>
      <div class="noprint" style="margin-top:8px">
        <span class="<?= $pw['status'] === 'running' ? 'pill ok' : ($pw['status'] === 'done' ? 'pill gr' : 'pill') ?>" data-st="<?= e($pw['id']) ?>"><?= e($stLabel[$pw['status']] ?? $pw['status']) ?></span>
        <?php if ($pw['status'] === 'ready'): ?>
        <form method="post" class="inline" data-sbtn="<?= e($pw['id']) ?>"><?= csrf_field() ?><input type="hidden" name="action" value="checkin"><input type="hidden" name="id" value="<?= e($pw['id']) ?>"><input type="hidden" name="back" value="<?= e($backPass) ?>"><button class="btn gh sm">Check in (staff)</button></form>
        <?php endif; ?>
      </div>
    </div>
    <?php endforeach; ?>
  </div>
  <p class="msg ok noprint" id="allin" <?= $allIn ? '' : 'hidden' ?>>Everyone is checked in.</p>
  <div class="two noprint">
    <?php if ($payId !== ''): ?><a class="btn gh" href="payments.php?rc=<?= urlencode($payId) ?>&amp;f=all">View receipt</a><?php endif; ?>
    <button class="btn gh" type="button" id="prn">Print tickets</button>
  </div>
  <a class="btn w noprint" href="walkins.php" style="margin-top:8px">Done</a>
</div></div>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var labels = {ready: 'Paid · not scanned', running: 'Checked in', paused: 'Paused', done: 'Finished', waiting: 'Not paid'};
  document.getElementById('prn').addEventListener('click', function () { window.print(); });
  function tick() {
    fetch('walkins.php?poll=<?= e(urlencode($passRef)) ?>', {credentials: 'same-origin'}).then(function (r) { return r.json(); }).then(function (d) {
      var all = true;
      (d.items || []).forEach(function (it) {
        var p = document.querySelector('[data-st="' + it.id + '"]');
        if (p) {
          p.textContent = labels[it.st] || it.st;
          p.className = it.st === 'running' ? 'pill ok' : (it.st === 'done' ? 'pill gr' : 'pill');
        }
        if (it.st !== 'ready') {
          var f = document.querySelector('[data-sbtn="' + it.id + '"]');
          if (f) { f.hidden = true; }
        } else { all = false; }
      });
      document.getElementById('allin').hidden = !all;
    }).catch(function () {});
  }
  setInterval(tick, 4000);
})();
</script>
<?php endif; ?>

<?php if ($ctl !== ''): $w = $walk[$ctl]; ?>
<div class="dim" id="dim"><div class="modal v4">
  <div class="lab">Walk-in · <?= e($w['id']) ?><?= pick($w, 'grp', '') !== '' ? ' · ' . e((string)$w['grp']) : '' ?></div><div class="t" style="font-size:30px"><?= e($w['name']) ?></div>
  <?php if (pick($w, 'phone', '') !== ''): ?><p class="m"><?= e((string)$w['phone']) ?> · paid <?= peso($w['price']) ?> (<?= e((string)pick($w, 'method', '')) ?>)</p><?php endif; ?>
  <div class="cd" data-cd="<?= e($w['id']) ?>"><?= in_array($w['status'], ['running', 'paused'], true) ? fmt_cd(walkin_remaining($w, $now)) : '—' ?></div>
  <div style="margin-bottom:10px"><?= walkin_pill($w) ?></div>
  <?= $buttons($w, 'walkins.php?w=' . urlencode($w['id']), 'big') ?>
  <a class="btn gh w" href="walkins.php">Close</a>
</div></div>
<?php endif; ?>

<script src="<?= e(vendor_url('qrcode.min.js', 'https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js')) ?>"></script>
<script nonce="<?= e(nonce()) ?>">
(function () {
  document.querySelectorAll('[data-qr]').forEach(function (el) {
    var size = parseInt(el.getAttribute('data-size') || '180', 10);
    new QRCode(el, { text: el.getAttribute('data-qr'), width: size, height: size });
  });
  var dim = document.getElementById('dim');
  if (dim !== null && document.getElementById('deskform') === null) {
    dim.addEventListener('click', function (e) { if (e.target === dim) { location.href = 'walkins.php'; } });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape') { location.href = 'walkins.php'; } });
  }
})();
</script>
<?php page_end();
