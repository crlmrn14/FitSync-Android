<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

$enabled = face_enabled();
$auto = face_auto();
$enrolled = count(face_templates());

page_start('Face check-in', 'face');
?>
<div class="top"><div><h1>Face <em>check-in</em></h1>
  <p class="sub">Members with a Face ID are checked in the moment the camera recognises them.</p></div>
  <div style="display:flex;gap:8px;flex-wrap:wrap">
    <a class="btn gh" href="checkins.php">QR check-in</a>
    <?php if (is_admin()): ?><a class="btn gh" href="faces.php">Manage Face ID</a><?php endif; ?>
  </div></div>

<?php if (!$enabled): ?>
  <div class="card" style="margin-top:16px"><div class="t">Turned off</div><p class="m">Face check-in is disabled in config.php (<span class="mono">face_enabled</span>).</p></div>
<?php else: ?>
<div id="fx" data-csrf="<?= e(csrf()) ?>" data-auto="<?= $auto ? '1' : '0' ?>" hidden></div>

<div class="g g2" style="align-items:start">
  <div class="card">
    <div class="facebox" id="box">
      <video id="vid" autoplay playsinline muted></video><canvas id="ov"></canvas>
      <div class="off" id="off">Camera is off</div>
      <div class="hint" id="hint"></div>
    </div>
    <div class="acts" style="justify-content:center;margin-top:16px"><button class="btn" type="button" id="cam">Start camera</button></div>
    <p class="m" id="st" style="text-align:center;margin-top:8px"></p>
    <div id="res" class="fres" hidden>
      <img id="rph" alt="" hidden><div class="fph" id="rin" hidden></div>
      <div class="grow"><div class="nm" id="rnm"></div><div id="rms" class="m" style="margin-top:4px;font-size:15px"></div>
        <div class="acts" id="rac" style="justify-content:flex-start;margin-top:10px" hidden>
          <button class="btn" type="button" id="yes">Check in</button><button class="btn gh" type="button" id="no">Not them</button></div></div>
    </div>
  </div>

  <div class="card">
    <div class="t">How it works</div>
    <div class="kv"><div class="m">Mode</div><?= $auto ? '<b>Instant</b>: a recognised face is checked in straight away.' : '<b>Confirm</b>: the desk sees the member\'s photo and presses Check in.' ?></div>
    <div class="kv"><div class="m">Enrolled faces</div><b><?= $enrolled ?></b> member<?= $enrolled === 1 ? '' : 's' ?><?= $enrolled === 0 ? ' · ' . (is_admin() ? '<a href="faces.php"><u>enrol members</u></a>' : 'ask an admin to enrol members') : '' ?></div>
    <div class="kv"><div class="m">Check-out</div>Face check-in only checks people <b>in</b>. Check out with the member QR on the Check-ins page.</div>
    <div class="kv"><div class="m">Tips</div>One person at a time, face the camera, good light, stand about an arm's length away. A member who is not recognised can always use the QR code.</div>
    <div class="t" style="margin-top:18px">This session</div>
    <div id="log"><p class="m" style="margin-top:8px" id="none">Nothing yet.</p></div>
  </div>
</div>

<script src="assets/face-api.min.js"></script>
<script src="assets/face.js?v=<?= (int)@filemtime(__DIR__ . '/assets/face.js') ?>"></script>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var $ = function (i) { return document.getElementById(i); };
  var csrf = $('fx').getAttribute('data-csrf'), AUTO = $('fx').getAttribute('data-auto') === '1';
  var vid = $('vid'), ov = $('ov'), box = $('box'), hint = $('hint'), st = $('st');
  var stream = null, running = false, buf = [], busy = false, needLeave = false, lastSeen = 0, holdUntil = 0, pending = null, recent = {};
  var NEEDED = 3;                      // consecutive clear frames of the same face before asking the server

  function look(cls, text) { box.className = 'facebox on' + (cls ? ' ' + cls : ''); hint.textContent = text || ''; }
  function beep(ok) {
    try {
      var a = new (window.AudioContext || window.webkitAudioContext)(), o = a.createOscillator(), g = a.createGain();
      o.frequency.value = ok ? 880 : 220; g.gain.value = 0.08; o.connect(g); g.connect(a.destination); o.start(); o.stop(a.currentTime + (ok ? 0.12 : 0.3));
    } catch (e) {}
  }

  function show(cls, name, msg, photo, ask) {
    var r = $('res'); r.hidden = false; r.className = 'fres ' + cls;
    $('rnm').textContent = name || ''; $('rms').textContent = msg || '';
    var im = $('rph'), ini = $('rin');
    if (photo) {
      im.hidden = false; ini.hidden = true; im.src = photo + '&t=' + Date.now();
      im.onerror = function () { im.hidden = true; ini.hidden = false; ini.textContent = (name || '?').trim().charAt(0).toUpperCase(); };
    } else { im.hidden = true; ini.hidden = false; ini.textContent = '?'; }
    $('rac').hidden = !ask;
  }

  function addLog(name, msg, ok) {
    var n = $('none'); if (n) n.remove();
    var d = document.createElement('div'); d.className = 'row';
    var t = new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
    d.innerHTML = '<div class="av">' + (ok ? '✓' : '!') + '</div><div class="grow"><b></b><div class="m"></div></div>';
    d.querySelector('b').textContent = name; d.querySelector('.m').textContent = t + ' · ' + msg;
    var l = $('log'); l.insertBefore(d, l.firstChild);
    while (l.children.length > 12) l.removeChild(l.lastChild);
  }

  async function ask(desc) {
    busy = true; look('wait', 'Checking…');
    var r;
    try { r = await FitFace.post('face_match.php', { csrf: csrf, act: AUTO ? 'auto' : 'identify', d: JSON.stringify(desc) }); }
    catch (e) { r = { ok: false, msg: 'Could not reach the server.' }; }
    busy = false;
    holdUntil = Date.now() + 4000; needLeave = true;

    if (!r.ok) { look('bad', ''); show('bad', 'Problem', r.msg); beep(false); return; }
    if (!r.match) { look('bad', 'Not recognised'); show('bad', 'Not recognised', r.msg + ' Use the QR code instead.'); beep(false); return; }
    if (r.pending) {                                         // confirm mode: the desk decides
      pending = r; look('wait', 'Is this ' + r.name + '?');
      show('wait', r.name, 'Compare with the person at the camera.', r.photo, true); return;
    }
    var prev = recent[r.id];
    recent[r.id] = Date.now();
    if (!r.checkedIn && prev && Date.now() - prev < 60000) { look('', ''); return; }   // still standing there: do not repeat the warning
    look(r.checkedIn ? 'ok' : 'bad', r.checkedIn ? '✓ ' + r.name : r.name);
    show(r.checkedIn ? 'ok' : 'bad', r.name, r.msg, r.photo, false);
    addLog(r.name, r.checkedIn ? 'checked in' : r.msg, r.checkedIn);
    beep(r.checkedIn);
  }

  $('yes').addEventListener('click', async function () {
    if (!pending) return;
    var p = pending; pending = null; $('rac').hidden = true;
    var r = await FitFace.post('face_match.php', { csrf: csrf, act: 'confirm', id: p.id });
    recent[p.id] = Date.now();
    look(r.checkedIn ? 'ok' : 'bad', r.checkedIn ? '✓ ' + p.name : p.name);
    show(r.checkedIn ? 'ok' : 'bad', p.name, r.msg || '', p.photo, false);
    addLog(p.name, r.checkedIn ? 'checked in' : (r.msg || 'not checked in'), !!r.checkedIn);
    beep(!!r.checkedIn); holdUntil = Date.now() + 4000; needLeave = true;
  });
  $('no').addEventListener('click', function () { pending = null; $('res').hidden = true; holdUntil = Date.now() + 3000; needLeave = true; look('', ''); });

  async function loop() {
    if (!running) return;
    var t0 = Date.now();
    try {
      var faces = await FitFace.detect(vid, 320, 0.55);
      ov.width = vid.videoWidth; ov.height = vid.videoHeight;
      var c = ov.getContext('2d'); c.clearRect(0, 0, ov.width, ov.height);
      faces.sort(function (a, b) { return b.detection.box.width - a.detection.box.width; });
      var f = faces[0], now = Date.now();

      if (!f) {
        buf = [];
        if (!lastSeen) lastSeen = now;
        if (now - lastSeen > 1500) { needLeave = false; if (!pending && !busy && now > holdUntil) { look('', 'Look at the camera'); } }
      } else {
        lastSeen = 0;
        var b = f.detection.box;
        c.strokeStyle = '#FFE600'; c.lineWidth = 4; c.strokeRect(b.x, b.y, b.width, b.height);
        var frac = b.width / vid.videoWidth;
        if (pending || busy || now < holdUntil) { /* showing a result */ }
        else if (needLeave && now - holdUntil < 12000) { look('', 'Thank you. Next person, please.'); buf = []; }
        else if (faces.length > 1 && faces[1].detection.box.width > b.width * 0.7) { buf = []; look('wait', 'One person at a time'); }
        else if (frac < 0.2) { buf = []; look('wait', 'Come a little closer'); }
        else if (f.detection.score < 0.6) { buf = []; look('wait', 'Hold still'); }
        else {
          needLeave = false;
          if (buf.length && FitFace.dist(buf[0], f.descriptor) > 0.4) buf = [];     // a different face: start over
          buf.push(Array.from(f.descriptor));
          look('wait', 'Hold still…');
          if (buf.length >= NEEDED) {
            var probe = FitFace.mean(buf); buf = [];
            ask(probe);
          }
        }
      }
    } catch (e) { st.textContent = 'Face detection error: ' + e.message; }
    setTimeout(loop, Math.max(60, 220 - (Date.now() - t0)));
  }

  async function start() {
    var btn = $('cam');
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { st.textContent = 'This browser cannot open the camera. Use HTTPS or localhost.'; return; }
    btn.disabled = true; st.textContent = 'Loading face models (first time takes a few seconds)…';
    try {
      await FitFace.load();
      stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user', width: { ideal: 960 }, height: { ideal: 720 } }, audio: false });
    } catch (e) {
      btn.disabled = false;
      st.textContent = e && e.name === 'NotAllowedError' ? 'Camera permission was denied.' : 'Could not start: ' + (e && e.message ? e.message : e);
      return;
    }
    vid.srcObject = stream; await vid.play();
    running = true; buf = []; lastSeen = 0; holdUntil = 0; needLeave = false;
    box.className = 'facebox on'; btn.textContent = 'Stop camera'; btn.disabled = false; st.textContent = '';
    look('', 'Look at the camera'); loop();
  }
  function stop() {
    running = false; if (stream) stream.getTracks().forEach(function (t) { t.stop(); }); stream = null; vid.srcObject = null;
    box.className = 'facebox'; hint.textContent = ''; $('cam').textContent = 'Start camera'; st.textContent = '';
    ov.getContext('2d').clearRect(0, 0, ov.width, ov.height);
  }
  $('cam').addEventListener('click', function () { running ? stop() : start(); });
  window.addEventListener('pagehide', stop);
})();
</script>
<?php endif; ?>
<?php page_end();
