// FitSync Admin - multi-factor sign-in pop-up + Forgot password.
// Real (talk to the server): the emailed code (form #otp-form), Tap Yes, and Forgot password (fp1-fp4 are real forms).
// UI only: passkey and account recovery ("Try another way").
(function () {
  var dim = document.getElementById('mfa');
  if (!dim) return;
  var pending = dim.getAttribute('data-pending') === '1';
  var title = document.getElementById('mfa-title');
  var back = document.getElementById('mfa-back');
  var X = '<path d="M5 5l14 14M19 5L5 19"/>', ARROW = '<path d="M15 5l-7 7 7 7"/>';
  var stack = [];
  var timers = [];

  function screens() { return dim.querySelectorAll('.mfa-screen'); }

  function show(name, push) {
    var el = dim.querySelector('[data-screen="' + name + '"]');
    if (!el) return;
    if (push !== false) stack.push(name);
    screens().forEach(function (s) { s.hidden = s !== el; });
    title.textContent = el.getAttribute('data-title') || '';
    back.querySelector('svg').innerHTML = stack.length > 1 ? ARROW : X;
    back.setAttribute('aria-label', stack.length > 1 ? 'Back' : 'Close');
    dim.querySelector('.mb').scrollTop = 0;
    var f = el.querySelector('[data-otp] input, input.code, input[type=email], input[type=text]');
    if (f) setTimeout(function () { f.focus(); }, 60);
  }

  function open(name) {
    stack = [];
    dim.hidden = false;
    name = name || 'chooser';
    if (name !== 'chooser' && pending) stack.push('chooser');   // so Back returns to the options
    show(name);
  }

  function close() {
    if (pending) {                         // closing the pop-up cancels the half-finished sign-in (same as before)
      var c = document.getElementById('otp-cancel');
      if (c) { c.submit(); return; }
    }
    dim.hidden = true; stack = [];
    timers.forEach(clearInterval); timers = [];
    var b = document.getElementById('login-btn'); if (b) b.focus();
  }

  function goBack() {
    if (stack.length <= 1) return close();
    stack.pop();
    show(stack[stack.length - 1], false);
  }

  // Preview page only: the Log in button opens the pop-up (nothing is checked)
  var lf = document.getElementById('login-form');
  if (lf) lf.addEventListener('submit', function (e) { e.preventDefault(); open('chooser'); });

  // "Forgot password?" link and any other opener
  document.querySelectorAll('[data-open]').forEach(function (a) {
    a.addEventListener('click', function (e) { e.preventDefault(); open(a.getAttribute('data-open')); });
  });

  back.addEventListener('click', goBack);
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && !dim.hidden) goBack(); });
  dim.addEventListener('mousedown', function (e) { if (e.target === dim && !pending) close(); });

  dim.addEventListener('click', function (e) {
    var t = e.target.closest('[data-go],[data-close],[data-back-login],[data-fake],[data-eye],[data-unavail]');
    if (!t) return;
    if (t.hasAttribute('data-unavail')) note(t);
    else if (t.hasAttribute('data-go')) show(t.getAttribute('data-go'));
    else if (t.hasAttribute('data-close') || t.hasAttribute('data-back-login')) close();
    else if (t.hasAttribute('data-eye')) {
      var i = t.parentNode.querySelector('input');
      i.type = i.type === 'password' ? 'text' : 'password';
    } else if (t.getAttribute('data-fake') === 'resend') cooldown(t);
  });

  // On the real sign-in, the UI-only methods say so instead of silently doing nothing
  function note(btn) {
    var scr = btn.closest('.mfa-screen');
    if (scr.querySelector('.mfa-note')) return;
    var n = document.createElement('p');
    n.className = 'msg bad mfa-note';
    n.setAttribute('role', 'alert');
    n.textContent = 'This sign-in method isn\u2019t set up yet. Go back and choose \u201CGet a verification code\u201D to finish signing in.';
    btn.parentNode.insertBefore(n, btn);
  }

  // Cosmetic "Resend" cooldown for the UI-only screens
  function cooldown(btn) {
    if (btn.disabled) return;
    var label = btn.getAttribute('data-label') || btn.textContent, n = 30;
    btn.disabled = true;
    btn.textContent = 'Sent. Resend in ' + n + 's';
    var id = setInterval(function () {
      n--;
      if (n <= 0) { clearInterval(id); btn.disabled = false; btn.textContent = label; return; }
      btn.textContent = 'Sent. Resend in ' + n + 's';
    }, 1000);
    timers.push(id);
  }

  // The real "Resend code" button keeps the server's wait time
  var rs = document.getElementById('otp-resend');
  if (rs) {
    var left = parseInt(rs.getAttribute('data-wait') || '0', 10), label = rs.getAttribute('data-label') || 'Resend code';
    (function tick() {
      if (left > 0) { rs.disabled = true; rs.textContent = label + ' (' + left + 's)'; left--; setTimeout(tick, 1000); }
      else { rs.disabled = false; rs.textContent = label; }
    })();
  }

  // 6-box code inputs. On the real screen the digits are copied into the hidden field #otp-code.
  dim.querySelectorAll('[data-otp]').forEach(function (box) {
    var ins = Array.prototype.slice.call(box.querySelectorAll('input'));
    var screen = box.closest('.mfa-screen');
    var verify = screen.querySelector('[data-need-otp], #otp-verify');
    var real = screen.querySelector('#otp-code');
    function check() {
      var v = ins.map(function (i) { return i.value; }).join('');
      if (real) real.value = v;
      if (verify) verify.disabled = v.length !== 6;
    }
    ins.forEach(function (inp, k) {
      inp.addEventListener('input', function () {
        inp.value = inp.value.replace(/\D/g, '').slice(0, 1);
        if (inp.value && ins[k + 1]) ins[k + 1].focus();
        check();
      });
      inp.addEventListener('keydown', function (e) {
        if (e.key === 'Backspace' && !inp.value && ins[k - 1]) { ins[k - 1].focus(); ins[k - 1].value = ''; check(); }
      });
      inp.addEventListener('paste', function (e) {
        var d = (e.clipboardData.getData('text') || '').replace(/\D/g, '').slice(0, 6);
        if (!d) return;
        e.preventDefault();
        ins.forEach(function (x, j) { x.value = d[j] || ''; });
        ins[Math.min(d.length, 5)].focus();
        check();
      });
    });
    var ui = screen.querySelector('[data-need-otp]');   // UI-only Verify buttons just close the pop-up
    if (ui) ui.addEventListener('click', function () { if (pending) note(ui); else close(); });
  });

  // Password strength meter (cosmetic)
  var pw = dim.querySelector('[data-pw]');
  if (pw) pw.addEventListener('input', function () {
    var v = pw.value;
    var r = { len: v.length >= 8, mix: /[a-z]/.test(v) && /[A-Z]/.test(v), num: /[\d\W_]/.test(v) };
    dim.querySelectorAll('#req li').forEach(function (li) { li.classList.toggle('ok', !!r[li.getAttribute('data-r')]); });
    var s = (r.len ? 1 : 0) + (r.mix ? 1 : 0) + (r.num ? 1 : 0) + (v.length >= 12 ? 1 : 0);
    if (!v) s = 0;
    document.getElementById('meter').className = 'meter' + (s ? ' s' + s : '');
    document.getElementById('meter-l').textContent = ['Use at least 8 characters', 'Weak', 'Fair', 'Good', 'Strong'][s];
  });

  // Tap Yes: wait for the answer. Approved -> finish the sign-in; declined / expired -> back to the options with a message.
  if (dim.getAttribute('data-poll') === '1' && window.fetch) {
    var busy = false;
    var pt = setInterval(function () {
      if (busy) return;
      busy = true;
      fetch('login.php?poll=1', { credentials: 'same-origin', cache: 'no-store' })
        .then(function (r) { return r.json(); })
        .then(function (d) {
          busy = false;
          if (d.st === 'approved') {
            clearInterval(pt);
            var f = document.getElementById('tap-done-form');
            if (f) f.submit();
          } else if (d.st !== 'pending') {
            clearInterval(pt);
            window.location.href = 'login.php';
          }
        })
        .catch(function () { busy = false; });
    }, 2500);
  }

  // Open straight away: a Forgot password step (reset link / just finished), or a real sign-in waiting for its code
  var now = dim.getAttribute('data-open-now');
  if (now) open(now);
  else if (pending) open(dim.getAttribute('data-start') || 'chooser');
})();
