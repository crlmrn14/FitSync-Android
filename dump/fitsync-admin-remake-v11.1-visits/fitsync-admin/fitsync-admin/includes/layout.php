<?php
declare(strict_types=1);
require_once __DIR__ . '/bootstrap.php';
require_login();

/** Members whose pass is expired or ends within 7 days (cached 60 s per session to spare database reads). */
function attention_list(): array
{
    $c = $_SESSION['attn'] ?? null;
    if (is_array($c) && time() - ($c['t'] ?? 0) < 60) return $c['rows'];
    $rows = [];
    foreach (members() as $m) {
        $d = days_left($m['exp'] ?? '1970-01-01');
        if ($d <= 7) $rows[] = ['id' => $m['id'], 'name' => trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')), 'd' => $d];
    }
    usort($rows, fn($a, $b) => $a['d'] <=> $b['d']);
    $rows = array_slice($rows, 0, 8);
    $_SESSION['attn'] = ['t' => time(), 'rows' => $rows];
    return $rows;
}

function page_start(string $title, string $active): void
{
    $icons = [
        'index'    => '<path d="M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
        'members'  => '<circle cx="9" cy="8" r="4"/><path d="M2 21a7 7 0 0 1 14 0M17 4a4 4 0 0 1 0 8M22 21a6 6 0 0 0-4-5.6"/>',
        'visits'   => '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/>',
        'checkins' => '<path d="M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3M4 12h16"/>',
        'walkins'  => '<circle cx="12" cy="13" r="8"/><path d="M12 9v4l3 2M9 2h6"/>',
        'payments' => '<rect x="3" y="6" width="18" height="13" rx="2"/><path d="M3 10h18M16 15h2"/>',
        'rates'    => '<path d="M20 12l-8 8-9-9V3h8z"/><circle cx="7.5" cy="7.5" r="1.5"/>',
        'notices'  => '<path d="M6 8a6 6 0 0 1 12 0c0 7 3 8 3 8H3s3-1 3-8M10 20a2 2 0 0 0 4 0"/>',
        'audit'    => '<path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><path d="m9 12 2 2 4-4"/>',
    ];
    $nav = [
        'index'    => ['Overview',  'index.php'],
        'members'  => ['Members',   'members.php'],
        'visits'   => ['Visits',    'visits.php'],
        'checkins' => ['Check-ins', 'checkins.php'],
        'walkins'  => ['Walk-ins',  'walkins.php'],
        'payments' => ['Payments',  'payments.php'],
        'rates'    => ['Rates',     'rates.php'],
        'notices'  => ['Notices',   'notices.php'],
    ];
    if (is_admin()) $nav['audit'] = ['Audit log', 'audit.php'];

    $scheduled = 0;
    foreach (fetch('visits') as $v) {
        if (($v['st'] ?? '') === 'Scheduled' && ($v['date'] ?? '') >= today()) $scheduled++;
    }
    // Walk-ins: running count for the menu badge, and alerts for the bell (5 minutes left / time is up)
    $now = time();
    $walk = walkins_all();
    $running = 0;
    $wal = [];
    $feed = [];
    foreach ($walk as $w) {
        if ($w['status'] === 'running') {
            $running++;
            $left = walkin_remaining($w, $now);
            $feed[] = ['id' => $w['id'], 'name' => $w['name'], 'rem' => $left];
            if ($left <= 300) {
                $wal[] = ['id' => $w['id'], 'name' => $w['name'], 'msg' => 'Only ' . fmt_cd($left) . ' left', 'late' => 0];
            }
        }
        if ($w['status'] === 'done' && (string)pick($w, 'reason', '') === 'timeup' && (int)pick($w, 'ended', 0) >= $now - 3600) {
            $wal[] = ['id' => $w['id'], 'name' => $w['name'], 'msg' => 'Time is up', 'late' => 1];
        }
    }
    $attn = attention_list();
    $f = flash();
    $who = (string)$_SESSION['admin'];
    $init = strtoupper(substr($who, 0, 2));
    $roleLabel = is_admin() ? 'Admin' : 'Staff';
    ?>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="robots" content="noindex,nofollow">
<meta name="theme-color" content="#0A0A0A">
<title><?= e($title) ?> · FitSync Admin · <?= e(cfg('gym_name')) ?></title>
<link rel="icon" type="image/png" href="assets/logo.png">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@600;700;800&family=Barlow:wght@400;500;600&display=swap">
<link rel="stylesheet" href="assets/style.css?v=<?= (int)@filemtime(__DIR__ . '/../assets/style.css') ?>">
</head>
<body>
<div class="app">
<aside>
  <div class="logo"><img class="lg" src="assets/logo.png" alt="<?= e(cfg('gym_name')) ?>"><div><b><?= e(cfg('gym_name')) ?></b><small>FitSync Admin</small></div></div>
  <nav aria-label="Main">
    <div class="sec">Front desk</div>
    <?php foreach ($nav as $k => [$label, $href]): ?>
      <a href="<?= $href ?>"<?= $k === $active ? ' aria-current="page"' : '' ?>><svg viewBox="0 0 24 24" aria-hidden="true"><?= $icons[$k] ?></svg><?= $label ?>
        <?php if ($k === 'visits' && $scheduled): ?><span class="bd"><?= $scheduled ?></span><?php endif; ?>
        <?php if ($k === 'walkins' && $running > 0): ?><span class="bd"><?= $running ?></span><?php endif; ?></a>
    <?php endforeach; ?>
  </nav>
</aside>
<main>
  <div class="bar">
    <form class="search" method="get" action="members.php" role="search">
      <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>
      <input name="q" type="search" placeholder="Search member or ID…" aria-label="Search members" maxlength="80" value="<?= e($_GET['q'] ?? '') ?>">
    </form>
    <div class="sp"></div>
    <button class="ib" type="button" id="bell" aria-label="Notifications" aria-expanded="false"><svg viewBox="0 0 24 24"><path d="M6 8a6 6 0 0 1 12 0c0 7 3 8 3 8H3s3-1 3-8M10 20a2 2 0 0 0 4 0"/></svg><?php if (count($attn) + count($wal) > 0): ?><i><?= count($attn) + count($wal) ?></i><?php endif; ?></button>
    <div class="me"><span><?= e($who) ?><small><?= $roleLabel ?></small></span><i><?= e($init) ?></i></div>
    <form method="post" action="logout.php" class="inline"><?= csrf_field() ?><button class="btn gh sm">Sign out</button></form>
    <div class="np" id="np">
      <div class="t" style="margin-bottom:6px">Notifications</div>
      <?php if (!$attn && !$wal): ?><p class="m">Nothing needs attention.</p><?php endif; ?>
      <?php foreach ($wal as $a): ?>
        <a class="row" href="walkins.php?w=<?= urlencode($a['id']) ?>">
          <div class="av r"><?= $a['late'] === 1 ? '!' : '⏱' ?></div>
          <div class="grow"><?= e($a['name']) ?> <span class="m mono"><?= e($a['id']) ?></span><div class="m">Walk-in · <?= e($a['msg']) ?></div></div>
        </a>
      <?php endforeach; ?>
      <?php foreach ($attn as $a): ?>
        <a class="row" href="member.php?id=<?= urlencode($a['id']) ?>">
          <div class="av r"><?= $a['d'] < 0 ? '!' : '⏱' ?></div>
          <div class="grow"><?= e($a['name']) ?><div class="m"><?= $a['d'] < 0 ? 'Membership expired ' . (-$a['d']) . ' day(s) ago' : ($a['d'] === 0 ? 'Membership ends today' : 'Membership ends in ' . $a['d'] . ' day(s)') ?></div></div>
        </a>
      <?php endforeach; ?>
    </div>
  </div>
  <div class="logo m-logo"><img class="lg" src="assets/logo.png" alt=""><div><b><?= e(cfg('gym_name')) ?></b></div></div>
  <div id="wk-feed" hidden data-feed="<?= e(json_encode($feed)) ?>"></div>
  <?php if ($f): ?><div class="toast <?= $f[1] === 'err' ? 'err' : '' ?>" id="toast" role="status"><?= e($f[0]) ?></div><?php endif; ?>
<?php
}

function page_end(): void
{
    echo "</main>\n</div>\n<script src=\"assets/app.js?v=" . (int)@filemtime(__DIR__ . '/../assets/app.js') . "\"></script>\n</body>\n</html>";
}
