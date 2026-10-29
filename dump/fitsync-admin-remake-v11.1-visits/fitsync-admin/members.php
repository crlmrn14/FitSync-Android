<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$q = trim((string)($_GET['q'] ?? ''));
$flt = (string)($_GET['plan'] ?? 'all');
$plans = plan_names();   // the Gym rates (Rates page)

$list = array_filter(members(), function ($m) use ($q, $flt) {
    if ($q !== '') {
        $hay = strtolower(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '') . ' ' . ($m['email'] ?? '') . ' ' . $m['id']);
        if (strpos($hay, strtolower($q)) === false) return false;
    }
    if ($flt === 'exp') return !empty($m['exp']) && days_left($m['exp']) <= 7;
    if ($flt === 'new') return empty($m['exp']);
    if ($flt !== 'all') return ($m['type'] ?? '') === $flt;
    return true;
});
usort($list, fn($a, $b) => strcmp($b['created'] ?? '', $a['created'] ?? ''));

$ini = fn($m) => strtoupper(mb_substr((string)($m['fn'] ?? '?'), 0, 1) . mb_substr((string)($m['ln'] ?? ''), 0, 1));
$chip = fn(string $val, string $label) => '<a class="chip' . ($flt === $val ? ' on' : '') . '" href="members.php?plan=' . urlencode($val) . ($q !== '' ? '&q=' . urlencode($q) : '') . '">' . e($label) . '</a>';

page_start('Members', 'members');
?>
<div class="top"><div><h1>Members</h1><p class="sub">Profiles, plans and expiry dates.<?= $q !== '' ? ' Showing results for “' . e($q) . '”.' : '' ?></p></div>
  <a class="btn" href="member.php">+ Add member</a></div>

<div class="chips">
  <?= $chip('all', 'All') ?>
  <?php foreach ($plans as $p): ?><?= $chip($p, $p) ?><?php endforeach; ?>
  <?= $chip('exp', 'Expiring') ?>
  <?= $chip('new', 'No plan yet') ?>
</div>

<div class="card tw"><table>
  <thead><tr><th>Member</th><th>Plan</th><th>Expires</th><th>Status</th><th>Gym</th></tr></thead>
  <tbody>
  <?php if (!$list): ?>
    <tr><td colspan="5" class="m">No members match. Clear the search or change the plan filter.</td></tr>
  <?php endif; ?>
  <?php foreach ($list as $m): $d = !empty($m['exp']) ? days_left($m['exp']) : null; ?>
    <tr tabindex="0" data-href="member.php?id=<?= urlencode($m['id']) ?>">
      <td><div class="row nb"><div class="av"><?= e($ini($m)) ?></div><div><b><?= full_name($m) ?></b><div class="m mono"><?= e($m['id']) ?></div></div></div></td>
      <td><?= e($m['type'] ?? '—') ?></td>
      <td><?= fmt_date($m['exp'] ?? null, 'M j, Y') ?><?php if ($d !== null): ?><div class="mini<?= $d <= 7 ? ' low' : '' ?>"><i style="width:<?= max(4, min(100, (int)($d * 3.3))) ?>%"></i></div><?php endif; ?></td>
      <td><?= member_status_pill($m) ?></td>
      <td><?= !empty($m['inside']) ? '<span class="pill ok">Inside</span>' : '<span class="m">—</span>' ?></td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>
<?php page_end();
