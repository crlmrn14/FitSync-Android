// Toast (flash message): slides away after a few seconds
(function () {
  var t = document.getElementById('toast');
  if (t) setTimeout(function () { t.classList.add('hide'); }, 3800);
})();

// Notification bell
(function () {
  var b = document.getElementById('bell'), p = document.getElementById('np');
  if (!b || !p) return;
  b.addEventListener('click', function () {
    var on = p.classList.toggle('on');
    b.setAttribute('aria-expanded', on ? 'true' : 'false');
  });
  document.addEventListener('click', function (e) {
    if (!e.target.closest('#np') && !e.target.closest('#bell')) { p.classList.remove('on'); b.setAttribute('aria-expanded', 'false'); }
  });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') p.classList.remove('on'); });
})();

// Confirm dialogs: <form data-confirm="Are you sure?">
document.addEventListener('submit', function (e) {
  var m = e.target.getAttribute('data-confirm');
  if (m && !confirm(m)) e.preventDefault();
});

// Auto-submit: <select data-autosubmit>  (CSP blocks inline onchange handlers)
document.querySelectorAll('[data-autosubmit]').forEach(function (el) {
  el.addEventListener('change', function () { el.form.submit(); });
});

// Clickable table rows: <tr data-href="member.php?id=...">
document.querySelectorAll('tr[data-href]').forEach(function (r) {
  var go = function () { location.href = r.dataset.href; };
  r.addEventListener('click', function (e) { if (!e.target.closest('a,button,form')) go(); });
  r.addEventListener('keydown', function (e) { if (e.key === 'Enter') go(); });
});

// 2-step verification pop-up
(function () {
  var code = document.getElementById('otp');
  if (!code) return;
  var verify = document.getElementById('otp-verify');
  var sync = function () {
    code.value = code.value.replace(/\D/g, '').slice(0, 6);
    verify.disabled = code.value.length !== 6;
  };
  code.addEventListener('input', sync);
  code.addEventListener('paste', function () { setTimeout(sync, 0); });
  sync();
  code.focus();

  // "Resend Code" cool-down
  var rs = document.getElementById('otp-resend');
  if (rs) {
    var left = parseInt(rs.getAttribute('data-wait') || '0', 10), label = rs.getAttribute('data-label') || 'Resend Code';
    var tick = function () {
      if (left > 0) { rs.disabled = true; rs.textContent = label + ' (' + left + 's)'; left--; setTimeout(tick, 1000); }
      else { rs.disabled = false; rs.textContent = label; }
    };
    tick();
  }
  // Esc closes the pop-up (same as the X button)
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') { var x = document.getElementById('otp-close'); if (x) x.click(); }
  });
})();

// ---- Walk-ins: toast, alarm, styled confirm, live timers (every page) ----
window.fsSay = function (text, isErr) {
  var old = document.querySelector('.toast.js');
  if (old !== null) { old.remove(); }
  var t = document.createElement('div');
  t.className = 'toast js' + (isErr === 1 ? ' err' : '');
  t.setAttribute('role', 'status');
  t.textContent = text;
  document.body.appendChild(t);
  setTimeout(function () { t.classList.add('hide'); }, 3800);
  setTimeout(function () { t.remove(); }, 4400);
};

window.fsBeep = function () {
  try {
    var a = new (window.AudioContext || window.webkitAudioContext)();
    [0, 0.3, 0.6].forEach(function (d) {
      var o = a.createOscillator(), g = a.createGain();
      o.connect(g); g.connect(a.destination);
      o.frequency.value = 880; g.gain.value = 0.15;
      o.start(a.currentTime + d); o.stop(a.currentTime + d + 0.18);
    });
  } catch (err) { /* sound is optional */ }
};

// Styled confirm pop-up. <form data-ask="Remove this?" data-yes="Yes, remove">
window.fsAsk = function (text, yesLabel, onYes) {
  var dim = document.createElement('div');
  dim.className = 'dim';
  var box = document.createElement('div');
  box.className = 'modal v4';
  var t = document.createElement('div');
  t.className = 't';
  t.textContent = text;
  var two = document.createElement('div');
  two.className = 'two';
  two.style.marginTop = '18px';
  var no = document.createElement('button');
  no.type = 'button'; no.className = 'btn gh'; no.textContent = 'Cancel';
  var yes = document.createElement('button');
  yes.type = 'button'; yes.className = 'btn red'; yes.style.margin = '0'; yes.textContent = yesLabel;
  var close = function () { dim.remove(); };
  no.addEventListener('click', close);
  yes.addEventListener('click', function () { close(); onYes(); });
  dim.addEventListener('click', function (e) { if (e.target === dim) { close(); } });
  document.addEventListener('keydown', function esc(e) {
    if (e.key === 'Escape') { close(); document.removeEventListener('keydown', esc); }
  });
  two.appendChild(no); two.appendChild(yes);
  box.appendChild(t); box.appendChild(two);
  dim.appendChild(box);
  document.body.appendChild(dim);
  yes.focus();
};

document.addEventListener('submit', function (e) {
  var q = e.target.getAttribute('data-ask');
  if (q === null) { return; }
  e.preventDefault();
  var form = e.target;
  window.fsAsk(q, form.getAttribute('data-yes') || 'Yes, remove', function () { form.submit(); });
});

// Live countdowns: <b data-cd="WALK-0001">. The server sends who is running in #wk-feed.
(function () {
  var feedEl = document.getElementById('wk-feed');
  if (feedEl === null) { return; }
  var start = Date.now();
  var ends = {};
  // Add every running walk-in the server lists. Each one gets its OWN end time (now + ITS remaining seconds),
  // so a person who checks in later starts from the full time and never shares an earlier person's clock.
  var load = function () {
    var feed = [];
    try { feed = JSON.parse(feedEl.getAttribute('data-feed') || '[]'); } catch (err) { feed = []; }
    var now = Date.now();
    feed.forEach(function (w) {
      if (ends[w.id] === undefined) { ends[w.id] = { end: now + w.rem * 1000, name: w.name, warned: 0, done: 0 }; }
    });
  };
  load();

  var fmt = function (s) {
    var h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
    var out = '';
    if (h > 0) { out = h + ':'; }
    return out + String(m).padStart(2, '0') + ':' + String(sec).padStart(2, '0');
  };
  var left = function (id) { return Math.max(0, Math.ceil((ends[id].end - Date.now()) / 1000)); };
  var seen = function (id) {
    try { return sessionStorage.getItem('wk5:' + id) === '1'; } catch (err) { return false; }
  };
  var mark = function (id) {
    try { sessionStorage.setItem('wk5:' + id, '1'); } catch (err) { /* ignore */ }
  };

  var tick = function () {
    load();                                   // pick up check-ins that appeared after the page loaded
    document.querySelectorAll('[data-cd]').forEach(function (el) {
      var id = el.getAttribute('data-cd');
      if (ends[id] !== undefined) { el.textContent = fmt(left(id)); }
    });
    Object.keys(ends).forEach(function (id) {
      var w = ends[id], r = left(id);
      if (r <= 0 && w.done === 0) {
        w.done = 1;
        window.fsSay('Time is up: ' + w.name + ' (' + id + ') has finished their session.', 1);
        window.fsBeep();
        setTimeout(function () { location.reload(); }, 2200);   // the server closes the session on reload
      } else if (r > 0 && r <= 300 && w.warned === 0) {
        w.warned = 1;
        if (seen(id) === false) { mark(id); window.fsSay(w.name + ' has 5 minutes left.', 0); }
      }
    });
  };
  setInterval(tick, 1000);
  tick();
})();

// New Year theme: countdown shown in the sidebar (Appearance page > Extras > Seasonal ambience)
(function () {
  var els = document.querySelectorAll('.fs-cd');
  if (!els.length) return;
  function p(n) { return (n < 10 ? '0' : '') + n; }
  function tick() {
    var d = Math.max(0, new Date(new Date().getFullYear() + 1, 0, 1) - new Date());
    var s = Math.floor(d / 864e5) + 'd ' + p(Math.floor(d / 36e5) % 24) + ':' + p(Math.floor(d / 6e4) % 60) + ':' + p(Math.floor(d / 1e3) % 60);
    els.forEach(function (e) { e.textContent = s; });
  }
  tick();
  setInterval(tick, 1000);
})();
