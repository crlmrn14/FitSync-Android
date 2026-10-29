<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

/**
 * Member WITH the app: the member starts in the app and shows an unpaid QR receipt (FSR-XXXXXXXX).
 * Staff scan it on Check-ins, this window opens, staff take cash or online payment, and the member is
 * checked in automatically. (Checking out is the member's choice; the gym closes everyone at closing time.)
 */
$code = strtoupper(trim((string)pick($_GET, 'code', (string)pick($_POST, 'code', ''))));
$q = request_load($code);
if ($q === null) {
    flash('That app receipt was not found. Ask the member to open it again in the app.', 'err');
    redirect('checkins.php');
}

$m = request_member($q);
$rate = request_rate($q);
$now = time();
$problem = '';
if ($q['status'] === 'paid') {
    $problem = 'This receipt was already paid.';
} elseif ($q['status'] === 'cancelled') {
    $problem = 'This receipt was cancelled.';
} elseif ($q['created'] > 0 && ($now - $q['created']) > 86400) {
    $problem = 'This receipt is more than a day old. Ask the member to create a new one in the app.';
} elseif ($m === null) {
    $problem = 'No member account matches this receipt.';
} elseif (($m['status'] ?? 'active') !== 'active') {
    $problem = 'This member\'s account is inactive. Reactivate it under Members first.';
} elseif ($rate === null) {
    $problem = 'The plan on this receipt (' . ($q['plan'] !== '' ? $q['plan'] : 'none') . ') is not on the Rates page.';
}

$amount = $rate !== null ? (int)$rate['price'] : 0;
$prevExp = ($m !== null && !empty($m['exp'])) ? (string)$m['exp'] : today();
$newExp = '';
if ($rate !== null) {
    $base = max(strtotime($prevExp), strtotime(today()));
    $newExp = date('Y-m-d', strtotime('+' . (int)$rate['days'] . ' days', $base));
}

/* ---------------- actions ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)pick($_POST, 'action', 'pay');

    if ($act === 'cancel') {
        if ($q['status'] === 'pending') {
            db()->getReference('requests/' . $code)->update(['status' => 'cancelled', 'cancelledAt' => $now * 1000]);
            flash('Receipt cancelled.');
        }
        redirect('checkins.php');
    }

    if ($problem !== '') {
        flash($problem, 'err');
        redirect('requests.php?code=' . urlencode($code));
    }

    [$pay, $err] = payment_from_post($amount);
    if ($pay === null) {
        flash($err, 'err');
        redirect('requests.php?code=' . urlencode($code));
    }

    // one payment at a time, and a receipt can only be paid once
    $done = with_scan_lock(function () use ($code, $m, $rate, $amount, $prevExp, $newExp, $pay, $now) {
        $fresh = request_load($code);
        if ($fresh === null || $fresh['status'] !== 'pending') {
            return ['', 'This receipt was already paid or cancelled.'];
        }
        $payId = payment_record($pay + [
            'item' => $rate['name'], 'cat' => 'Gym', 'rate_id' => (string)$rate['id'], 'amount' => $amount,
            'mid' => $m['id'], 'payer' => trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')),
            'prev_exp' => $prevExp, 'new_exp' => $newExp, 'prev_type' => (string)pick($m, 'type', ''),
        ]);
        db()->getReference('requests/' . $code)->update([
            'status' => 'paid', 'paidAt' => $now * 1000, 'amount' => $amount, 'paymentId' => $payId,
            'newExp' => $newExp, 'checkedIn' => false,
        ]);
        return [$payId, ''];
    });
    [$payId, $lockErr] = $done;
    if ($payId === '') {
        flash($lockErr, 'err');
        redirect('checkins.php');
    }

    $extra = '';
    $failed = false;
    try {
        member_plan_set($m['id'], $rate['name'], $newExp);
        notify_member($m['id'], 'Payment received', 'We received ' . peso($amount) . ' for ' . $rate['name'] . '. Your membership is active until ' . fmt_date($newExp) . '.');
        [$cok, $cmsg] = member_try_checkin($m['id']);          // paid -> checked in automatically
        if ($cok) {
            db()->getReference('requests/' . $code . '/checkedIn')->set(true);
            $extra = (strpos($cmsg, 'already inside') !== false) ? ' Already inside.' : ' Checked in.';
        } else {
            $failed = true;
            $extra = ' Not checked in: ' . $cmsg;
        }
    } catch (Throwable $t) {
        error_log('[FitSync] receipt follow-up failed: ' . $t->getMessage());
        $failed = true;
        $extra = ' The payment is saved, but updating the member failed: ' . $t->getMessage();
    }
    flash('Paid ' . peso($amount) . ' · membership active until ' . fmt_date($newExp) . '.' . $extra, $failed ? 'err' : 'ok');
    redirect('payments.php?rc=' . urlencode($payId) . '&f=all');
}

$name = $m !== null ? trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')) : 'Unknown member';

page_start('App receipt', 'checkins');
?>
<div class="top"><div><h1>App <em>receipt</em></h1>
  <p class="sub">A member asked to pay in the app. Collect the payment here and they are checked in.</p></div>
  <a class="btn gh" href="checkins.php">Back to check-ins</a></div>

<div class="dim" id="dim"><div class="modal v4" style="width:min(460px,100%);text-align:left">
  <div class="lab">Unpaid receipt · <?= e($code) ?></div>
  <div class="t" style="font-size:30px"><?= e($name) ?></div>
  <p class="m mono"><?= e($m !== null ? $m['id'] : '') ?></p>

  <?php if ($problem !== ''): ?>
    <p class="msg bad"><?= e($problem) ?></p>
    <a class="btn w" href="checkins.php">Back to check-ins</a>
  <?php else: ?>
    <div class="kv"><div class="m">Plan</div><b><?= e($rate['name']) ?></b> · <?= e($rate['desc']) ?></div>
    <div class="kv"><div class="m">Amount due</div><b style="font-size:22px"><?= peso($amount) ?></b></div>
    <div class="kv"><div class="m">Membership until</div><?= !empty($m['exp']) ? e(fmt_date($m['exp'])) . ' → ' : 'No plan yet → ' ?><b><?= e(fmt_date($newExp)) ?></b></div>
    <form method="post" autocomplete="off"><?= csrf_field() ?><input type="hidden" name="action" value="pay"><input type="hidden" name="code" value="<?= e($code) ?>">
      <?= payment_fields_html($amount) ?>
      <button class="btn w" style="margin-top:14px">Collect <?= peso($amount) ?> &amp; check in</button>
    </form>
    <form method="post" class="inline" data-ask="Cancel this receipt? The member will need to create a new one."><?= csrf_field() ?><input type="hidden" name="action" value="cancel"><input type="hidden" name="code" value="<?= e($code) ?>">
      <button class="btn gh w" style="margin-top:8px;color:var(--bad)">Cancel receipt</button></form>
    <a class="btn gh w" href="checkins.php" style="margin-top:8px">Close</a>
  <?php endif; ?>
</div></div>
<?php if ($problem === ''): ?><script nonce="<?= e(nonce()) ?>"><?= payment_fields_js() ?></script><?php endif; ?>
<?php page_end();
