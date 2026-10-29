<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

/**
 * App payments: membership payments the member made in the app (online, GCash / Maya).
 * The phone normally confirms them by itself (api_confirm.php); staff Confirm / Reject here is the fallback.
 * Old QR receipts (no "method") are NOT listed here: they stay on requests.php.
 */
$back = static function (string $f): string {
    return 'apppayments.php?f=' . urlencode($f);
};
$filters = ['pending', 'paid', 'rejected', 'all'];

/* ---------------- actions ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)pick($_POST, 'action', '');
    $code = strtoupper(trim((string)pick($_POST, 'code', '')));
    $pf = (string)pick($_POST, 'f', 'pending');
    if (in_array($pf, $filters, true) === false) {
        $pf = 'pending';
    }
    if (valid_pass_code($code, 'FSR') === false) {
        flash('That payment code is not valid.', 'err');
        redirect($back($pf));
    }

    if ($act === 'confirm') {
        $res = app_payment_confirm($code);
        flash($res['message'], $res['ok'] ? 'ok' : 'err');
        redirect($back($pf));
    }

    if ($act === 'reject') {
        $reason = clean_text((string)pick($_POST, 'reason', ''), 120);
        if ($reason === '') {
            flash('Give a reason for rejecting.', 'err');
            redirect('apppayments.php?rj=' . urlencode($code) . '&f=' . urlencode($pf));
        }
        $res = app_payment_reject($code, $reason);
        flash($res['message'], $res['ok'] ? 'ok' : 'err');
        redirect($back($pf));
    }
    redirect($back($pf));
}

/* ---------------- data (members and rates are loaded ONCE, not per row) ---------------- */
$f = (string)pick($_GET, 'f', 'pending');
if (in_array($f, $filters, true) === false) {
    $f = 'pending';
}
$gym = gym_rates();
$byDoc = [];
foreach (members() as $mm) {
    $byDoc[$mm['doc']] = $mm;
}
$all = [];
foreach (fetch('requests') as $rcode => $raw) {
    if (is_array($raw) === false || valid_pass_code((string)$rcode, 'FSR') === false) {
        continue;
    }
    $q = app_request_parse((string)$rcode, $raw);
    if (app_is_payment($q) === true) {
        $all[(string)$rcode] = $q;
    }
}
uasort($all, static function (array $a, array $b): int {
    return [$b['created'], $b['code']] <=> [$a['created'], $a['code']];     // newest first
});
$count = ['pending' => 0, 'paid' => 0, 'rejected' => 0, 'all' => count($all)];
$list = [];
foreach ($all as $c => $q) {
    $key = $q['status'] === 'paid' ? 'paid' : ($q['status'] === 'cancelled' ? 'rejected' : 'pending');
    $count[$key]++;
    if ($f === 'all' || $f === $key) {
        $list[$c] = $q;
    }
}

$rj = strtoupper(trim((string)pick($_GET, 'rj', '')));
if ($rj !== '' && !(isset($all[$rj]) && $all[$rj]['status'] === 'pending')) {
    $rj = '';
}

$chip = static function (string $key, string $label) use ($f, $count): string {
    return '<a class="' . ($f === $key ? 'chip on' : 'chip') . '" href="apppayments.php?f=' . $key . '">' . e($label) . ' (' . $count[$key] . ')</a>';
};

page_start('App payments', 'apppay');
?>
<div class="top"><div><h1>App <em>payments</em></h1>
  <p class="sub">Membership payments made in the app (GCash / Maya). The app confirms test payments by itself; confirm or reject here if one is still waiting. The amount always comes from the Rates page.</p></div></div>

<div class="chips"><?= $chip('pending', 'Pending') ?><?= $chip('paid', 'Paid') ?><?= $chip('rejected', 'Rejected') ?><?= $chip('all', 'All') ?></div>

<div class="card tw"><table>
  <thead><tr><th>Request</th><th>Member</th><th>Plan</th><th>Amount</th><th>Paid through</th><th>Status</th><th></th></tr></thead>
  <tbody>
  <?php if (count($list) === 0): ?><tr><td colspan="7" class="m">No app payments here.</td></tr><?php endif; ?>
  <?php foreach ($list as $q):
      $m = $byDoc[$q['uid']] ?? null;
      $rate = app_pay_rate($q, $gym);
      $price = $rate !== null ? (int)$rate['price'] : null;
      $name = $m !== null ? trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')) : '';
      $warn = [];
      if ($q['status'] === 'pending') {
          if ($m === null) {
              $warn[] = 'Member account not found.';
          } elseif (($m['status'] ?? 'active') !== 'active') {
              $warn[] = 'Member account is inactive.';
          }
          if ($rate === null) {
              $warn[] = 'Plan "' . ($q['plan'] !== '' ? $q['plan'] : 'none') . '" is not a Gym rate.';
          } elseif ($q['amountShown'] > 0 && $q['amountShown'] !== $price) {
              $warn[] = 'The app showed ' . peso($q['amountShown']) . ', the Rates price is now ' . peso($price) . '.';
          }
      }
  ?>
    <tr>
      <td><b class="mono"><?= e($q['code']) ?></b><div class="m"><?= $q['created'] > 0 ? e(date('M j · g:i A', $q['created'])) : '—' ?></div></td>
      <td><?php if ($m !== null): ?><b><?= e($name !== '' ? $name : 'Member') ?></b><div class="m mono"><?= e($m['id']) ?></div>
          <?php else: ?><b>Unknown member</b><div class="m mono"><?= e($q['uid']) ?></div><?php endif; ?></td>
      <td><?= e($rate !== null ? $rate['name'] : $q['plan']) ?></td>
      <td><b><?= $price !== null ? peso($price) : '—' ?></b></td>
      <td><?= e($q['channel'] !== '' ? $q['channel'] : '—') ?><?= $q['mock'] === 1 ? ' <span class="pill gr">TEST</span>' : '' ?><div class="m mono"><?= e($q['ref']) ?></div></td>
      <td>
        <?php if ($q['status'] === 'paid'): ?><span class="pill ok">Paid</span>
        <?php elseif ($q['status'] === 'cancelled'): ?><span class="pill bad">Rejected</span><?php if ($q['cancelReason'] !== ''): ?><div class="m"><?= e($q['cancelReason']) ?></div><?php endif; ?>
        <?php else: ?><span class="pill">Pending</span><?php endif; ?>
        <?php foreach ($warn as $w): ?><div class="msg bad" style="font-size:12.5px"><?= e($w) ?></div><?php endforeach; ?>
      </td>
      <td style="text-align:right;white-space:nowrap">
        <?php if ($q['status'] === 'pending'): ?>
          <form method="post" class="inline" data-ask="Confirm <?= e($price !== null ? peso($price) : 'this payment') ?> from <?= e($name !== '' ? $name : 'this member') ?>? The membership starts now."><?= csrf_field() ?><input type="hidden" name="action" value="confirm"><input type="hidden" name="code" value="<?= e($q['code']) ?>"><input type="hidden" name="f" value="<?= e($f) ?>"><button class="btn sm">Confirm</button></form>
          <a class="btn gh sm" href="apppayments.php?rj=<?= urlencode($q['code']) ?>&f=<?= e($f) ?>">Reject</a>
        <?php elseif ($q['status'] === 'paid' && $q['paymentId'] !== ''): ?>
          <a class="btn gh sm" href="payments.php?rc=<?= urlencode($q['paymentId']) ?>&f=all">Receipt</a>
        <?php endif; ?>
      </td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>

<?php if ($rj !== ''): $q = $all[$rj]; $m = $byDoc[$q['uid']] ?? null; ?>
<div class="dim" id="dim"><div class="modal v4" style="text-align:left">
  <div class="lab"><?= e($q['code']) ?></div><div class="t" style="font-size:26px">Reject payment</div>
  <p class="m"><?= e($m !== null ? trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')) : 'Unknown member') ?> · <?= e($q['plan']) ?> · <?= e($q['channel']) ?> <?= e($q['ref']) ?>. No payment is recorded and the member is told why. They can try again in the app.</p>
  <form method="post"><?= csrf_field() ?><input type="hidden" name="action" value="reject"><input type="hidden" name="code" value="<?= e($q['code']) ?>"><input type="hidden" name="f" value="<?= e($f) ?>">
    <label for="rj_reason">Reason</label><input id="rj_reason" name="reason" maxlength="120" required autofocus>
    <div class="two" style="margin-top:14px"><a class="btn gh" href="<?= e($back($f)) ?>">Cancel</a><button class="btn red" style="margin:0">Reject it</button></div>
  </form>
</div></div>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var dim = document.getElementById('dim');
  var home = <?= json_encode($back($f)) ?>;
  dim.addEventListener('click', function (e) { if (e.target === dim) { location.href = home; } });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') { location.href = home; } });
})();
</script>
<?php endif; ?>
<?php page_end();
