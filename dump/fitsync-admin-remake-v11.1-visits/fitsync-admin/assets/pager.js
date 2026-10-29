/* FitSync Admin - fits lists and tables to the screen with Prev / Next inside the card (presentation only).
   Rows are only hidden or shown; nothing is removed, so forms, links and live countdowns keep working. */
(function () {
  if (!document.querySelector('body.pg5 main')) return;
  var wide = window.matchMedia('(min-width:761px)'), pagers = [];

  function make(host, items, min, anchor) {
    if (!items.length || items[0].querySelector('td[colspan]')) return;
    var foot = document.createElement('div'); foot.className = 'pgf'; foot.hidden = true;
    var info = document.createElement('span'); info.className = 'm';
    var box = document.createElement('div');
    var pv = document.createElement('button'), nx = document.createElement('button');
    pv.type = nx.type = 'button'; pv.className = nx.className = 'pgb'; pv.textContent = '‹ Prev'; nx.textContent = 'Next ›';
    box.appendChild(pv); box.appendChild(nx); foot.appendChild(info); foot.appendChild(box); host.appendChild(foot);
    var p = { host: host, all: items, items: items, min: min, foot: foot, info: info, pv: pv, nx: nx, per: items.length, page: 0 };
    pv.addEventListener('click', function () { p.page--; render(p); });
    nx.addEventListener('click', function () { p.page++; render(p); });
    host.__pg = p; pagers.push(p);
  }

  function fit(p) {
    p.items = p.all.filter(function (r) { return r.dataset.nm !== '1'; });
    var n = p.items.length;
    p.all.forEach(function (r) { r.hidden = r.dataset.nm === '1'; });
    if (!n) { p.per = 1; p.foot.hidden = true; return; }
    if (!wide.matches) { p.per = n; p.foot.hidden = true; return; }
    p.foot.hidden = false;
    var h = 0, i, hr = p.host.getBoundingClientRect();
    for (i = 0; i < Math.min(5, n); i++) h = Math.max(h, p.items[i].getBoundingClientRect().height);
    var top = p.items[0].getBoundingClientRect().top - hr.top, cs = getComputedStyle(p.host);
    var avail = p.host.clientHeight - top - p.foot.offsetHeight - parseFloat(cs.paddingBottom) - 4;
    p.per = Math.max(p.min, Math.floor(avail / Math.max(h, 1)));
    if (n <= p.per) { p.foot.hidden = true; p.per = n; }
  }

  function render(p) {
    var n = p.items.length, pages = Math.max(1, Math.ceil(n / p.per));
    p.page = Math.max(0, Math.min(pages - 1, p.page));
    var a = p.page * p.per, b = Math.min(n, a + p.per);
    p.all.forEach(function (r) { r.hidden = true; });
    p.items.forEach(function (r, i) { r.hidden = !(i >= a && i < b); });
    p.info.textContent = (a + 1) + '-' + b + ' of ' + n + ' · page ' + (p.page + 1) + '/' + pages;
    p.pv.disabled = p.page === 0; p.nx.disabled = p.page >= pages - 1;
  }

  function all() { pagers.forEach(function (p) { var first = p.page * p.per; fit(p); p.page = Math.floor(first / Math.max(1, p.per)); render(p); }); }

  var tw = document.querySelector('main > .card.tw table');
  if (tw && tw.tBodies[0]) make(tw.closest('.card'), Array.prototype.slice.call(tw.tBodies[0].rows), 3);
  Array.prototype.forEach.call(document.querySelectorAll('.ov-c > .card'), function (c) {
    make(c, Array.prototype.slice.call(c.children).filter(function (e) { return e.classList.contains('row'); }), 2);
  });

  window.fsPager = { refresh: function (host) { var p = host.__pg; if (!p) return false; p.page = 0; fit(p); render(p); return true; } };
  var t; window.addEventListener('resize', function () { clearTimeout(t); t = setTimeout(all, 120); });
  if (wide.addEventListener) wide.addEventListener('change', all);
  all();
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(all);
  window.addEventListener('load', all);
})();
