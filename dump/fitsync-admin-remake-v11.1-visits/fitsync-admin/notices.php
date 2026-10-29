<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$types = ['Membership reminder', 'Visit reminder', 'Announcement'];
$members = members();

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $type = in_array($_POST['type'] ?? '', $types, true) ? $_POST['type'] : 'Announcement';
    $body = clean_text((string)($_POST['body'] ?? ''), 300);
    $to = (string)($_POST['to'] ?? '');

    if ($body === '') {
        flash('Write a message before sending.', 'err');
        redirect('notices.php');
    }
    if ($to === 'all' || $to === 'exp') {
        require_admin();   // bulk sends are admin-only so a mistake or stolen staff login can't spam everyone
        if ($to === 'all') {
            $targets = array_keys($members);
            $label = 'All members';
        } else {
            $targets = array_keys(array_filter($members, fn($m) => !empty($m['exp']) && days_left($m['exp']) <= 7));
            $label = 'Members expiring within 7 days';
        }
    } elseif (valid_member_id($to) && isset($members[$to])) {
        $targets = [$to];
        $label = $members[$to]['fn'] . ' ' . $members[$to]['ln'];
    } else {
        flash('Choose who should receive this notice.', 'err');
        redirect('notices.php');
    }

    $now = time();
    foreach ($targets as $mid) {
        db()->getReference('notifications/' . $mid)->push(['type' => $type, 'body' => $body, 'at' => $now, 'read' => false]);
    }
    db()->getReference('notices')->push(['type' => $type, 'body' => $body, 'to' => $label, 'count' => count($targets), 'at' => $now, 'by' => $_SESSION['admin']]);
    audit('notice.send', $label, count($targets) . ' recipient(s)');
    flash('Notice sent to ' . count($targets) . ' member' . (count($targets) === 1 ? '' : 's'));
    redirect('notices.php');
}

$sent = array_reverse(db()->getReference('notices')->orderByKey()->limitToLast(50)->getValue() ?: [], true);

page_start('Notices', 'notices');
?>
<div class="top"><div><h1>Notic<em>es</em></h1><p class="sub">Send reminders to members' notification inbox.</p></div></div>

<div class="g g2">
  <form class="card" method="post">
    <?= csrf_field() ?>
    <div class="t">New notice</div>
    <label for="nt">Type</label>
    <select id="nt" name="type"><?php foreach ($types as $t): ?><option><?= e($t) ?></option><?php endforeach; ?></select>
    <label for="nto">Send to</label>
    <select id="nto" name="to">
      <?php if (is_admin()): ?>
      <option value="all">All members</option>
      <option value="exp">Members expiring within 7 days</option>
      <?php else: ?><option value="">Choose a member</option><?php endif; ?>
      <?php foreach ($members as $m): ?><option value="<?= e($m['id']) ?>"><?= full_name($m) ?></option><?php endforeach; ?>
    </select>
    <label for="nb">Message</label>
    <textarea id="nb" name="body" rows="3" maxlength="300" required>Your membership is expiring soon. Please renew at the front desk.</textarea>
    <div class="acts"><button class="btn">Send notice</button></div>
    <?php if (!is_admin()): ?><p class="m" style="margin-top:8px">Staff accounts can send to one member at a time. Bulk notices need an administrator.</p><?php endif; ?>
  </form>

  <div class="card">
    <div class="t">Sent</div>
    <?php if (!$sent): ?><p class="m" style="margin-top:8px">Nothing sent yet.</p><?php endif; ?>
    <?php foreach ($sent as $n): ?>
      <div class="row">
        <div class="av">✓</div>
        <div class="grow">
          <b><?= e($n['type'] ?? '') ?></b>
          <div class="m"><?= e($n['body'] ?? '') ?></div>
          <div class="m">To <?= e($n['to'] ?? '') ?> (<?= (int)($n['count'] ?? 0) ?>) · <?= date('M j, g:i A', (int)($n['at'] ?? 0)) ?></div>
        </div>
      </div>
    <?php endforeach; ?>
  </div>
</div>
<script nonce="<?= e(nonce()) ?>">
var pre = {'Membership reminder':'Your membership is expiring soon. Please renew at the front desk.',
           'Visit reminder':'Your scheduled visit is coming up. See you at the gym!','Announcement':''};
document.getElementById('nt').addEventListener('change', function () { document.getElementById('nb').value = pre[this.value]; });
</script>
<?php page_end();
