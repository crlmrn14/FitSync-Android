<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

// ---- actions ----
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    require_admin();
    $act = $_POST['action'] ?? '';
    if ($act === 'toggle') {
        $s = settings();
        db()->getReference('settings/gym/open')->set(!$s['open']);
        audit('gym.toggle', 'gym', $s['open'] ? 'closed' : 'opened');
        flash($s['open'] ? 'Gym closed' : 'Gym opened');
    } elseif ($act === 'cap') {
        $v = (int)($_POST['cap'] ?? 0);
        if ($v > 0 && $v <= 500) {
            db()->getReference('settings/gym/cap')->set($v);
            occupancy_sync();
            audit('gym.capacity', 'gym', (string)$v);
            flash('Capacity updated');
        } else {
            flash('Capacity must be between 1 and 500.', 'err');
        }
    }
    redirect('index.php');
}

// ---- data ----
$s = settings();
$members = members();
$visits = visits_all(); //changed fetch('visits') to visits_all().
$checkins = fetch('checkins');

$walk = walkins_all();
$walkLive = array_filter($walk, fn($w) => $w['status'] !== 'done');
$walkRunning = count(array_filter($walk, fn($w) => $w['status'] === 'running'));
$walkToday = count(array_filter($walk, fn($w) => date('Y-m-d', (int)($w['created'] ?? 0)) === today()));
$inside = count(array_filter($members, fn($m) => !empty($m['inside']))) + walkin_live_count($walk);   // walk-ins count toward capacity
$cap = max(1, (int)$s['cap']);
$pct = min(100, (int)round($inside / $cap * 100));
$expiring = count(array_filter($members, function ($m) {
    $d = days_left($m['exp'] ?? '1970-01-01');
    return $d >= 0 && $d <= 7;
}));
$scheduled = count(array_filter($visits, fn($v) => ($v['st'] ?? '') === 'Scheduled' && ($v['date'] ?? '') >= today()));

// Busiest time: check-ins grouped into 2-hour bins from 6 AM to 10 PM (all logged check-ins)
$bins = array_fill(0, 8, 0);
foreach ($checkins as $c) {
    $h = (int)date('G', (int)($c['in'] ?? 0));
    if ($h >= 6 && $h < 22) $bins[intdiv($h - 6, 2)]++;
}
$maxBin = max($bins);
$peak = $maxBin > 0 ? array_search($maxBin, $bins, true) : null;
$peakLabel = $peak === null ? 'No data yet'
    : date('g:i A', strtotime((6 + $peak * 2) . ':00')) . ' – ' . date('g:i A', strtotime((8 + $peak * 2) . ':00'));


// Members needing attention (expired or ending within 7 days) and who is inside right now
$attn = array_filter($members, fn($m) => !empty($m['exp']) && days_left($m['exp']) <= 7);
uasort($attn, fn($a, $b) => strcmp($a['exp'] ?? '', $b['exp'] ?? ''));
$attn = array_slice($attn, 0, 5, true);
$insideNow = array_slice(array_filter($members, fn($m) => !empty($m['inside'])), 0, 5, true);
$R = 80; $C = 2 * M_PI * $R;
$ini = fn($m) => strtoupper(mb_substr((string)($m['fn'] ?? '?'), 0, 1) . mb_substr((string)($m['ln'] ?? ''), 0, 1));

page_start('Overview', 'index');
?>
<div class="top"><div><h1>Floor <em>live</em></h1>
  <p class="sub"><?= date('l, M j') ?> · <?= e(cfg('gym_name')) ?>, <?= e(cfg('gym_area')) ?></p></div></div>

<div class="g ov-a">
<div class="card livecard">
  <div class="ring">
    <svg width="190" height="190" viewBox="0 0 190 190" aria-hidden="true"><circle cx="95" cy="95" r="<?= $R ?>" fill="none" stroke="#333" stroke-width="16"/>
      <circle cx="95" cy="95" r="<?= $R ?>" fill="none" stroke="<?= $pct >= 100 ? 'var(--red)' : 'var(--yel)' ?>" stroke-width="16" stroke-linecap="round" stroke-dasharray="<?= round($C, 2) ?>" stroke-dashoffset="<?= round($C * (1 - $pct / 100), 2) ?>"/></svg>
    <div class="c"><b><?= $inside ?></b><span class="m">of <?= $cap ?> inside</span></div>
  </div>
  <div>
    <div class="open"><span class="dot<?= $s['open'] ? '' : ' x' ?>"></span><?= $s['open'] ? 'Gym open' : 'Gym closed' ?></div>
    <div class="m" style="margin-top:4px"><?= $s['open'] ? 'Open today until ' . e($s['hours']) : 'Members will see the gym as closed' ?> · <?= $pct ?>% full</div>
    <form method="post" class="capf"><?= csrf_field() ?><input type="hidden" name="action" value="cap">
      <label for="cap" style="margin:0">Capacity</label>
      <input id="cap" name="cap" type="number" min="1" max="500" value="<?= $cap ?>" data-autosubmit<?= is_admin() ? '' : ' disabled' ?>></form>
    <?php if (is_admin()): ?>
    <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="toggle">
      <button class="btn <?= $s['open'] ? 'red' : '' ?>"><?= $s['open'] ? 'Close gym' : 'Open gym' ?></button></form>
    <?php else: ?><p class="m">Only an administrator can open or close the gym.</p><?php endif; ?>
  </div>
</div>
  <div class="card">
    <div class="t">Busiest time <span class="m" style="text-transform:none;font-family:Barlow">(all check-ins)</span></div>
    <div class="t" style="font-size:30px;color:var(--yel);margin-top:6px"><?= e($peakLabel) ?></div>
    <div class="bars">
      <?php foreach ($bins as $i => $n): ?>
        <i<?= $i === $peak ? ' class="pk"' : '' ?> style="height:<?= $maxBin ? max(6, (int)round($n / $maxBin * 100)) : 6 ?>%" title="<?= $n ?> check-ins"></i>
      <?php endforeach; ?>
    </div>
    <div class="lbl"><span>6 AM</span><span>12 PM</span><span>6 PM</span><span>10 PM</span></div>
  </div>
</div>

<div class="g g6">
  <div class="card stat"><div class="lab">Members</div><div class="big"><?= count($members) ?></div></div>
  <div class="card stat hot"><div class="lab">Scheduled visits</div><div class="big"><?= $scheduled ?></div></div>
  <div class="card stat warn"><div class="lab">Expiring in 7 days</div><div class="big"><?= $expiring ?></div></div>
  <div class="card stat hot"><div class="lab">Walk-ins running</div><div class="big"><?= $walkRunning ?></div></div>
  <div class="card stat"><div class="lab">Walk-ins today</div><div class="big"><?= $walkToday ?></div></div>
  <div class="card stat"><div class="lab">Check-ins logged</div><div class="big"><?= count($checkins) ?></div></div>
</div>

<div class="g ov-c">
  <div class="card">
    <div class="t">Needs attention</div>
    <?php if (!$attn): ?><p class="m" style="margin-top:8px">All memberships are healthy.</p><?php endif; ?>
    <?php foreach ($attn as $m): $d = days_left($m['exp'] ?? '1970-01-01'); ?>
      <div class="row">
        <div class="av r"><?= e($ini($m)) ?></div>
        <div class="grow"><a href="member.php?id=<?= urlencode($m['id']) ?>"><b><?= full_name($m) ?></b></a>
          <div class="m"><?= $d < 0 ? 'Expired ' . (-$d) . ' day(s) ago' : ($d === 0 ? 'Ends today' : 'Ends in ' . $d . ' day(s)') ?></div></div>
        <form method="post" action="member.php?id=<?= urlencode($m['id']) ?>" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="extend"><button class="btn sm">Extend</button></form>
      </div>
    <?php endforeach; ?>
  </div>
<div class="card">
  <div class="t">Inside now</div>
  <?php if (!$insideNow): ?><p class="m" style="margin-top:8px">Nobody is checked in right now.</p><?php endif; ?>
  <?php foreach ($insideNow as $m): ?>
    <div class="row">
      <div class="av"><?= e($ini($m)) ?></div>
      <div class="grow"><a href="member.php?id=<?= urlencode($m['id']) ?>"><b><?= full_name($m) ?></b></a><div class="m mono"><?= e($m['id']) ?></div></div>
      <?= member_status_pill($m) ?><span class="pill ok">Inside</span>
    </div>
  <?php endforeach; ?>
</div>
<div class="card">
  <div class="t">Walk-ins live</div>
  <?php if (!$walkLive): ?><p class="m" style="margin-top:8px">No active walk-in sessions.</p><?php endif; ?>
  <?php foreach (array_reverse($walkLive, true) as $w): ?>
    <div class="row">
      <div class="av"><?= e(strtoupper(mb_substr($w['name'], 0, 1))) ?></div>
      <div class="grow"><b><?= e($w['name']) ?></b><div class="m"><?= e($w['id']) ?></div></div>
      <b class="mono" data-cd="<?= e($w['id']) ?>"><?= fmt_cd(walkin_remaining($w, time())) ?></b><?= walkin_pill($w) ?>
      <a class="btn sm gh" href="walkins.php?w=<?= urlencode($w['id']) ?>">Open</a>
    </div>
  <?php endforeach; ?>
</div>
</div>
<?php page_end();
