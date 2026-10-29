/* FitSync Admin - search box above every table (presentation only: rows are hidden or shown, never changed).
   Press "/" to jump to it, Esc to clear. Works with live tables and with the paged tables. */
(function () {
  var cards = Array.prototype.filter.call(document.querySelectorAll('main .card.tw'), function (c) { return c.querySelector('table'); });
  if (!cards.length) return;
  var ICON = '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>';
  var first = null;

  cards.forEach(function (card, n) {
    var table = card.querySelector('table'), body = table.tBodies[0];
    if (!body) return;
    var bar = document.createElement('div'); bar.className = 'tbar';
    var prev = card.previousElementSibling;
    card.parentNode.insertBefore(bar, card);
    if (prev && prev.classList.contains('chips')) bar.appendChild(prev);

    var box = document.createElement('div'); box.className = 'ts';
    var id = 'ts' + n;
    box.innerHTML = ICON + '<input type="search" id="' + id + '" placeholder="Search this table…" aria-label="Search this table" autocomplete="off" spellcheck="false" maxlength="80">' +
      '<button type="button" class="tsx" aria-label="Clear search" hidden>×</button><kbd aria-hidden="true">/</kbd>';
    bar.appendChild(box);
    var input = box.querySelector('input'), clear = box.querySelector('.tsx');
    var none = document.createElement('p'); none.className = 'm tnone'; none.hidden = true;
    table.parentNode.insertBefore(none, table.nextSibling);
    if (!first) first = input;

    var busy = false;
    function run() {
      var q = input.value.trim().toLowerCase(), words = q ? q.split(/\s+/) : [], rows = Array.prototype.slice.call(body.rows), shown = 0, real = 0;
      rows.forEach(function (r) {
        if (r.querySelector('td[colspan]')) return;            // "nothing here yet" rows stay as they are
        real++;
        var t = (r.textContent || '').toLowerCase().replace(/\s+/g, ' '), ok = words.every(function (w) { return t.indexOf(w) > -1; });
        if (ok) { shown++; delete r.dataset.nm; } else { r.dataset.nm = '1'; }
      });
      if (!(window.fsPager && window.fsPager.refresh(card))) {
        rows.forEach(function (r) { r.hidden = r.dataset.nm === '1'; });
      }
      clear.hidden = !q; box.classList.toggle('has', !!q);
      none.hidden = !(q && real > 0 && shown === 0);
      none.textContent = 'No rows match “' + input.value.trim() + '”.';
    }
    input.addEventListener('input', run);
    clear.addEventListener('click', function () { input.value = ''; run(); input.focus(); });
    input.addEventListener('keydown', function (e) { if (e.key === 'Escape' && input.value) { input.value = ''; run(); e.stopPropagation(); } });
    // live tables swap their rows in the background: filter the new rows too
    if (window.MutationObserver) new MutationObserver(function () { if (busy || !input.value.trim()) return; busy = true; run(); busy = false; }).observe(body, { childList: true });
  });

  document.addEventListener('keydown', function (e) {
    if (e.key !== '/' || e.ctrlKey || e.metaKey || e.altKey || !first) return;
    var a = document.activeElement, t = a && a.tagName;
    if (t === 'INPUT' || t === 'SELECT' || t === 'TEXTAREA' || (a && a.isContentEditable)) return;
    e.preventDefault(); first.focus(); first.select();
  });
  window.dispatchEvent(new Event('resize'));
})();
