<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$now = time();

/* ---------------- actions ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)pick($_POST, 'action', '');
    $from = (string)pick($_POST, 'from', '');
    $wid = strtoupper(trim((string)pick($_POST, 'id', '')));

    // where to go afterwards: back into the pop-up the staff member was using
    $target = 'walkins.php';
    if ($from === 'desk') {
        $target = 'walkins.php?desk=1';
    }
    if ($from === 'ctl' && valid_walkin_id($wid) === 1) {
        $target = 'walkins.php?w=' . urlencode($wid);
    }

    $walk = walkins_all();

    if ($act === 'add') {
        $r = wrate();
        $name = clean_text((string)pick($_POST, 'name', ''), 60);
        $newId = walkin_next_id($walk);
        if ($name === '') {
            $name = 'Walk-in ' . (int)substr($newId, 5);
        }
        db()->getReference('walkins/' . $newId)->set([
            'name' => $name, 'status' => 'waiting', 'rem' => (int)$r['mins'] * 60, 't0' => 0,
            'price' => (int)$r['price'], 'created' => $now, 'by' => (string)$_SESSION['admin'],
            'ck' => '', 'ended' => 0, 'reason' => '', 'paid' => 0, 'pay' => '',
        ]);
        audit('walkin.add', $newId, $name . ' · ' . peso($r['price']));
        flash('Added — press Collect payment (' . peso($r['price']) . ') to start the timer');

    } elseif ($act === 'start' || $act === 'pause' || $act === 'stop') {
        if (valid_walkin_id($wid) === 0 || isset($walk[$wid]) === false) {
            flash('Walk-in not found.', 'err');
            redirect($target);
        }
        $w = $walk[$wid];
        $st = $w['status'];

        if ($act === 'start' && $st === 'waiting') {
            flash('Collect payment first.', 'err');
        } elseif ($act === 'start' && $st === 'paused') {
            db()->getReference('walkins/' . $wid)->update(['status' => 'running', 't0' => $now]);
            audit('walkin.resume', $wid, $w['name']);
            flash('Resumed');
        } elseif ($act === 'pause' && $st === 'running') {
            db()->getReference('walkins/' . $wid)->update([
                'rem' => walkin_remaining($w, $now), 't0' => 0, 'status' => 'paused',
            ]);
            audit('walkin.pause', $wid, $w['name']);
            flash('Paused');
        } elseif ($act === 'stop' && ($st === 'running' || $st === 'paused')) {
            walkin_finish($wid, $w, 'stopped', $now);
            flash($w['name'] . ' (' . $wid . ') session stopped.');
        } else {
            flash('That session has ended or is already in that state.', 'err');
        }

    } elseif ($act === 'pay') {
        // cash at the counter: record the payment, then start the timer
        $payBack = 'walkins.php?pay=' . urlencode($wid) . '&from=' . urlencode($from);
        if (valid_walkin_id($wid) === 0 || isset($walk[$wid]) === false) {
            flash('Walk-in not found.', 'err');
            redirect($target);
        }
        $w = $walk[$wid];
        $due = (int)$w['price'];
        $tendered = (int)round((float)pick($_POST, 'tendered', 0));
        $block = walkin_start_block($walk);
        if ($w['status'] !== 'waiting' || (int)pick($w, 'paid', 0) === 1) {
            flash('That walk-in is already paid.', 'err');
            redirect($target);
        }
        if ($block !== '') {
            flash($block, 'err');
            redirect($target);
        }
        if ($tendered < $due) {
            flash('Cash received is less than the amount due (' . peso($due) . ').', 'err');
            redirect($payBack);
        }
        $payId = payment_record([
            'item' => 'Session · ' . wdur((int)round((int)$w['rem'] / 60)), 'cat' => 'Walk-in', 'rate_id' => '',
            'amount' => $due, 'tendered' => $tendered, 'wid' => $wid, 'payer' => $w['name'],
        ]);
        $ref = db()->getReference('checkins')->push([
            'mid' => $wid, 'in' => $now, 'out' => 0, 'by' => (string)$_SESSION['admin'], 'walk' => 1,
        ]);
        db()->getReference('walkins/' . $wid)->update([
            'status' => 'running', 't0' => $now, 'ck' => $ref->getKey(), 'paid' => 1, 'pay' => $payId,
        ]);
        audit('walkin.start', $wid, $w['name']);
        flash($w['name'] . ' — paid, timer started');
        redirect('walkins.php?rc=' . urlencode($payId) . '&from=' . urlencode($from));

    } elseif ($act === 'rename') {
        $newName = clean_text((string)pick($_POST, 'name', ''), 60);
        if (valid_walkin_id($wid) === 0 || isset($walk[$wid]) === false) {
            flash('Walk-in not found.', 'err');
        } elseif ($newName === '') {
            flash('Type a name.', 'err');
        } else {
            db()->getReference('walkins/' . $wid)->update(['name' => $newName]);
            audit('walkin.rename', $wid, $walk[$wid]['name'] . ' → ' . $newName);
            flash('Name updated');
        }

    } elseif ($act === 'del') {
        require_admin();
        if (valid_walkin_id($wid) === 0 || isset($walk[$wid]) === false) {
            flash('Walk-in not found.', 'err');
        } elseif ($walk[$wid]['status'] === 'running' || $walk[$wid]['status'] === 'paused') {
            flash('Stop the session before deleting it.', 'err');
        } else {
            $ck = (string)pick($walk[$wid], 'ck', '');
            if ($ck !== '') {
                db()->getReference('checkins/' . $ck)->remove();
            }
            db()->getReference('walkins/' . $wid)->remove();
            audit('walkin.delete', $wid, $walk[$wid]['name']);
            flash($wid . ' deleted (its payment record is kept)');
        }
        $target = ($from === 'desk') ? 'walkins.php?desk=1' : 'walkins.php';

    } elseif ($act === 'qradd') {
        require_admin();
        $qrs = walkqr_all();
        $n = 0;
        foreach ($qrs as $code => $q) {
            if (preg_match('/^FS-WALKIN-B(\d+)$/', (string)$code, $x) === 1 && (int)$x[1] > $n) {
                $n = (int)$x[1];
            }
        }
        $n = $n + 1;
        $code = 'FS-WALKIN-B' . $n;
        db()->getReference('walkqr/' . $code)->set(['label' => 'Backup QR ' . $n, 'ord' => $now]);
        audit('walkin.qr.add', $code);
        redirect('walkins.php?qr=' . urlencode($code));

    } elseif ($act === 'qrdel') {
        require_admin();
        $code = strtoupper(trim((string)pick($_POST, 'code', '')));
        $qrs = walkqr_all();
        if (valid_walkin_qr($code) === 0 || isset($qrs[$code]) === false) {
            flash('QR code not found.', 'err');
        } elseif (count($qrs) < 2) {
            flash('Keep at least one walk-in QR.', 'err');
        } else {
            db()->getReference('walkqr/' . $code)->remove();
            audit('walkin.qr.remove', $code);
            flash($code . ' disabled');
        }
    }
    redirect($target);
}

/* ---------------- data ---------------- */
$walk = walkins_all();
$qrs = walkqr_all();
$r = wrate();
$mainQr = (string)array_key_first($qrs);

$list = $walk;
krsort($list, SORT_STRING);                 // newest first
$active = [];
foreach ($list as $wid => $w) {
    if ($w['status'] !== 'done') {
        $active[$wid] = $w;
    }
}

// which pop-up (if any) is open
$showDesk = 0;
if ((string)pick($_GET, 'desk', '') === '1') {
    $showDesk = 1;
}
$ctl = strtoupper(trim((string)pick($_GET, 'w', '')));
if (valid_walkin_id($ctl) === 0 || isset($walk[$ctl]) === false) {
    $ctl = '';
}
$qrShow = strtoupper(trim((string)pick($_GET, 'qr', '')));
if (valid_walkin_qr($qrShow) === 0 || isset($qrs[$qrShow]) === false) {
    $qrShow = '';
}

$payFor = strtoupper(trim((string)pick($_GET, 'pay', '')));
if (valid_walkin_id($payFor) === 0 || isset($walk[$payFor]) === false || $walk[$payFor]['status'] !== 'waiting') {
    $payFor = '';
}
$rcId = trim((string)pick($_GET, 'rc', ''));
$rcPay = null;
if (valid_payment_id($rcId) === 1) {
    $one = db()->getReference('payments/' . $rcId)->getValue();
    if (is_array($one) === true) {
        $one['id'] = $rcId;
        foreach (['no', 'item', 'cat', 'mid', 'wid', 'payer', 'status', 'note', 'by'] as $k) {
            $one[$k] = (string)pick($one, $k, '');
        }
        foreach (['amount', 'tendered', 'change', 'at'] as $k) {
            $one[$k] = (int)pick($one, $k, 0);
        }
        $rcPay = $one;
    }
}
$fromBack = (string)pick($_GET, 'from', '');
$closeTo = 'walkins.php';
if ($fromBack === 'desk') {
    $closeTo = 'walkins.php?desk=1';
}

// only one pop-up at a time: receipt, payment, desk, controls, then QR
if ($rcPay !== null) {
    $payFor = '';
}
if ($rcPay !== null || $payFor !== '') {
    $showDesk = 0;
}
if ($showDesk === 1) {
    $ctl = '';
}
if ($rcPay !== null || $payFor !== '' || $showDesk === 1 || $ctl !== '') {
    $qrShow = '';
}
if ($rcPay !== null || $payFor !== '') {
    $ctl = '';
}
if ($fromBack === 'ctl' && $rcPay !== null && $rcPay['wid'] !== '') {
    $closeTo = 'walkins.php?w=' . urlencode($rcPay['wid']);
}

/** Start / Pause / Resume / Stop buttons for one walk-in. $from = desk | ctl */
$buttons = function (array $w, string $from, string $mode) {
    $form = function (string $action, string $label, string $cls) use ($w, $from) {
        return '<form method="post" class="inline">' . csrf_field()
            . '<input type="hidden" name="action" value="' . $action . '">'
            . '<input type="hidden" name="id" value="' . e($w['id']) . '">'
            . '<input type="hidden" name="from" value="' . e($from) . '">'
            . '<button class="btn ' . $cls . '">' . $label . '</button></form>';
    };
    $s = $w['status'];
    if ($mode === 'row') {
        if ($s === 'waiting') {
            return '<a class="btn sm" href="walkins.php?pay=' . urlencode($w['id']) . '&from=' . $from . '">Collect payment</a>';
        }
        if ($s === 'running') {
            return $form('pause', 'Pause', 'gh sm') . $form('stop', 'Stop', 'red sm');
        }
        return $form('start', 'Resume', 'sm') . $form('stop', 'Stop', 'red sm');
    }
    // big pop-up controls
    if ($s === 'waiting') {
        return '<p class="m">Collect ' . peso($w['price']) . ' first. The timer starts when payment is recorded.</p><a class="btn w" href="walkins.php?pay=' . urlencode($w['id']) . '&from=' . $from . '">Collect payment</a>';
    }
    if ($s === 'running') {
        return '<div class="two">' . $form('pause', 'Pause', 'gh') . $form('stop', 'Stop', 'red') . '</div>';
    }
    if ($s === 'paused') {
        return '<div class="two">' . $form('start', 'Resume', '') . $form('stop', 'Stop', 'red') . '</div>';
    }
    return '<p class="m">This session has ended.</p>';
};

page_start('Walk-ins', 'walkins');
?>
<div class="top"><div><h1>Walk-<em>ins</em></h1>
  <p class="sub">One shared QR for all walk-ins. Scan it, collect payment, then start their timer.</p></div>
  <a class="btn" href="walkins.php?desk=1">Open walk-in desk</a></div>

<div class="g g2">
  <div class="card" style="text-align:center">
    <div class="t">Walk-in QR</div>
    <p class="m">Print it or keep it on screen at the front desk.</p>
    <div class="qr"><div data-qr="<?= e($mainQr) ?>" data-size="200"></div><div style="text-align:center;margin-top:6px"><?= e($mainQr) ?></div></div>
  </div>
  <div class="card">
    <div class="row" style="border:0;padding:0 0 6px"><div class="t grow">Walk-in QR codes</div>
      <?php if (is_admin()): ?>
      <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="qradd"><button class="btn sm">+ Backup QR</button></form>
      <?php endif; ?>
    </div>
    <p class="m"><?= e($r['name']) ?> · <?= peso($r['price']) ?> · <?= e(wdur((int)$r['mins'])) ?>. Every code below opens the same walk-in desk.</p>
    <?php $i = 0; foreach ($qrs as $q): ?>
      <div class="row">
        <div class="av"><?= $i === 0 ? 'M' : 'B' ?></div>
        <div class="grow"><b><?= e($q['label']) ?></b><div class="m mono"><?= e($q['code']) ?></div></div>
        <a class="btn gh sm" href="walkins.php?qr=<?= urlencode($q['code']) ?>">Show</a>
        <?php if (is_admin() && count($qrs) > 1): ?>
        <form method="post" class="inline" data-ask="Disable <?= e($q['code']) ?>?"><?= csrf_field() ?><input type="hidden" name="action" value="qrdel"><input type="hidden" name="code" value="<?= e($q['code']) ?>"><button class="btn gh sm">Remove</button></form>
        <?php endif; ?>
      </div>
    <?php $i++; endforeach; ?>
    <p class="m" style="margin-top:12px">QR damaged or not scanning? Make a backup QR, or type its code in the Check-ins ID box.</p>
  </div>
</div>

<div class="card tw" style="margin-top:16px"><table>
  <thead><tr><th>Walk-in</th><th>Paid</th><th>Time left</th><th>Status</th><th></th></tr></thead>
  <tbody>
  <?php if (count($list) === 0): ?><tr><td colspan="5" class="m">No walk-ins yet. Scan the walk-in QR or open the desk.</td></tr><?php endif; ?>
  <?php foreach ($list as $w): ?>
    <tr>
      <td><b><?= e($w['name']) ?></b><div class="m"><?= e($w['id']) ?> · <?= date('g:i A', (int)pick($w, 'created', 0)) ?></div></td>
      <td><?= (int)pick($w, 'paid', 0) === 1 ? peso($w['price']) : '—' ?></td>
      <td><b class="mono" data-cd="<?= e($w['id']) ?>"><?= fmt_cd(walkin_remaining($w, $now)) ?></b></td>
      <td><?= walkin_pill($w) ?></td>
      <td style="text-align:right"><a class="btn sm" href="walkins.php?w=<?= urlencode($w['id']) ?>">Controls</a></td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>

<?php if ($payFor !== ''): $w = $walk[$payFor]; ?>
<div class="dim" id="dim"><div class="modal v4">
  <div class="lab">Cash payment · <?= e($w['id']) ?></div><div class="t" style="font-size:30px"><?= e($w['name']) ?></div>
  <div class="m" style="margin-top:10px">Amount due</div><div class="cd" id="due" data-due="<?= (int)$w['price'] ?>"><?= peso($w['price']) ?></div>
  <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="pay"><input type="hidden" name="id" value="<?= e($w['id']) ?>"><input type="hidden" name="from" value="<?= e($fromBack) ?>">
    <label for="tend" style="text-align:left">Cash received (₱)</label>
    <input id="tend" name="tendered" type="number" min="<?= (int)$w['price'] ?>" step="1" value="<?= (int)$w['price'] ?>" required autofocus>
    <p class="m" style="margin-top:8px">Change: <b id="chg">₱0</b></p>
    <button class="btn w">Record payment &amp; start timer</button>
  </form>
  <a class="btn gh w" href="<?= $fromBack === 'ctl' ? 'walkins.php?w=' . urlencode($w['id']) : e($closeTo) ?>">Cancel</a>
</div></div>
<?php endif; ?>

<?php if ($rcPay !== null): ?>
<div class="dim" id="dim"><div class="modal v4" style="text-align:left">
  <?= payment_receipt_html($rcPay) ?>
  <div class="two" style="margin-top:14px"><button type="button" class="btn gh" data-print>Print</button><a class="btn" href="<?= e($closeTo) ?>" style="margin:0">Done</a></div>
</div></div>
<?php endif; ?>

<?php if ($showDesk === 1): ?>
<div class="dim" id="dim"><div class="modal v4">
  <div class="lab">Walk-in QR scanned</div><div class="t" style="font-size:30px">Walk-in desk</div>
  <p class="m"><?= e($r['name']) ?> · <?= peso($r['price']) ?> · <?= e(wdur((int)$r['mins'])) ?></p>
  <form method="post" class="idin"><?= csrf_field() ?><input type="hidden" name="action" value="add"><input type="hidden" name="from" value="desk">
    <input id="wn" name="name" placeholder="Walk-in name (optional)" maxlength="60" autocomplete="off" autofocus>
    <button class="btn" style="margin:0;white-space:nowrap">+ Add</button></form>
  <div style="text-align:left;margin-top:12px">
    <?php if (count($active) === 0): ?><p class="m">No active walk-ins. Add a name above, collect payment, then press Start.</p><?php endif; ?>
    <?php foreach ($active as $w): ?>
      <div class="row" style="flex-wrap:wrap">
        <div class="grow"><b><?= e($w['name']) ?></b><div class="m"><?= e($w['id']) ?></div></div>
        <b class="mono" data-cd="<?= e($w['id']) ?>"><?= fmt_cd(walkin_remaining($w, $now)) ?></b><?= walkin_pill($w) ?>
        <div class="wbtns"><?= $buttons($w, 'desk', 'row') ?></div>
      </div>
    <?php endforeach; ?>
  </div>
  <a class="btn gh w" href="walkins.php">Close</a>
</div></div>
<?php endif; ?>

<?php if ($ctl !== ''): $w = $walk[$ctl]; ?>
<div class="dim" id="dim"><div class="modal v4">
  <div class="lab">Walk-in · <?= e($w['id']) ?></div><div class="t" style="font-size:30px"><?= e($w['name']) ?></div>
  <div class="cd" data-cd="<?= e($w['id']) ?>"><?= fmt_cd(walkin_remaining($w, $now)) ?></div>
  <div style="margin-bottom:10px"><?= walkin_pill($w) ?></div>
  <?= $buttons($w, 'ctl', 'big') ?>
  <form method="post" class="idin" style="margin-top:14px"><?= csrf_field() ?><input type="hidden" name="action" value="rename"><input type="hidden" name="id" value="<?= e($w['id']) ?>"><input type="hidden" name="from" value="ctl">
    <input name="name" value="<?= e($w['name']) ?>" maxlength="60" aria-label="Walk-in name"><button class="btn gh" style="margin:0">Rename</button></form>
  <?php if (is_admin() && ($w['status'] === 'waiting' || $w['status'] === 'done')): ?>
  <form method="post" data-ask="Delete <?= e($w['name']) ?> (<?= e($w['id']) ?>)?"><?= csrf_field() ?><input type="hidden" name="action" value="del"><input type="hidden" name="id" value="<?= e($w['id']) ?>">
    <button class="btn gh w">Delete walk-in</button></form>
  <?php endif; ?>
  <a class="btn gh w" href="walkins.php">Close</a>
</div></div>
<?php endif; ?>

<?php if ($qrShow !== ''): ?>
<div class="dim" id="dim"><div class="modal v4">
  <div class="lab"><?= e($qrs[$qrShow]['label']) ?></div><div class="t" style="font-size:30px">Walk-in QR</div>
  <div class="qr"><div data-qr="<?= e($qrShow) ?>" data-size="200"></div><div style="text-align:center;margin-top:6px"><?= e($qrShow) ?></div></div>
  <p class="m">Works exactly like the main QR. Print it or show it on a screen.</p>
  <a class="btn w" href="walkins.php">Done</a>
</div></div>
<?php endif; ?>

<script src="<?= e(vendor_url('qrcode.min.js', 'https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js')) ?>"></script>
<script nonce="<?= e(nonce()) ?>">
(function () {
  document.querySelectorAll('[data-qr]').forEach(function (el) {
    var size = parseInt(el.getAttribute('data-size') || '180', 10);
    new QRCode(el, { text: el.getAttribute('data-qr'), width: size, height: size });
  });
  var due = document.getElementById('due'), tend = document.getElementById('tend'), chg = document.getElementById('chg');
  if (due !== null && tend !== null && chg !== null && due.getAttribute('data-due') !== null) {
    var calc = function () {
      var got = parseInt(tend.value, 10);
      if (isNaN(got)) { got = 0; }
      chg.textContent = '₱' + Math.max(0, got - parseInt(due.getAttribute('data-due'), 10)).toLocaleString('en-US');
    };
    tend.addEventListener('input', calc);
    calc();
  }
  var dim = document.getElementById('dim');
  if (dim !== null) {
    dim.addEventListener('click', function (e) { if (e.target === dim) { location.href = 'walkins.php'; } });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape') { location.href = 'walkins.php'; } });
  }
})();
</script>
<?php page_end();
