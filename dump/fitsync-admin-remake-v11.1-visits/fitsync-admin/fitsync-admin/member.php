<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$id = strtoupper(trim((string)($_GET['id'] ?? '')));
$isNew = ($id === '');
$m = null;
if (!$isNew) {
    if (!valid_member_id($id)) {           // blocks path tricks like ../ before touching Firebase
        flash('Member not found.', 'err');
        redirect('members.php');
    }
    $m = db()->getReference('members/' . $id)->getValue();
    if (!is_array($m)) {
        flash('Member not found.', 'err');
        redirect('members.php');
    }
    $m['id'] = $id;
}

// Membership plans = the Gym rates (Rates page). A member's older plan name stays selectable so saving never breaks.
$planNames = plan_names();
$curType = '';
if ($m !== null && isset($m['type']) === true) {
    $curType = (string)$m['type'];
}
if ($curType !== '' && in_array($curType, $planNames, true) === false) {
    $planNames[] = $curType;
}

// ---- actions ----
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = $_POST['action'] ?? 'save';

    if ($act === 'delete' && !$isNew) {
        require_admin();
        db()->getReference('members/' . $id)->remove();
        db()->getReference('notifications/' . $id)->remove();
        audit('member.delete', $id, ($m['fn'] ?? '') . ' ' . ($m['ln'] ?? ''));
        flash('Member removed');
        redirect('members.php');
    }

    if ($act === 'extend' && !$isNew) {
        $base = max(strtotime($m['exp'] ?? today()), strtotime(today()));
        $planLen = plan_days($curType);
        $new = date('Y-m-d', strtotime('+' . $planLen . ' days', $base));
        db()->getReference('members/' . $id . '/exp')->set($new);
        audit('member.extend', $id, $new);
        flash('Extended to ' . fmt_date($new));
        redirect('member.php?id=' . urlencode($id));
    }

    // save (add / edit) - whitelist + validate every field server-side
    $limits = ['fn' => 60, 'ln' => 60, 'email' => 160, 'phone' => 30, 'bd' => 10, 'type' => 40, 'exp' => 10,
               'region' => 60, 'city' => 80, 'brgy' => 80];
    $v = [];
    foreach ($limits as $k => $max) {
        $v[$k] = clean_text((string)($_POST[$k] ?? ''), $max);
    }
    $err = '';
    if ($v['fn'] === '' || $v['ln'] === '' || $v['email'] === '' || $v['exp'] === '') {
        $err = 'Enter a first name, last name, email and expiration date.';
    } elseif (!filter_var($v['email'], FILTER_VALIDATE_EMAIL)) {
        $err = 'That email address does not look right.';
    } elseif ($v['phone'] !== '' && !preg_match('/^[0-9+\-\s().]{7,30}$/', $v['phone'])) {
        $err = 'Phone number can only contain digits, spaces, + - ( ).';
    } elseif (!in_array($v['type'], $planNames, true)) {
        $err = 'Choose a membership type from the list.';
    } elseif (!valid_date($v['exp'])) {
        $err = 'Enter a valid expiration date.';
    } elseif ($v['bd'] !== '' && (!valid_date($v['bd']) || $v['bd'] > today())) {
        $err = 'Enter a valid birthdate (not in the future).';
    }

    if ($err) {
        flash($err, 'err');
        $m = array_merge($m ?? ['id' => ''], $v);
    } elseif ($isNew) {
        $newId = next_member_id(members());
        $v['inside'] = false;
        $v['created'] = date('c');
        $v['created_by'] = $_SESSION['admin'];
        db()->getReference('members/' . $newId)->set($v);
        notify_member($newId, 'Welcome to FitSync', 'Your account has been successfully created.');
        db()->getReference('notices')->push([
            'type' => 'Welcome to FitSync', 'body' => 'Your account has been successfully created.',
            'to' => $v['fn'] . ' ' . $v['ln'], 'count' => 1, 'at' => time(),
        ]);
        audit('member.create', $newId, $v['fn'] . ' ' . $v['ln']);
        flash('Member added · ' . $newId);
        redirect('member.php?id=' . urlencode($newId));
    } else {
        db()->getReference('members/' . $id)->update($v);
        audit('member.update', $id);
        flash('Member saved');
        redirect('member.php?id=' . urlencode($id));
    }
}

$f = array_merge(['id' => '', 'fn' => '', 'ln' => '', 'email' => '', 'phone' => '', 'bd' => '', 'type' => $planNames[0],
    'exp' => date('Y-m-d', strtotime('+' . plan_days($planNames[0]) . ' days')), 'region' => 'NCR', 'city' => '', 'brgy' => ''], $m ?? []);

$field = function (string $k, string $label, string $type = 'text') use ($f) {
    $max = in_array($k, ['bd', 'exp'], true) ? '' : ' maxlength="160"';
    return '<div><label for="f_' . $k . '">' . $label . '</label><input id="f_' . $k . '" name="' . $k . '" type="' . $type . '"' . $max . ' value="' . e($f[$k] ?? '') . '"></div>';
};

$field = function (string $k, string $label, string $type = 'text') use ($f) {
    $max = in_array($k, ['bd', 'exp'], true) ? '' : ' maxlength="160"';
    return '<div><label for="f_' . $k . '">' . $label . '</label><input id="f_' . $k . '" name="' . $k . '" type="' . $type . '"' . $max . ' value="' . e($f[$k] ?? '') . '"></div>';
};

page_start($isNew ? 'Add member' : 'Member', 'members');
?>
<a class="back" href="members.php">← Back to members</a>
<div class="top"><div>
  <h1><?= $isNew ? 'Add <em>member</em>' : full_name($f) ?></h1>
  <p class="sub"><?= $isNew ? 'The ID and QR code are created when you save.' : e($id) ?></p></div>
  <?php if (!$isNew): ?><div><?= member_status_pill($f) ?></div><?php endif; ?>
</div>

<div class="g g2">
  <form class="card" method="post" autocomplete="off">
    <?= csrf_field() ?><input type="hidden" name="action" value="save">
    <div class="t"><?= $isNew ? 'Member details' : 'Edit details' ?></div>
    <div class="fg">
      <?= $field('fn', 'First name') ?><?= $field('ln', 'Last name') ?>
      <?= $field('email', 'Email', 'email') ?><?= $field('phone', 'Phone number') ?>
      <?= $field('bd', 'Birthdate', 'date') ?>
      <div><label for="f_type">Membership plan</label><select id="f_type" name="type">
        <?php foreach ($planNames as $p): ?><option value="<?= e($p) ?>" data-days="<?= plan_days($p) ?>"<?= $p === ($f['type'] ?? '') ? ' selected' : '' ?>><?= e($p) ?><?= plan_price($p) > 0 ? ' · ' . peso(plan_price($p)) : '' ?></option><?php endforeach; ?>
      </select></div>
      <?= $field('exp', 'Membership expires', 'date') ?><?= $field('region', 'Region') ?>
      <?= $field('city', 'City') ?><?= $field('brgy', 'Barangay') ?>
    </div>
    <div class="acts"><a class="btn gh" href="members.php">Cancel</a><button class="btn"><?= $isNew ? 'Save member' : 'Save changes' ?></button></div>
  </form>

  <?php if ($isNew): ?>
  <div class="card" style="text-align:center"><p class="m">Save the member to get their QR code for check-in.</p></div>
  <?php else: ?>
  <div class="card" style="text-align:center">
    <div class="t">Member QR</div>
    <p class="m">Scan at the Check-ins page.</p>
    <div class="qr"><div id="qr"></div><div style="text-align:center;margin-top:6px"><?= e($id) ?></div></div>
    <div style="text-align:left">
      <div class="kv"><div class="m">Membership</div><?= e($f['type']) ?> · expires <?= fmt_date($f['exp']) ?></div>
      <div class="kv"><div class="m">Address</div><?= e(trim(($f['brgy'] ?? '') . ', ' . ($f['city'] ?? '') . ', ' . ($f['region'] ?? ''), ' ,')) ?></div>
    </div>
    <div class="acts" style="justify-content:center">
      <?php if (is_admin()): ?>
      <form method="post" class="inline" data-confirm="Remove <?= e($f['fn'] . ' ' . $f['ln']) ?>? This cannot be undone.">
        <?= csrf_field() ?><input type="hidden" name="action" value="delete"><button class="btn gh sm" style="color:var(--bad)">Remove</button></form>
      <?php endif; ?>
      <form method="post" class="inline">
        <?= csrf_field() ?><input type="hidden" name="action" value="extend"><button class="btn sm gh">Extend <?= plan_days((string)($f['type'] ?? '')) ?> days (free)</button></form>
        <?php $planRate = ''; foreach (gym_rates() as $gr) { if ($gr['name'] === (string)($f['type'] ?? '')) { $planRate = $gr['id']; } } ?>
        <a class="btn sm" href="payments.php?new=1&amp;mid=<?= urlencode($id) ?>&amp;rate=<?= urlencode($planRate) ?>">Collect payment</a>
    </div>
  </div>
  <?php endif; ?>
</div>

<?php if ($isNew): ?>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var plan = document.getElementById('f_type'), exp = document.getElementById('f_exp');
  plan.addEventListener('change', function () {
    var days = parseInt(plan.options[plan.selectedIndex].getAttribute('data-days'), 10);
    var d = new Date();
    d.setDate(d.getDate() + days);
    exp.value = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  });
})();
</script>
<?php endif; ?>
<?php if (!$isNew): ?>
<script src="<?= e(vendor_url('qrcode.min.js', 'https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js')) ?>"></script>
<script nonce="<?= e(nonce()) ?>">new QRCode(document.getElementById('qr'), {text: <?= json_encode($id) ?>, width: 180, height: 180});</script>
<?php endif; ?>
<?php page_end();
