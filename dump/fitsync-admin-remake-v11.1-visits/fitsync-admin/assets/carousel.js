/* FitSync Admin - carousel layout for Overview, Members, Member form and Payments (presentation only).
   Moves the page's existing blocks into swipeable slides; no data or form logic is touched. */
(function () {
  var main = document.querySelector('body.pg5 main');
  if (!main) return;
  var SKIP = /(^|\s)(bar|m-logo|toast|dim|np)(\s|$)/;
  var head = [], blocks = [], kids = Array.prototype.slice.call(main.children);
  kids.forEach(function (el) {
    var c = el.className || '', t = el.tagName;
    if (t === 'SCRIPT' || t === 'STYLE' || el.id === 'wk-feed' || SKIP.test(c)) return;
    if (/(^|\s)(back|top|chips)(\s|$)/.test(c)) { head.push(el); return; }
    if (el.classList.contains('card') && !el.classList.contains('livecard') && !el.querySelector('table') &&
        !el.querySelector('form') && el.nextElementSibling && el.nextElementSibling.classList.contains('g')) { head.push(el); return; }
    blocks.push(el);
  });
  if (!blocks.length) return;

  var wrap = document.createElement('div'); wrap.className = 'cz';
  var head1 = document.createElement('div'); head1.className = 'cz-h';
  var view = document.createElement('div'); view.className = 'cz-v';
  var track = document.createElement('div'); track.className = 'cz-t';
  var nav = document.createElement('div'); nav.className = 'cz-n';
  view.appendChild(track); wrap.appendChild(head1); wrap.appendChild(view); wrap.appendChild(nav);
  main.insertBefore(wrap, blocks[0]);
  head.forEach(function (h) { head1.appendChild(h); });

  var slides = [];
  function slide(label) { var s = document.createElement('section'); s.className = 'cz-s'; s.setAttribute('data-l', label); track.appendChild(s); slides.push(s); return s; }
  function titleOf(el, i) { var t = el.querySelector('.t'); return t ? t.textContent.trim() : (el.classList.contains('livecard') ? 'Floor' : (el.querySelector('.stat') ? 'Numbers' : 'Page ' + (i + 1))); }

  blocks.forEach(function (b, i) {
    var tbl = b.querySelector && b.querySelector('table');
    if (tbl && b.classList.contains('tw')) { pageTable(b, tbl); return; }
    if (b.classList.contains('g2') && b.firstElementChild && b.firstElementChild.tagName === 'FORM') {
      var sub = Array.prototype.slice.call(b.children);
      sub.forEach(function (c, k) { slide(titleOf(c, k)).appendChild(c); });
      b.parentNode.removeChild(b); return;
    }
    slide(titleOf(b, i)).appendChild(b);
  });
  if (!slides.length) return;

  /* long tables: split the rows over several slides so nothing needs scrolling */
  function pageTable(box, tbl) {
    var rows = Array.prototype.slice.call(tbl.tBodies[0].rows), thead = tbl.tHead;
    var first = slide('Table'); first.appendChild(box);
    var rh = (rows[0] && rows[0].offsetHeight) || 62, hh = thead ? thead.offsetHeight : 36, per = Math.max(3, Math.floor((track.clientHeight - hh - 28) / rh));
    if (rows.length <= per) return;
    var parts = Math.ceil(rows.length / per), n;
    for (n = 1; n < parts; n++) {
      var b2 = box.cloneNode(false), t2 = tbl.cloneNode(false), tb = document.createElement('tbody');
      if (thead) t2.appendChild(thead.cloneNode(true));
      rows.slice(n * per, (n + 1) * per).forEach(function (r) { tb.appendChild(r); });
      t2.appendChild(tb); b2.appendChild(t2); slide('Page ' + (n + 1)).appendChild(b2);
    }
    first.setAttribute('data-l', 'Page 1');
  }

  var idx = 0, prev = btn('‹', 'Previous'), next = btn('›', 'Next'), dots = document.createElement('div'), cnt = document.createElement('span');
  dots.className = 'cz-d'; cnt.className = 'cz-c';
  function btn(t, l) { var b = document.createElement('button'); b.type = 'button'; b.className = 'cz-b'; b.textContent = t; b.setAttribute('aria-label', l); return b; }
  slides.forEach(function (s, i) {
    var d = document.createElement('button'); d.type = 'button'; d.className = 'cz-p'; d.setAttribute('aria-label', s.getAttribute('data-l'));
    d.title = s.getAttribute('data-l'); d.addEventListener('click', function () { go(i); }); dots.appendChild(d);
  });
  nav.appendChild(prev); nav.appendChild(dots); nav.appendChild(cnt); nav.appendChild(next);
  if (slides.length < 2) nav.style.display = 'none';

  function go(i) { i = Math.max(0, Math.min(slides.length - 1, i)); track.scrollTo({ left: slides[i].offsetLeft - track.offsetLeft, behavior: 'smooth' }); }
  function sync() {
    idx = Math.round(track.scrollLeft / Math.max(1, track.clientWidth)); idx = Math.max(0, Math.min(slides.length - 1, idx));
    Array.prototype.forEach.call(dots.children, function (d, i) { d.classList.toggle('on', i === idx); });
    prev.disabled = idx === 0; next.disabled = idx === slides.length - 1;
    cnt.textContent = (idx + 1) + ' / ' + slides.length + ' · ' + slides[idx].getAttribute('data-l');
  }
  prev.addEventListener('click', function () { go(idx - 1); });
  next.addEventListener('click', function () { go(idx + 1); });
  track.addEventListener('scroll', function () { window.requestAnimationFrame(sync); }, { passive: true });
  document.addEventListener('keydown', function (e) {
    var a = document.activeElement, tag = a && a.tagName;
    if (tag === 'INPUT' || tag === 'SELECT' || tag === 'TEXTAREA' || e.ctrlKey || e.metaKey || e.altKey) return;
    if (document.querySelector('.dim:not([hidden])')) return;
    if (e.key === 'ArrowRight') { go(idx + 1); } else if (e.key === 'ArrowLeft') { go(idx - 1); }
  });
  /* mouse wheel moves between slides when the current slide has nothing left to scroll */
  var lock = 0;
  track.addEventListener('wheel', function (e) {
    var s = slides[idx], atEnd = s.scrollHeight - s.clientHeight - s.scrollTop <= 1, atTop = s.scrollTop <= 0;
    var dir = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
    if (Math.abs(dir) < 8 || Date.now() < lock) return;
    if (Math.abs(e.deltaX) > Math.abs(e.deltaY) || (dir > 0 && atEnd) || (dir < 0 && atTop)) { lock = Date.now() + 450; go(idx + (dir > 0 ? 1 : -1)); e.preventDefault(); }
  }, { passive: false });
  sync();
})();
