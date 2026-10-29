<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';
require_once __DIR__ . '/includes/authadmin.php';
require_admin();

$q = trim((string)($_GET['q'] ?? ''));
$flt = (string)($_GET['f'] ?? 'all');
if (!in_array($flt, ['all', 'active', 'disabled', 'noprofile'], true)) $flt = 'all';

// 1) every login created in the app (Firebase Authentication)
$error = null;
$auth = [];
try {
    $auth = auth_admin()->listUsers();
} catch (Throwable $t) {
    $error = $t->getMessage();
}

// 2) the profile the app saved for each login (Firestore "users/{uid}")
$profiles = [];
try {
    $profiles = fetch('users');
} catch (Throwable $t) {
    $error = $error ?? $t->getMessage();
}

$rows = [];
foreach ($auth as $a) {
    $p = $profiles[$a['uid']] ?? null;
    $name = is_array($p) ? trim(((string)($p['firstName'] ?? '')) . ' ' . ((string)($p['lastName'] ?? ''))) : '';
    if ($name === '') $name = $a['name'];
    $rows[] = $a + [
        'full'    => $name,
        'profile' => is_array($p),
        'staff'   => role_for_email($a['email']) !== null,
        'mid'     => is_array($p) ? (string)($p['memberId'] ?? '') : '',
    ];
}

$counts = ['all' => count($rows), 'active' => 0, 'disabled' => 0, 'noprofile' => 0];
foreach ($rows as $r) {
    if ($r['disabled']) $counts['disabled']++; else $counts['active']++;
    if (!$r['profile'] && !$r['staff']) $counts['noprofile']++;
}

$list = array_filter($rows, function ($r) use ($q, $flt) {
    if ($q !== '' && strpos(strtolower($r['full'] . ' ' . $r['email'] . ' ' . $r['uid'] . ' ' . $r['mid']), strtolower($q)) === false) return false;
    if ($flt === 'active') return !$r['disabled'];
    if ($flt === 'disabled') return $r['disabled'];
    if ($flt === 'noprofile') return !$r['profile'] && !$r['staff'];
    return true;
});
usort($list, fn($a, $b) => $b['created'] <=> $a['created']);

$chip = fn(string $val, string $label) => '<a class="chip' . ($flt === $val ? ' on' : '') . '" href="accounts.php?f=' . urlencode($val)
    . ($q !== '' ? '&q=' . urlencode($q) : '') . '">' . e($label) . ' · ' . (int)$counts[$val] . '</a>';
$ini = fn(string $s) => strtoupper(mb_substr($s !== '' ? $s : '?', 0, 1));
$when = fn(int $t) => $t > 0 ? date('M j, Y', $t) : '—';

page_start('Accounts', 'accounts');
?>
<div class="top"><div><h1>App <em>accounts</em></h1>
  <p class="sub">Everyone who registered in the FitSync app. View, edit or delete their login.</p></div></div>

<?php if ($error): ?><div class="card" style="color:var(--bad)"><strong>Could not load accounts.</strong> <?= e($error) ?></div><?php endif; ?>

<form method="get" action="accounts.php" class="card" style="display:flex;gap:10px;align-items:center;flex-wrap:wrap">
  <input type="hidden" name="f" value="<?= e($flt) ?>">
  <input name="q" type="search" placeholder="Search name, email or ID…" maxlength="80" value="<?= e($q) ?>" style="flex:1;min-width:200px">
  <button class="btn sm">Search</button>
  <?php if ($q !== ''): ?><a class="btn gh sm" href="accounts.php?f=<?= urlencode($flt) ?>">Clear</a><?php endif; ?>
</form>

<div class="chips">
  <?= $chip('all', 'All') ?><?= $chip('active', 'Active') ?><?= $chip('disabled', 'Disabled') ?><?= $chip('noprofile', 'No profile') ?>
</div>

<div class="card tw"><table>
  <thead><tr><th>Account</th><th>Created</th><th>Last sign-in</th><th>Status</th></tr></thead>
  <tbody>
  <?php if (!$list): ?>
    <tr><td colspan="4" class="m"><?= $error ? 'Accounts could not be loaded.' : 'No accounts match. Clear the search or change the filter.' ?></td></tr>
  <?php endif; ?>
  <?php foreach ($list as $r): ?>
    <tr tabindex="0" data-href="account.php?uid=<?= urlencode($r['uid']) ?>">
      <td><div class="row nb"><div class="av"><?= e($ini($r['full'] !== '' ? $r['full'] : $r['email'])) ?></div>
        <div><b><?= e($r['full'] !== '' ? $r['full'] : '(no name)') ?></b><div class="m"><?= e($r['email'] !== '' ? $r['email'] : '—') ?></div></div></div></td>
      <td><?= e($when($r['created'])) ?></td>
      <td><?= e($when($r['last'])) ?></td>
      <td>
        <?= $r['disabled'] ? '<span class="pill bad">Disabled</span>' : '<span class="pill ok">Active</span>' ?>
        <?php if ($r['staff']): ?> <span class="pill gr">Staff login</span><?php endif; ?>
        <?php if (!$r['profile'] && !$r['staff']): ?> <span class="pill">No profile</span><?php endif; ?>
      </td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>
<?php page_end();
