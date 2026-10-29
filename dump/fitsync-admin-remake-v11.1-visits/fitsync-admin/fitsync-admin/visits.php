<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = $_POST['action'] ?? '';

    if ($act === 'add') {
        $mid = strtoupper(trim((string)($_POST['mid'] ?? '')));
        $date = (string)($_POST['date'] ?? '');
        $slot = (string)($_POST['slot'] ?? '');
        $mem = valid_member_id($mid) ? db()->getReference('members/' . $mid)->getValue() : null;
        if (!is_array($mem) || !valid_date($date) || !in_array($slot, cfg('slots'), true)) {
            flash('Choose a member, a date and a time slot.', 'err');
        } elseif ($date < today()) {
            flash('Pick today or a future date.', 'err');
        } elseif (days_left($mem['exp'] ?? '1970-01-01') < 0 || ($mem['exp'] ?? '') < $date) {
            flash('That member\'s pass will be expired on that date.', 'err');
        } else {
            db()->getReference('visits')->push(['mid' => $mid, 'date' => $date, 'slot' => $slot, 'st' => 'Scheduled', 'created' => time()]);
            notify_member($mid, 'Visit reminder', 'Your visit is scheduled for ' . fmt_date($date, 'D, M j') . ' at ' . $slot . '.');
            audit('visit.create', $mid, $date . ' ' . $slot);
            flash('Visit scheduled');
        }
    } elseif ($act === 'edit') {
        $key = preg_replace('/[^A-Za-z0-9_\-]/', '', (string)($_POST['key'] ?? ''));
        $date = (string)($_POST['date'] ?? '');
        $slot = (string)($_POST['slot'] ?? '');
        $v = ($key !== '') ? db()->getReference('visits/' . $key)->getValue() : null;
        $mem = null;
        if (is_array($v) === true && valid_member_id((string)($v['mid'] ?? '')) === true) {
            $mem = db()->getReference('members/' . $v['mid'])->getValue();
        }
        if (is_array($v) === false || (string)($v['st'] ?? '') !== 'Scheduled') {
            flash('Only a scheduled visit can be changed.', 'err');
        } elseif (valid_date($date) === false || in_array($slot, cfg('slots'), true) === false) {
            flash('Choose a date and a time slot.', 'err');
        } elseif ($date < today()) {
            flash('Pick today or a future date.', 'err');
        } elseif (is_array($mem) === false || (string)($mem['exp'] ?? '') < $date) {
            flash('That member\'s pass will be expired on that date.', 'err');
        } else {
            db()->getReference('visits/' . $key)->update(['date' => $date, 'slot' => $slot]);
            notify_member((string)$v['mid'], 'Visit rescheduled', 'Your visit is now ' . fmt_date($date, 'D, M j') . ' at ' . $slot . '.');
            audit('visit.edit', (string)$v['mid'], $date . ' ' . $slot);
            flash('Visit updated');
        }
    } elseif ($act === 'del') {
        require_admin();
        $key = preg_replace('/[^A-Za-z0-9_\-]/', '', (string)($_POST['key'] ?? ''));
        $v = ($key !== '') ? db()->getReference('visits/' . $key)->getValue() : null;
        if (is_array($v) === false) {
            flash('Visit not found.', 'err');
        } else {
            db()->getReference('visits/' . $key)->remove();
            audit('visit.delete', (string)($v['mid'] ?? ''), $key);
            flash('Visit deleted');
        }
    } elseif (in_array($act, ['in', 'x'], true)) {
        $key = preg_replace('/[^A-Za-z0-9_\-]/', '', (string)($_POST['key'] ?? ''));
        $v = $key !== '' ? db()->getReference('visits/' . $key)->getValue() : null;
        if (is_array($v) && ($v['st'] ?? '') === 'Scheduled') {
            if ($act === 'x') {
                db()->getReference('visits/' . $key . '/st')->set('Cancelled');
                audit('visit.cancel', (string)($v['mid'] ?? ''), $key);
                flash('Visit cancelled');
            } else {
                $cur = db()->getReference('members/' . $v['mid'] . '/inside')->getValue();
                if ($cur) {
                    // already inside: just mark this visit as attended, don't check them out
                    [$ok, $msg] = [true, ''];
                } else {
                    [$ok, $msg] = process_scan($v['mid']);
                }
                if ($ok) {
                    db()->getReference('visits/' . $key . '/st')->set('Checked in');
                    flash('Checked in');
                } else {
                    flash($msg, 'err');
                }
            }
        }
    }
    redirect('visits.php');
}

$members = members();
$visits = fetch('visits');
uasort($visits, function ($a, $b) {
    return strcmp(($a['date'] ?? '') . date('H:i', strtotime($a['slot'] ?? '12:00 AM')),
                  ($b['date'] ?? '') . date('H:i', strtotime($b['slot'] ?? '12:00 AM')));
});

$editKey = preg_replace('/[^A-Za-z0-9_\-]/', '', (string)($_GET['e'] ?? ''));
$editRow = null;
if ($editKey !== '' && isset($visits[$editKey]) === true && (string)($visits[$editKey]['st'] ?? '') === 'Scheduled') {
    $editRow = $visits[$editKey];
}

page_start('Visits', 'visits');
?>
<div class="top"><div><h1>Vis<em>its</em></h1><p class="sub">Members' scheduled gym days.</p></div></div>

<?php if ($editRow !== null): $em = $members[$editRow['mid'] ?? ''] ?? null; ?>
<form class="card" method="post" style="margin-top:16px">
  <?= csrf_field() ?><input type="hidden" name="action" value="edit"><input type="hidden" name="key" value="<?= e($editKey) ?>">
  <div class="t">Reschedule visit · <?= full_name($em) ?></div>
  <div class="f2" style="grid-template-columns:1fr 1fr auto auto;align-items:end">
    <div><label for="edate">Date</label><input id="edate" name="date" type="date" min="<?= today() ?>" value="<?= e((string)$editRow['date']) ?>" required></div>
    <div><label for="eslot">Time</label><select id="eslot" name="slot">
      <?php foreach (cfg('slots') as $s): ?><option<?= $s === ($editRow['slot'] ?? '') ? ' selected' : '' ?>><?= e($s) ?></option><?php endforeach; ?>
    </select></div>
    <a class="btn gh" href="visits.php">Cancel</a>
    <button class="btn">Save</button>
  </div>
</form>
<?php endif; ?>

<form class="card" method="post" style="margin-top:16px">
  <?= csrf_field() ?><input type="hidden" name="action" value="add">
  <div class="t">Schedule a visit</div>
  <div class="f2" style="grid-template-columns:2fr 1fr 1fr auto;align-items:end">
    <div><label for="mid">Member</label><select id="mid" name="mid" required>
      <option value="">Choose a member</option>
      <?php foreach ($members as $mm): ?><option value="<?= e($mm['id']) ?>"><?= full_name($mm) ?> · <?= e($mm['id']) ?></option><?php endforeach; ?>
    </select></div>
    <div><label for="date">Date</label><input id="date" name="date" type="date" min="<?= today() ?>" value="<?= today() ?>" required></div>
    <div><label for="slot">Time</label><select id="slot" name="slot">
      <?php foreach (cfg('slots') as $s): ?><option><?= e($s) ?></option><?php endforeach; ?>
    </select></div>
    <button class="btn">+ Add</button>
  </div>
</form>

<div class="card tw"><table>
  <thead><tr><th>Member</th><th>When</th><th>Status</th><th></th></tr></thead>
  <tbody>
  <?php if (!$visits): ?><tr><td colspan="4" class="m">No visits yet. Schedule one above.</td></tr><?php endif; ?>
  <?php foreach ($visits as $key => $v):
      $st = $v['st'] ?? 'Scheduled';
      if ($st === 'Scheduled' && ($v['date'] ?? '') < today()) $st = 'Missed';
      $pill = $st === 'Scheduled' ? '<span class="pill">Scheduled</span>'
            : ($st === 'Checked in' ? '<span class="pill ok">Checked in</span>' : '<span class="pill bad">' . e($st) . '</span>');
      $mm = $members[$v['mid'] ?? ''] ?? null;
      $ini = $mm ? strtoupper(mb_substr((string)($mm['fn'] ?? '?'), 0, 1) . mb_substr((string)($mm['ln'] ?? ''), 0, 1)) : '?';
  ?>
    <tr>
      <td><div class="row nb"><div class="av"><?= e($ini) ?></div><div><b><?= full_name($mm) ?></b><div class="m mono"><?= e($v['mid'] ?? '') ?></div></div></div></td>
      <td><?= fmt_date($v['date'] ?? null, 'D, M j') ?> · <?= e($v['slot'] ?? '') ?></td>
      <td><?= $pill ?></td>
      <td style="text-align:right;white-space:nowrap">
        <?php if ($st === 'Scheduled'): ?>
          <form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="in"><input type="hidden" name="key" value="<?= e($key) ?>"><button class="btn sm">Check in</button></form>
          <a class="btn gh sm" href="visits.php?e=<?= urlencode($key) ?>">Edit</a>
          <form method="post" class="inline" data-confirm="Cancel this visit?"><?= csrf_field() ?><input type="hidden" name="action" value="x"><input type="hidden" name="key" value="<?= e($key) ?>"><button class="btn gh sm">Cancel</button></form>
        <?php endif; ?>
        <?php if (is_admin()): ?>
          <form method="post" class="inline" data-confirm="Delete this visit record for good?"><?= csrf_field() ?><input type="hidden" name="action" value="del"><input type="hidden" name="key" value="<?= e($key) ?>"><button class="btn gh sm">Delete</button></form>
        <?php endif; ?>
      </td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>
<?php page_end();
