<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';
require_admin();

/* ---------------- data ---------------- */
$members = members();
$users = [];
foreach (fetch('users') as $docId => $u) {
    if (is_array($u)) $users[(string)$docId] = $u;
}
$faces = faces_all();
$need = face_need_consent();

$rows = [];
$cnt = ['ok' => 0, 'stale' => 0, 'none' => 0, 'nophoto' => 0, 'noconsent' => 0];
foreach ($members as $m) {
    $u = $users[$m['doc']] ?? [];
    $photo = face_photo_from_user($u);
    $fd = $faces[$m['id']] ?? null;
    $appConsent = face_app_consent($u);                       // true / false = the member's switch in the app, null = never set
    $consent = face_has_consent($m['id'], is_array($fd) ? $fd : null, $u);
    $state = face_state($fd, $photo);
    $ready = ($state === 'none' || $state === 'stale') && (!$need || $consent);
    if ($state === 'ok') $cnt['ok']++;
    elseif ($state === 'stale') $cnt['stale']++;
    elseif ($state === 'nophoto') $cnt['nophoto']++;
    else $cnt['none']++;
    if ($need && !$consent && $state !== 'nophoto') $cnt['noconsent']++;
    $rows[] = ['m' => $m, 'state' => $state, 'consent' => $consent, 'app' => $appConsent, 'hash' => face_photo_hash($photo),
               'ready' => $ready, 'at' => (int)($fd['at'] ?? 0)];
}
usort($rows, fn($a, $b) => strcmp(strtolower($a['m']['fn'] . $a['m']['ln']), strtolower($b['m']['fn'] . $b['m']['ln'])));
$readyCount = count(array_filter($rows, fn($r) => $r['ready']));

$pill = function (string $s): string {
    return match ($s) {
        'ok'      => '<span class="pill ok">Enrolled</span>',
        'stale'   => '<span class="pill">Picture changed</span>',
        'none'    => '<span class="pill gr">Not enrolled</span>',
        default   => '<span class="pill bad">No profile picture</span>',
    };
};

page_start('Face ID', 'face');
?>
<a class="back" href="facecheckin.php">← Face check-in</a>
<div class="top"><div><h1>Face <em>ID</em></h1>
  <p class="sub">Members with an app profile picture can be checked in by face. Enrol their picture here once.</p></div>
  <div><button class="btn" type="button" id="all"<?= $readyCount ? '' : ' disabled' ?>>Enrol all ready (<?= $readyCount ?>)</button></div></div>

<div id="fx" data-csrf="<?= e(csrf()) ?>" hidden></div>

<div class="g g4">
  <div class="card stat hot"><div class="lab">Enrolled</div><div class="big"><?= $cnt['ok'] ?></div></div>
  <div class="card stat<?= $cnt['stale'] ? ' warn' : '' ?>"><div class="lab">Picture changed</div><div class="big"><?= $cnt['stale'] ?></div><div class="m">Enrol again</div></div>
  <div class="card stat"><div class="lab">Not enrolled</div><div class="big"><?= $cnt['none'] ?></div></div>
  <div class="card stat"><div class="lab">No profile picture</div><div class="big"><?= $cnt['nophoto'] ?></div><div class="m">They can still use the QR</div></div>
</div>

<div class="card" style="margin-top:16px">
  <div class="t">Privacy</div>
  <p class="m" style="margin-top:6px">A face template is biometric data, which the Data Privacy Act (RA 10173) treats as sensitive personal information.
    <?= $need ? 'Face ID is only enrolled for members who agreed: tick <b>Consent</b> for each member after they say yes (or let the app save <span class="mono">faceConsent: true</span> on their profile). Removing consent deletes their face data.' : 'Consent is not required by your config.php setting (face_require_consent is false).' ?>
    Only 128 numbers are stored per member, never a copy of the picture, and only the server can read them.</p>
  <div class="prog" id="prog" hidden><i></i></div>
  <p class="m" id="state" style="margin-top:8px"></p>
</div>

<div class="card tw"><table>
  <thead><tr><th>Member</th><th>Picture</th><th>Consent</th><th>Face ID</th><th></th></tr></thead>
  <tbody>
  <?php if (!$rows): ?><tr><td colspan="5" class="m">No members yet.</td></tr><?php endif; ?>
  <?php foreach ($rows as $r): $m = $r['m']; $ini = strtoupper(mb_substr($m['fn'] ?: '?', 0, 1) . mb_substr($m['ln'], 0, 1)); ?>
    <tr data-id="<?= e($m['id']) ?>" data-hash="<?= e($r['hash']) ?>" data-name="<?= e(trim($m['fn'] . ' ' . $m['ln'])) ?>" data-ready="<?= $r['ready'] ? '1' : '0' ?>">
      <td><b><?= full_name($m) ?></b><div class="m mono"><?= e($m['id']) ?></div></td>
      <td><?php if ($r['state'] === 'nophoto'): ?><div class="th"><?= e($ini) ?></div><?php else: ?><img class="th" data-ini="<?= e($ini) ?>" src="face_photo.php?id=<?= urlencode($m['id']) ?>" alt="" loading="lazy"><?php endif; ?></td>
      <td><?php if ($r['app'] === true): ?><span class="pill ok">From app</span>
          <?php elseif ($r['app'] === false): ?><span class="pill bad">Off in app</span>
          <?php elseif ($r['consent']): ?><span class="pill ok">Agreed</span> <button class="btn gh sm" data-act="withdraw" type="button">Withdraw</button>
          <?php elseif ($need): ?><button class="btn gh sm" data-act="consent" type="button">Record consent</button>
          <?php else: ?><span class="m">Not required</span><?php endif; ?></td>
      <td><span data-pill><?= $pill($r['state']) ?></span><div class="m" data-msg><?= $r['app'] === false && $r['state'] !== 'none' && $r['state'] !== 'nophoto' ? 'Not used: member turned it off in the app' : ($r['at'] ? 'Enrolled ' . e(date('M j, Y', $r['at'])) : '') ?></div></td>
      <td style="text-align:right;white-space:nowrap">
        <?php if ($r['state'] !== 'nophoto'): ?><button class="btn sm" data-act="enroll" type="button"<?= ($need && !$r['consent']) ? ' disabled title="Record consent first"' : '' ?>><?= $r['state'] === 'ok' ? 'Re-enrol' : 'Enrol' ?></button><?php endif; ?>
        <?php if ($r['state'] === 'ok' || $r['state'] === 'stale'): ?><button class="btn gh sm" data-act="remove" type="button" style="color:var(--bad)">Delete</button><?php endif; ?>
      </td>
    </tr>
  <?php endforeach; ?>
  </tbody>
</table></div>

<p class="m" style="margin-top:12px">No picture showing for someone who has one? The site looks for the picture in these fields of the member's app profile: <span class="mono"><?= e(implode(', ', face_photo_fields())) ?></span>. If your app uses another name, set <span class="mono">face_photo_fields</span> in config.php.</p>

<script src="assets/face-api.min.js"></script>
<script src="assets/face.js?v=<?= (int)@filemtime(__DIR__ . '/assets/face.js') ?>"></script>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var csrf = document.getElementById('fx').getAttribute('data-csrf');
  var state = document.getElementById('state'), prog = document.getElementById('prog');
  var busy = false;

  document.querySelectorAll('img.th').forEach(function (im) {
    im.addEventListener('error', function () {
      var d = document.createElement('div'); d.className = 'th'; d.textContent = im.getAttribute('data-ini') || '?';
      im.title = 'The picture could not be loaded'; im.replaceWith(d);
    });
  });

  function setRow(tr, pill, msg) {
    tr.querySelector('[data-pill]').innerHTML = pill;
    tr.querySelector('[data-msg]').textContent = msg || '';
  }
  var P = {
    ok: '<span class="pill ok">Enrolled</span>', bad: '<span class="pill bad">Failed</span>',
    work: '<span class="pill">Working…</span>'
  };

  // Turn the member's profile picture into a face template and save it
  async function enroll(tr) {
    var id = tr.getAttribute('data-id');
    setRow(tr, P.work, 'Loading picture…');
    await FitFace.load();
    var img = new Image();
    img.src = 'face_photo.php?id=' + encodeURIComponent(id) + '&t=' + Date.now();
    try { await img.decode(); } catch (e) { setRow(tr, P.bad, 'The picture could not be loaded.'); return false; }
    var found = await FitFace.detect(img, 512, 0.4);
    if (found.length === 0) { setRow(tr, P.bad, 'No face found in the picture.'); return false; }
    found.sort(function (a, b) { return b.detection.box.width - a.detection.box.width; });
    if (found.length > 1 && found[1].detection.box.width > found[0].detection.box.width * 0.6) { setRow(tr, P.bad, 'More than one face in the picture.'); return false; }
    if (found[0].detection.box.width < 70) { setRow(tr, P.bad, 'The face is too small in the picture.'); return false; }
    if (found[0].detection.score < 0.6) { setRow(tr, P.bad, 'The face is not clear enough.'); return false; }
    var r = await FitFace.post('face_enroll.php', { csrf: csrf, act: 'enroll', id: id, h: tr.getAttribute('data-hash'), d: JSON.stringify(Array.from(found[0].descriptor)) });
    if (!r.ok) { setRow(tr, P.bad, r.msg); return false; }
    setRow(tr, P.ok, 'Enrolled just now');
    tr.setAttribute('data-ready', '0');
    return true;
  }

  document.addEventListener('click', async function (e) {
    var b = e.target.closest('button[data-act]');
    if (!b || busy) return;
    var tr = b.closest('tr'), act = b.getAttribute('data-act'), id = tr.getAttribute('data-id'), name = tr.getAttribute('data-name');
    if (act === 'enroll') {
      busy = true; b.disabled = true;
      try { await enroll(tr); } catch (err) { setRow(tr, P.bad, 'Face models could not load: ' + err.message); }
      busy = false; b.disabled = false;
      return;
    }
    var text = { consent: 'Confirm that ' + name + ' agreed to be checked in by face recognition.',
                 withdraw: 'Withdraw consent for ' + name + '? Their face data is deleted.',
                 remove: 'Delete the face data of ' + name + '?' }[act];
    if (!confirm(text)) return;
    busy = true;
    var body = { csrf: csrf, id: id, act: act === 'remove' ? 'remove' : 'consent' };
    if (act !== 'remove') body.on = act === 'consent' ? '1' : '0';
    var r = await FitFace.post('face_enroll.php', body);
    busy = false;
    if (r.ok) location.reload(); else alert(r.msg);
  });

  document.getElementById('all').addEventListener('click', async function () {
    if (busy) return;
    var list = Array.prototype.filter.call(document.querySelectorAll('tr[data-ready="1"]'), function (t) { return true; });
    if (!list.length) return;
    busy = true; this.disabled = true; prog.hidden = false;
    var done = 0, okc = 0, bar = prog.firstElementChild;
    try {
      state.textContent = 'Loading face models (first time takes a few seconds)…';
      await FitFace.load();
      for (var i = 0; i < list.length; i++) {
        state.textContent = 'Enrolling ' + (i + 1) + ' of ' + list.length + ': ' + list[i].getAttribute('data-name');
        if (await enroll(list[i])) okc++;
        done++; bar.style.width = Math.round(done / list.length * 100) + '%';
      }
      state.textContent = 'Done: ' + okc + ' enrolled, ' + (list.length - okc) + ' need attention (see the rows).';
    } catch (err) { state.textContent = 'Stopped: ' + err.message; }
    busy = false;
  });
})();
</script>
<?php page_end();
