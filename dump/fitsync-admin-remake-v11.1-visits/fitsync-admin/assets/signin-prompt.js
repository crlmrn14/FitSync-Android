// FitSync Admin - "Are you signing in?" prompt. Runs on every admin page of a signed-in device:
// when someone enters this account's password on another screen and chooses "Tap Yes on your phone or tablet",
// this pop-up appears here with the same number. Yes lets that sign-in continue; No blocks it.
(function () {
  var me = document.currentScript;
  var csrf = me ? me.getAttribute('data-csrf') : '';
  if (!csrf || !window.fetch) return;
  var open = false;

  function post(id, yes) {
    var b = new URLSearchParams();
    b.set('csrf', csrf); b.set('id', id); b.set('answer', yes ? 'yes' : 'no');
    return fetch('signin_prompt.php', { method: 'POST', credentials: 'same-origin', body: b });
  }

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text) n.textContent = text;
    return n;
  }

  function show(it) {
    open = true;
    var dim = el('div', 'dim'), box = el('div', 'modal v4');
    dim.setAttribute('role', 'alertdialog'); dim.setAttribute('aria-modal', 'true');
    box.appendChild(el('div', 't', 'Are you signing in?'));
    var p = el('p', 'm', 'Someone entered your password on another screen. Tap Yes only if this number matches the one shown there.');
    p.style.margin = '10px 0 4px';
    box.appendChild(p);
    var n = el('div', 't', String(it.num));
    n.style.cssText = 'font-size:56px;color:var(--yel);letter-spacing:4px;margin:6px 0 2px';
    box.appendChild(n);
    var when = new Date(it.at * 1000).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
    var d = el('p', 'm', when + ' · IP ' + it.ip);
    box.appendChild(d);
    var yes = el('button', 'btn', 'Yes, it’s me'), no = el('button', 'btn gh', 'No, it’s not me');
    yes.type = 'button'; no.type = 'button';
    yes.style.width = '100%'; no.style.width = '100%';
    var done = function (ans) {
      yes.disabled = no.disabled = true;
      post(it.id, ans).then(function () { dim.remove(); open = false; if (window.fsSay) window.fsSay(ans ? 'Sign-in approved' : 'Sign-in blocked', ans ? 0 : 1); })
        .catch(function () { dim.remove(); open = false; });
    };
    yes.addEventListener('click', function () { done(true); });
    no.addEventListener('click', function () { done(false); });
    box.appendChild(yes); box.appendChild(no);
    dim.appendChild(box);
    document.body.appendChild(dim);
    yes.focus();
  }

  function poll() {
    if (open || document.hidden) return;
    fetch('signin_prompt.php', { credentials: 'same-origin', cache: 'no-store' })
      .then(function (r) { if (r.status === 401) { clearInterval(timer); return null; } return r.ok ? r.json() : null; })
      .then(function (d) { if (d && d.items && d.items.length) show(d.items[0]); })
      .catch(function () {});
  }
  var timer = setInterval(poll, 4000);
  document.addEventListener('visibilitychange', function () { if (!document.hidden) poll(); });
})();
