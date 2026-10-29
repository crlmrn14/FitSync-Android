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
    $m = member_doc($id);                  // read from the app's "users" collection
    if (!is_array($m)) {
        flash('Member not found.', 'err');
        redirect('members.php');
    }
}

// Membership plans = the Gym rates (Rates page). A member's older plan name stays selectable so saving never breaks.
$planNames = plan_names();
$curType = ($m !== null && isset($m['type'])) ? (string)$m['type'] : '';
if ($curType !== '' && !in_array($curType, $planNames, true)) {
    $planNames[] = $curType;
}

// ---- actions ----
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = $_POST['action'] ?? 'save';

    // Members who registered in the app also have a login in Firebase Authentication,
    // so they are deactivated, not deleted. Only members added at the desk can be removed.
    if ($act === 'delete' && !$isNew) {
        require_admin();
        if (($m['source'] ?? 'app') !== 'admin') {
            flash('App members cannot be deleted here. Use Deactivate, or delete the login under Accounts.', 'err');
            redirect('member.php?id=' . urlencode($id));
        }
        db()->getReference('users/' . $m['doc'])->remove();
        db()->getReference('notifications/' . $id)->remove();
        occupancy_sync();
        audit('member.delete', $id, ($m['fn'] ?? '') . ' ' . ($m['ln'] ?? ''));
        flash('Member removed');
        redirect('members.php');
    }

    if ($act === 'status' && !$isNew) {
        require_admin();
        $new = (($m['status'] ?? 'active') === 'active') ? 'inactive' : 'active';
        db()->getReference('users/' . $m['doc'] . '/accountStatus')->set($new);
        audit('member.' . ($new === 'active' ? 'activate' : 'deactivate'), $id);
        flash($new === 'active' ? 'Member reactivated' : 'Member deactivated');
        redirect('member.php?id=' . urlencode($id));
    }

    if ($act === 'extend' && !$isNew) {
        if (empty($m['exp'])) {
            flash('Choose a membership type and expiration date first, then save.', 'err');
            redirect('member.php?id=' . urlencode($id));
        }
        $base = max(strtotime($m['exp']), strtotime(today()));
        $new = date('Y-m-d', strtotime('+' . plan_days($curType) . ' days', $base));
        db()->getReference('users/' . $m['doc'] . '/membershipExp')->set($new);
        audit('member.extend', $id, $new);
        flash('Extended to ' . fmt_date($new));
        redirect('member.php?id=' . urlencode($id));
    }

    // save (add / edit) - whitelist + validate every field server-side
    $limits = ['fn' => 60, 'ln' => 60, 'email' => 160, 'phone' => 30, 'bd' => 10, 'type' => 40, 'exp' => 10,
               'region' => 60, 'province' => 80, 'city' => 80, 'brgy' => 80];
    $v = [];
    foreach ($limits as $k => $max) {
        $v[$k] = clean_text((string)($_POST[$k] ?? ''), $max);
    }
    if (!$isNew) $v['email'] = (string)($m['email'] ?? '');   // email belongs to the member's login: not changed here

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
    } elseif ($v['bd'] !== '' && !valid_date($v['bd'])) {
        $err = 'Enter a valid birthdate.';
    }

    if ($err !== '') {
        flash($err, 'err');
        $m = array_merge($m ?? ['id' => ''], $v);
    } elseif ($isNew) {
        // Walk-in member added at the front desk (no app login). Stored in the same "users" collection.
        $newId = new_member_id(members());
        db()->getReference('users/' . $newId)->set([
            'memberId' => $newId, 'firstName' => $v['fn'], 'lastName' => $v['ln'], 'email' => $v['email'],
            'phone' => $v['phone'], 'birthdate' => $v['bd'], 'region' => $v['region'], 'province' => $v['province'],
            'city' => $v['city'], 'barangay' => $v['brgy'],
            'membershipType' => $v['type'], 'membershipExp' => $v['exp'],
            'role' => 'member', 'accountStatus' => 'active', 'source' => 'admin',
            'createdAt' => time() * 1000, 'created_by' => $_SESSION['admin'],
        ]);
        notify_member($newId, 'Welcome to FitSync', 'Your account has been successfully created.');
        db()->getReference('notices')->push([
            'type' => 'Welcome to FitSync', 'body' => 'Your account has been successfully created.',
            'to' => $v['fn'] . ' ' . $v['ln'], 'count' => 1, 'at' => time(), 'by' => $_SESSION['admin'],
        ]);
        audit('member.create', $newId, $v['fn'] . ' ' . $v['ln']);
        flash('Member added · ' . $newId);
        redirect('member.php?id=' . urlencode($newId));
    } else {
        // update() changes only these fields, so everything else the app saved stays untouched
        db()->getReference('users/' . $m['doc'])->update([
            'firstName' => $v['fn'], 'lastName' => $v['ln'], 'phone' => $v['phone'], 'birthdate' => $v['bd'],
            'region' => $v['region'], 'province' => $v['province'], 'city' => $v['city'], 'barangay' => $v['brgy'],
            'membershipType' => $v['type'], 'membershipExp' => $v['exp'], 'updatedAt' => time() * 1000,
        ]);
        audit('member.update', $id);
        flash('Member saved');
        redirect('member.php?id=' . urlencode($id));
    }
}

$f = array_merge(['id' => '', 'fn' => '', 'ln' => '', 'email' => '', 'phone' => '', 'bd' => '', 'type' => $planNames[0],
    'exp' => date('Y-m-d', strtotime('+' . plan_days($planNames[0]) . ' days')), 'region' => 'NCR', 'province' => '', 'city' => '', 'brgy' => ''], $m ?? []);

$field = function (string $k, string $label, string $type = 'text', bool $ro = false) use ($f) {
    $max = in_array($k, ['bd', 'exp'], true) ? '' : ' maxlength="160"';
    return '<div><label for="f_' . $k . '">' . $label . '</label><input id="f_' . $k . '" name="' . $k . '" type="' . $type . '"' . $max
        . ($ro ? ' readonly' : '') . ' value="' . e($f[$k] ?? '') . '"></div>';
};

$hasPlan = !$isNew && !empty($m['exp']);
$active = ($m['status'] ?? 'active') === 'active';
$address = implode(', ', array_filter([$f['brgy'] ?? '', $f['city'] ?? '', $f['province'] ?? '', $f['region'] ?? ''], fn($x) => $x !== ''));

page_start($isNew ? 'Add member' : 'Member', 'members');
?>
<div class="top"><div>
  <h1><?= $isNew ? 'Add <em>member</em>' : e(trim((string)($f['fn'] ?? ''))) . ' <em>' . e(trim((string)($f['ln'] ?? ''))) . '</em>' ?></h1>
  <p class="sub"><?= $isNew ? 'The ID and QR code are created when you save.' : e($id) . (!empty($m['created']) ? ' · Joined ' . fmt_date($m['created']) : '') ?></p></div>
  <div class="topr"><?php if (!$isNew): ?><?= member_status_pill($f) ?><?php endif; ?><a class="btn" href="members.php">← Back to members</a></div>
</div>

<?php if (!$isNew && !$hasPlan): ?>
<div class="card"><strong>New sign-up.</strong> This member registered in the app and has no membership yet.
  Choose a membership plan and expiration date below, then save.</div>
<?php endif; ?>

<div class="g mf">
  <form class="card" method="post" autocomplete="off">
    <?= csrf_field() ?><input type="hidden" name="action" value="save">
    <div class="t"><?= $isNew ? 'Member details' : 'Edit details' ?></div>
    <div class="fg">
      <?= $field('fn', 'First name') ?><?= $field('ln', 'Last name') ?>
      <?= $field('email', 'Email' . ($isNew ? '' : ' (from the member\'s login)'), 'email', !$isNew) ?><?= $field('phone', 'Phone number') ?>
      <?= $field('bd', 'Birthdate', 'date') ?>
      <div><label for="f_type">Membership plan</label><select id="f_type" name="type">
        <?php foreach ($planNames as $p): ?><option value="<?= e($p) ?>" data-days="<?= plan_days($p) ?>"<?= $p === ($f['type'] ?? '') ? ' selected' : '' ?>><?= e($p) ?><?= plan_price($p) > 0 ? ' · ' . peso(plan_price($p)) : '' ?></option><?php endforeach; ?>
      </select></div>
      <?= $field('exp', 'Membership expires', 'date') ?><?= $field('region', 'Region') ?>
      <?= $field('province', 'Province') ?><?= $field('city', 'City') ?><?= $field('brgy', 'Barangay') ?>
    </div>
    <div class="acts"><a class="btn gh" href="members.php">Cancel</a><button class="btn"><?= $isNew ? 'Save member' : 'Save changes' ?></button></div>
  </form>

  <?php if ($isNew): ?>
  <div class="card" style="text-align:center"><p class="m">Save the member to get their QR code for check-in.</p></div>
  <?php else: ?>
  <div class="card qrc">
    <div class="t">Member QR</div>
    <div class="qr"><div id="qr"></div></div>
    <p class="m mono"><?= e($id) ?></p>
    <p class="m">Scan at the Check-ins page.</p>
  </div>
  <div class="card mshp">
    <div class="t">Membership</div>
    <p class="m"><?= $hasPlan ? e($m['type'] ?? '') . ' · valid until ' . fmt_date($m['exp']) : 'No plan yet' ?></p>
    <div class="macts">
      <?php if ($hasPlan): ?>
      <form method="post" class="inline">
        <?= csrf_field() ?><input type="hidden" name="action" value="extend"><button class="btn">Extend <?= plan_days($curType) ?> days</button></form>
      <?php endif; ?>
      <?php if (is_admin()): ?>
      <form method="post" class="inline" data-confirm="<?= $active ? 'Deactivate' : 'Reactivate' ?> <?= e($f['fn'] . ' ' . $f['ln']) ?>?">
        <?= csrf_field() ?><input type="hidden" name="action" value="status"><button class="btn gh"><?= $active ? 'Deactivate' : 'Reactivate' ?></button></form>
      <?php if (($m['source'] ?? 'app') === 'admin'): ?>
      <form method="post" class="inline" data-confirm="Remove <?= e($f['fn'] . ' ' . $f['ln']) ?>? This cannot be undone.">
        <?= csrf_field() ?><input type="hidden" name="action" value="delete"><button class="btn red">Remove</button></form>
      <?php endif; ?>
      <?php endif; ?>
    </div>
    <div class="kvs">
      <div class="kv"><div class="m">Email</div><?= e($f['email'] ?? '') ?></div>
      <div class="kv"><div class="m">Gender</div><?= e(($f['gender'] ?? '') !== '' ? $f['gender'] : '—') ?></div>
      <div class="kv"><div class="m">Address</div><?= e($address !== '' ? $address : '—') ?></div>
      <div class="kv"><div class="m">Joined</div><?= fmt_date($m['created'] ?? null) ?> · <?= ($m['source'] ?? 'app') === 'admin' ? 'added at the desk' : 'registered in the app' ?></div>
    </div>
  </div>
  <?php endif; ?>
</div>

<script nonce="<?= e(nonce()) ?>">
(function () {
  var plan = document.getElementById('f_type'), exp = document.getElementById('f_exp');
  if (!plan || !exp) return;
  plan.addEventListener('change', function () {
    var days = parseInt(plan.options[plan.selectedIndex].getAttribute('data-days'), 10);
    if (!days) return;
    var d = new Date();
    d.setDate(d.getDate() + days);
    exp.value = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  });
})();
</script>
<?php if (!$isNew): ?>
<script src="<?= e(vendor_url('qrcode.min.js', 'https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js')) ?>"></script>
<script nonce="<?= e(nonce()) ?>">new QRCode(document.getElementById('qr'), {text: <?= json_encode($id) ?>, width: 180, height: 180});</script>
<?php endif; ?>
<?php page_end();
