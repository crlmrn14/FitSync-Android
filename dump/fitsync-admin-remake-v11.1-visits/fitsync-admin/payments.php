<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

/* ---------------- actions ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)pick($_POST, 'action', '');
    $pid = trim((string)pick($_POST, 'id', ''));

    /* ---- CREATE: collect cash for a rate (membership, coach, locker) ---- */
    if ($act === 'collect') {
        $rates = rates_all();
        $rid = trim((string)pick($_POST, 'rate', ''));
        $mid = strtoupper(trim((string)pick($_POST, 'mid', '')));
        $back = 'payments.php?new=1&rate=' . urlencode($rid) . '&mid=' . urlencode($mid);
        if (isset($rates[$rid]) === false || $rates[$rid]['cat'] === 'Walk-in') {
            flash('Choose what the customer is paying for.', 'err');
            redirect($back);
        }
        $rate = $rates[$rid];
        $amount = (int)$rate['price'];
        [$pay, $payErr] = payment_from_post($amount);       // cash, or online with a reference number
        if ($pay === null) {
            flash($payErr, 'err');
            redirect($back);
        }
        $member = null;
        if ($mid !== '') {
            $all = members();
            if (isset($all[$mid]) === false) {
                flash('Member not found.', 'err');
                redirect($back);
            }
            $member = $all[$mid];
        }
        $payer = clean_text((string)pick($_POST, 'payer', ''), 60);
        if ($member !== null) {
            $payer = trim((string)pick($member, 'fn', '') . ' ' . (string)pick($member, 'ln', ''));
        }
        if ($payer === '') {
            $payer = 'Walk-up customer';
        }
        $d = [
            'item' => $rate['name'], 'cat' => $rate['cat'], 'rate_id' => $rid, 'amount' => $amount,
            'mid' => $mid, 'payer' => $payer,
        ] + $pay;
        // a paid Gym rate for a member renews that membership
        $renew = 0;
        if ($member !== null && $rate['cat'] === 'Gym') {
            $renew = 1;
            $prevExp = (string)pick($member, 'exp', today());
            $base = max(strtotime($prevExp), strtotime(today()));
            $newExp = date('Y-m-d', strtotime('+' . (int)$rate['days'] . ' days', $base));
            $d['prev_exp'] = $prevExp;
            $d['new_exp'] = $newExp;
            $d['prev_type'] = (string)pick($member, 'type', '');
        }
        $newId = payment_record($d);
        if ($renew === 1) {
            member_plan_set($mid, $rate['name'], $newExp);   // users/{uid}: membershipType + membershipExp (what the app reads)
            notify_member($mid, 'Payment received', 'We received ' . peso($amount) . ' for ' . $rate['name'] . '. Your membership is active until ' . fmt_date($newExp) . '.');
            $inMsg = '';
            if (!empty($_POST['checkin'])) {                 // member without the app: pay at the desk, check in now
                [$cok, $cmsg] = member_try_checkin($mid);
                $inMsg = $cok ? ' ' . $cmsg : ' Not checked in: ' . $cmsg;
            }
            flash('Payment recorded — membership renewed to ' . fmt_date($newExp) . '.' . $inMsg);
        } else {
            flash('Payment recorded');
        }
        redirect('payments.php?rc=' . urlencode($newId) . '&f=all');
    }

    /* ---- UPDATE: payer name and note only (amounts never change) ---- */
    if ($act === 'edit') {
        if (valid_payment_id($pid) === 0 || db()->getReference('payments/' . $pid)->getValue() === null) {
            flash('Payment not found.', 'err');
            redirect('payments.php?f=all');
        }
        db()->getReference('payments/' . $pid)->update([
            'payer' => clean_text((string)pick($_POST, 'payer', ''), 60),
            'note' => clean_text((string)pick($_POST, 'note', ''), 120),
        ]);
        audit('payment.edit', $pid);
        flash('Payment updated');
        redirect('payments.php?f=all');
    }

    /* ---- VOID (admin): keeps the record, removes it from the totals ---- */
    if ($act === 'void') {
        require_admin();
        $all = payments_all();
        $reason = clean_text((string)pick($_POST, 'reason', ''), 120);
        if (valid_payment_id($pid) === 0 || isset($all[$pid]) === false || $all[$pid]['status'] !== 'paid') {
            flash('That payment cannot be voided.', 'err');
            redirect('payments.php?f=all');
        }
        if ($reason === '') {
            flash('Give a reason for voiding.', 'err');
            redirect('payments.php?v=' . urlencode($pid) . '&f=all');
        }
        $p = $all[$pid];
        db()->getReference('payments/' . $pid)->update([
            'status' => 'void', 'void_at' => time(), 'void_by' => (string)$_SESSION['admin'], 'void_reason' => $reason,
        ]);
        $undone = 0;
        if ($p['mid'] !== '' && (string)pick($p, 'new_exp', '') !== '') {
            $m = member_doc($p['mid']);
            if (is_array($m) === true && (string)pick($m, 'exp', '') === (string)$p['new_exp']) {
                member_plan_set($p['mid'], (string)$p['prev_type'], (string)$p['prev_exp']);
                $undone = 1;
            }
        }
        $cancelled = walkin_void_passes($pid);               // unused walk-in passes bought with this payment
        audit('payment.void', $p['no'], $reason);
        if ($undone === 1) {
            flash($p['no'] . ' voided — membership put back to ' . fmt_date((string)$p['prev_exp']));
        } else {
            flash($p['no'] . ' voided' . ($cancelled > 0 ? ' — ' . $cancelled . ' unused walk-in pass(es) cancelled' : ''));
        }
        redirect('payments.php?f=all');
    }

    /* ---- DELETE (admin): only voided payments ---- */
    if ($act === 'delete') {
        require_admin();
        $all = payments_all();
        if (valid_payment_id($pid) === 0 || isset($all[$pid]) === false || $all[$pid]['status'] !== 'void') {
            flash('Only voided payments can be deleted.', 'err');
            redirect('payments.php?f=all');
        }
        db()->getReference('payments/' . $pid)->remove();
        audit('payment.delete', $all[$pid]['no']);
        flash($all[$pid]['no'] . ' deleted');
        redirect('payments.php?f=void');
    }
    redirect('payments.php');
}

/* ---------------- data ---------------- */
$all = payments_all();
$f = (string)pick($_GET, 'f', 'today');
if ($f !== 'today' && $f !== 'month' && $f !== 'all' && $f !== 'void') {
    $f = 'today';
}
$todayStr = today();
$monthStr = date('Y-m');
$sumToday = 0;
$cntToday = 0;
$sumMonth = 0;
$cntVoid = 0;
$list = [];
foreach ($all as $id => $p) {
    $day = date('Y-m-d', $p['at']);
    if ($p['status'] === 'paid') {
        if ($day === $todayStr) {
            $sumToday = $sumToday + $p['amount'];
            $cntToday++;
        }
        if (substr($day, 0, 7) === $monthStr) {
            $sumMonth = $sumMonth + $p['amount'];
        }
    } else {
        $cntVoid++;
    }
    $show = 0;
    if ($f === 'all') {
        $show = 1;
    } elseif ($f === 'today' && $day === $todayStr) {
        $show = 1;
    } elseif ($f === 'month' && substr($day, 0, 7) === $monthStr) {
        $show = 1;
    } elseif ($f === 'void' && $p['status'] === 'void') {
        $show = 1;
    }
    if ($show === 1) {
        $list[$id] = $p;
    }
}

// pop-ups: new / receipt / edit / void
$pick = function (string $key) use ($all): string {
    $v = trim((string)pick($_GET, $key, ''));
    if (valid_payment_id($v) === 1 && isset($all[$v]) === true) {
        return $v;
    }
    return '';
};
$rc = $pick('rc');
$ed = $pick('e');
$vd = $pick('v');
$showNew = 0;
if ((string)pick($_GET, 'new', '') === '1' && $rc === '' && $ed === '' && $vd === '') {
    $showNew = 1;
}
$rates = rates_all();
$members = members();
$preRate = (string)pick($_GET, 'rate', '');
$preMid = strtoupper(trim((string)pick($_GET, 'mid', '')));

$chip = function (string $key, string $label) use ($f): string {
    $cls = ($f === $key) ? 'chip on' : 'chip';
    return '<a class="' . $cls . '" href="payments.php?f=' . $key . '">' . $label . '</a>';
};

page_start('Payments', 'payments');
?>
<div class="top"><div><h1>Pay<em>ments</em></h1>
  <p class="sub">Cash and online payments received at the front desk. Amounts come from the Rates page.</p></div>
  <a class="btn" href="payments.php?new=1">+ New payment</a></div>

<div class="g g4">
  <div class="card stat hot"><div class="lab">Collected today</div><div class="big"><?= peso($sumToday) ?></div></div>
  <div class="card stat"><div class="lab">Payments today</div><div class="big"><?= $cntToday ?></div></div>
  <div class="card stat"><div class="lab">Collected this month</div><div class="big"><?= peso($sumMonth) ?></div></div>
  <div class="card stat warn"><div class="lab">Voided</div><div class="big"><?= $cntVoid ?></div></div>
</div>

<div class="chips"><?= $chip('today', 'Today') ?><?= $chip('month', 'This month') ?><?= $chip('all', 'All') ?><?= $chip('void', 'Voided') ?></div>

<div class="card tw"><table>
  <thead><tr><th>Receipt</th><th>Paid by</th><th>For</th><th>Amount</th><th>Status</th><th></th></tr></thead>
  <tbody>
  <?php if (count($list) === 0): ?><tr><td colspan="6" class="m">No payments here yet.</td></tr><?php endif; ?>
  <?php foreach ($list as $p): ?>
    <tr>
      <td><b class="mono"><?= e($p['no']) ?></b><div class="m"><?= e(date('M j · g:i A', $p['at'])) ?></div></td>
      <td><b><?= e($p['payer']) ?></b><div class="m mono"><?= e($p['mid'] !== '' ? $p['mid'] : $p['wid']) ?></div></td>
      <td><?= e($p['cat']) ?> · <?= e($p['item']) ?></td>
      <td><b><?= peso($p['amount']) ?></b><div class="m"><?= $p['method'] === 'Online' ? 'Online' . ($p['channel'] !== '' ? ' · ' . e($p['channel']) : '') : 'Cash' ?><?= $p['mock'] === 1 ? ' <span class="pill gr">TEST</span>' : '' ?></div></td>
      <td><?= $p['status'] === 'void' ? '<span class="pill gr">Void</span>' : '<span class="pill ok">Paid</span>' ?></td>
      <td style="text-align:right;white-space:nowrap">
        <a class="btn gh sm" href="payments.php?rc=<?= urlencode($p['id']) ?>&f=<?= e($f) ?>">Receipt</a>
        <a class="btn gh sm" href="payments.php?e=<?= urlencode($p['id']) ?>&f=<?= e($f) ?>">Edit</a>
        <?php if (is_admin() && $p['status'] === 'paid'): ?>
          <a class="btn gh sm" href="payments.php?v=<?= urlencode($p['id']) ?>&f=<?= e($f) ?>">Void</a>
        <?php endif; ?>
        <?php if (is_admin() && $p['status'] === 'void'): ?>
          <form method="post" class="inline" data-ask="Delete <?= e($p['no']) ?> for good?"><?= csrf_field() ?><input type="hidden" name="action" value="delete"><input type="hidden" name="id" value="<?= e($p['id']) ?>"><button class="btn gh sm">Delete</button></form>
        <?php endif; ?>
      </td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>

<?php if ($showNew === 1): ?>
<div class="dim" id="dim"><div class="modal v4" style="text-align:left">
  <div class="lab">Payment</div><div class="t" style="font-size:30px">New payment</div>
  <form method="post" id="payform"><?= csrf_field() ?><input type="hidden" name="action" value="collect">
    <label for="p_rate">Paying for</label>
    <select id="p_rate" name="rate" required>
      <?php foreach (['Gym', 'Coach', 'Locker'] as $cat): ?>
        <optgroup label="<?= e($cat) ?>">
        <?php foreach ($rates as $r): if ($r['cat'] !== $cat) { continue; } ?>
          <option value="<?= e($r['id']) ?>" data-price="<?= (int)$r['price'] ?>"<?= $r['id'] === $preRate ? ' selected' : '' ?>><?= e($r['name']) ?> · <?= peso($r['price']) ?></option>
        <?php endforeach; ?>
        </optgroup>
      <?php endforeach; ?>
    </select>
    <label for="p_mid">Member (optional — a paid gym rate renews their membership)</label>
    <select id="p_mid" name="mid"><option value="">— Not a member / none —</option>
      <?php foreach ($members as $m): ?>
        <option value="<?= e($m['id']) ?>"<?= $m['id'] === $preMid ? ' selected' : '' ?>><?= e(trim((string)pick($m, 'fn', '') . ' ' . (string)pick($m, 'ln', ''))) ?> · <?= e($m['id']) ?></option>
      <?php endforeach; ?>
    </select>
    <label for="p_payer">Name on receipt (if not a member)</label>
    <input id="p_payer" name="payer" maxlength="60" autocomplete="off">
    <div style="text-align:center">
      <div class="m" style="margin-top:14px">Amount due</div><div class="cd" id="due" style="font-size:54px">₱0</div>
    </div>
    <?= payment_fields_html(0) ?>
    <label style="display:flex;gap:8px;align-items:center;margin-top:14px"><input type="checkbox" name="checkin" value="1" checked style="width:auto"> Check the member in after paying (gym plans only)</label>
    <div class="two" style="margin-top:14px"><a class="btn gh" href="payments.php">Cancel</a><button class="btn" style="margin:0">Record payment</button></div>
  </form>
</div></div>
<?php endif; ?>

<?php if ($rc !== ''): ?>
<div class="dim" id="dim"><div class="modal v4" style="text-align:left">
  <?= payment_receipt_html($all[$rc]) ?>
  <div class="two" style="margin-top:14px"><button type="button" class="btn gh" data-print>Print</button><a class="btn" href="payments.php?f=<?= e($f) ?>" style="margin:0">Done</a></div>
</div></div>
<?php endif; ?>

<?php if ($ed !== ''): $p = $all[$ed]; ?>
<div class="dim" id="dim"><div class="modal v4" style="text-align:left">
  <div class="lab"><?= e($p['no']) ?></div><div class="t" style="font-size:26px">Edit payment</div>
  <p class="m"><?= e($p['cat']) ?> · <?= e($p['item']) ?> · <?= peso($p['amount']) ?> (the amount cannot be changed — void it and record a new one)</p>
  <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="edit"><input type="hidden" name="id" value="<?= e($p['id']) ?>">
    <label for="e_payer">Name on receipt</label><input id="e_payer" name="payer" maxlength="60" value="<?= e($p['payer']) ?>">
    <label for="e_note">Note</label><input id="e_note" name="note" maxlength="120" value="<?= e($p['note']) ?>">
    <div class="two" style="margin-top:14px"><a class="btn gh" href="payments.php?f=<?= e($f) ?>">Cancel</a><button class="btn" style="margin:0">Save</button></div>
  </form>
</div></div>
<?php endif; ?>

<?php if ($vd !== '' && is_admin()): $p = $all[$vd]; ?>
<div class="dim" id="dim"><div class="modal v4" style="text-align:left">
  <div class="lab"><?= e($p['no']) ?></div><div class="t" style="font-size:26px">Void payment</div>
  <p class="m"><?= e($p['payer']) ?> · <?= e($p['cat']) ?> · <?= e($p['item']) ?> · <?= peso($p['amount']) ?>. The record stays, but it no longer counts in the totals. A renewed membership goes back to its old date if nothing else changed it.</p>
  <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="void"><input type="hidden" name="id" value="<?= e($p['id']) ?>">
    <label for="v_reason">Reason</label><input id="v_reason" name="reason" maxlength="120" required autofocus>
    <div class="two" style="margin-top:14px"><a class="btn gh" href="payments.php?f=<?= e($f) ?>">Cancel</a><button class="btn red" style="margin:0">Void it</button></div>
  </form>
</div></div>
<?php endif; ?>

<script nonce="<?= e(nonce()) ?>">
<?php if ($showNew === 1): ?><?= payment_fields_js() ?><?php endif; ?>
(function () {
  var dim = document.getElementById('dim');
  if (dim !== null) {
    dim.addEventListener('click', function (e) { if (e.target === dim) { location.href = 'payments.php'; } });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape') { location.href = 'payments.php'; } });
  }
  var rate = document.getElementById('p_rate');
  if (rate === null) { return; }
  var due = document.getElementById('due'), tend = document.getElementById('pf_tend');
  var money = function (n) { return '₱' + n.toLocaleString('en-US'); };
  var calc = function () {
    var price = parseInt(rate.options[rate.selectedIndex].getAttribute('data-price'), 10);
    due.textContent = money(price);
    if (window.pfSetAmount) { window.pfSetAmount(price); }
    return price;
  };
  rate.addEventListener('change', function () {
    var price = calc();
    tend.value = price;
    tend.dispatchEvent(new Event('input'));
  });
  var first = calc();
  tend.value = first;
  tend.dispatchEvent(new Event('input'));
})();
</script>
<?php page_end();
