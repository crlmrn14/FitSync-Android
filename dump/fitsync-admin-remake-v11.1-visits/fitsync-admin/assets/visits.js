/* Visit Scheduling page (visits.php): Expected visits board + Reports.
   Rendering and wording follow visit-scheduling-preview-v3.html. All data comes from the server: dates, hours
   and "now" are in the gym time zone (Asia/Manila), so the browser's own clock and time zone are never used
   to decide what is past, upcoming or current. */
(function () {
'use strict';
var bootEl = document.getElementById('vsBoot');
if (!bootEl) return;
var BOOT;
try { BOOT = JSON.parse(bootEl.textContent); } catch (e) { return; }

var API = BOOT.api, CSRF = BOOT.csrf, MAXSPAN = BOOT.maxSpan || 62;
var DAY = BOOT.day;                     // the date on screen: {date, now, hours, capacity, hist, visits, sig, drift}
var CAP = DAY.capacity || 40;
var NOW = DAY.now, TODAY = NOW.date;
function setNow(n) { if (n && n.date) { NOW = n; TODAY = n.date; } }

/* ---- helpers (same as the preview) ---- */
var $ = function (id) { return document.getElementById(id); };
function pad(n) { return ('0' + n).slice(-2); }
function hrOf(t) { return parseInt(t.slice(0, 2), 10); }
function fmtT(t) { var h = hrOf(t), m = t.slice(3, 5), ap = h >= 12 ? 'PM' : 'AM', h12 = h % 12 === 0 ? 12 : h % 12; return h12 + ':' + m + ' ' + ap; }
function fmtH(h) { var ap = h >= 12 ? 'PM' : 'AM', h12 = h % 12 === 0 ? 12 : h % 12; return h12 + ':00 ' + ap; }
function lbl(h) { var ap = h >= 12 ? 'PM' : 'AM', h12 = h % 12 === 0 ? 12 : h % 12; return h12 + ':00 ' + ap + ' – ' + h12 + ':59 ' + ap; }
function shortH(h) { var ap = h >= 12 ? 'P' : 'A', h12 = h % 12 === 0 ? 12 : h % 12; return h12 + ap; }
function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
function longDate(d) { return new Date(d + 'T00:00:00Z').toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric', year: 'numeric', timeZone: 'UTC' }); }
function mdate(d) { return new Date(d + 'T00:00:00Z').toLocaleDateString('en-US', { month: 'long', day: 'numeric', timeZone: 'UTC' }).toUpperCase(); }
function shift(d, n) { var x = new Date(d + 'T00:00:00Z'); x.setUTCDate(x.getUTCDate() + n); return x.toISOString().slice(0, 10); }
function nowMin() { return NOW.h * 60 + NOW.m; }
/* when is a visit relative to the gym clock? */
function isPastHour(d, h) { return d < TODAY || (d === TODAY && h < NOW.h); }
function isCurHour(d, h) { return d === TODAY && h === NOW.h; }
function visitIsPast(v) { var h = hrOf(v.time); return v.date < TODAY || (v.date === TODAY && (h * 60 + parseInt(v.time.slice(3), 10)) < nowMin()); }
function initials(v) { return ((v.fn || '?').charAt(0) + (v.ln || '').charAt(0)).toUpperCase(); }
function planText(v) { return v.plan ? esc(v.plan) + ' plan' : 'No plan yet'; }

/* ---- state ---- */
var S = { day: DAY.date, when: 'all', showCx: false, cmp: true };
var OPEN_KEY = 'fs.visits.open';
var openH = {};                         /* expanded hour sections, keyed day:hour. Empty = all collapsed */
try { openH = JSON.parse(sessionStorage.getItem(OPEN_KEY) || '{}') || {}; } catch (e) { openH = {}; }
function saveOpen() { try { sessionStorage.setItem(OPEN_KEY, JSON.stringify(openH)); } catch (e) { /* private window */ } }

/* ---- grouping: the hour is the clock hour of the exact time (10:30 -> 10 AM group, 11:00 -> 11 AM) ---- */
function group(list) {
  var g = {};
  list.forEach(function (v) { var h = hrOf(v.time); (g[h] = g[h] || []).push(v); });
  Object.keys(g).forEach(function (h) { g[h].sort(function (a, b) { return a.time < b.time ? -1 : a.time > b.time ? 1 : 0; }); });
  return g;
}

/* ---- accordion helpers (presentation only) ---- */
var CHEV_RT = '<svg class="vs2-chev" viewBox="0 0 24 24" aria-hidden="true"><path d="m9 6 6 6-6 6"/></svg>';
var CHEV_DN = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 9 6 6 6-6"/></svg>';
var CHEV_UP = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 15 6-6 6 6"/></svg>';
function setOpen(sec, on) {
  var key = S.day + ':' + sec.dataset.h;
  if (on) openH[key] = true; else delete openH[key];
  sec.classList.toggle('open', on);
  sec.querySelector('.vs2-gh').setAttribute('aria-expanded', on);
  saveOpen();
}
function syncCtl() {
  var n = document.querySelectorAll('#board .vs2-group').length, o = document.querySelectorAll('#board .vs2-group.open').length;
  var e = $('expAll'), c = $('colAll'); if (!e || !c) return;
  e.disabled = (o === n); c.disabled = (o === 0);
}

/* ---- desk actions on a row (kept from the previous page: check in today's visit, cancel an upcoming one) ---- */
function deskForm(v, act, label, cls, ask) {
  return '<form method="post" action="visits.php"' + (ask ? ' data-confirm="' + esc(ask) + '"' : '') + '>' +
    '<input type="hidden" name="csrf" value="' + esc(CSRF) + '"><input type="hidden" name="action" value="' + act + '">' +
    '<input type="hidden" name="key" value="' + esc(v.id) + '"><input type="hidden" name="back" value="' + esc(v.date) + '">' +
    '<button class="' + cls + '" type="submit">' + label + '</button></form>';
}
function deskActs(v) {
  if (v.status === 'cancelled' || v.st !== 'Scheduled' || v.inAt) return '';   /* already arrived: nothing to do */
  var b = '';
  if (v.date === TODAY && !v.inAt) b += deskForm(v, 'in', 'Check in', 'btn sm', '');
  if (!visitIsPast(v)) b += deskForm(v, 'x', 'Cancel', 'btn gh sm', 'Cancel this visit? Its place goes back to the hour.');
  return b ? '<div class="vs-act">' + b + '</div>' : '';
}

function render(flash) {
  flash = flash || {};
  var d = S.day, all = DAY.visits, active = all.filter(function (v) { return v.status !== 'cancelled'; });
  var cancelled = all.length - active.length;
  var hours = DAY.hours, hist = !!DAY.hist;
  $('day').value = d; $('todayBtn').style.display = (d === TODAY) ? 'none' : '';

  /* planned count per hour from ACTIVE visits only (cancelled never counted) */
  var gAll = group(active), counts = {}, h;
  for (h = hours[0]; h < hours[1]; h++) counts[h] = (gAll[h] || []).length;
  Object.keys(gAll).forEach(function (k) { if (!(k in counts)) counts[k] = gAll[k].length; });
  var total = active.length, vals = Object.keys(counts).map(function (k) { return counts[k]; });
  var peak = Math.max.apply(null, vals.concat([0]));
  var peakHours = Object.keys(counts).filter(function (k) { return peak > 0 && counts[k] === peak; }).map(Number).sort(function (a, b) { return a - b; });
  /* "higher": at least 3 planned and within 80% of this day's busiest hour - relative, not a prediction */
  function isHi(c) { return peak >= 3 && c >= 3 && c >= Math.ceil(peak * 0.8); }

  /* actual attendance (check-ins matched to plans) - never mixed with planned */
  function actualFor(hh) { var n = 0; active.forEach(function (v) { if (v.inAt && hrOf(v.inAt) === hh) n++; }); return n; }
  /* planned visits of hour hh that matched a check-in (whatever minute they actually arrived) */
  function arrivedOf(hh) { var n = 0; active.forEach(function (v) { if (v.inAt && hrOf(v.time) === hh) n++; }); return n; }
  var checkedIn = active.filter(function (v) { return v.inAt; }).length;
  var upcomingN = active.filter(function (v) { return !visitIsPast(v); }).length;

  /* ---------- stat cards ---------- */
  var peakTxt = peak > 0 ? peakHours.map(function (x) { return fmtH(x).replace(':00', ''); }).join(', ') : '—';
  var peakSub = peak > 0 ? (peak + ' planned visit' + (peak === 1 ? '' : 's')) : 'No planned visits';
  var whenSub = d === TODAY ? upcomingN + ' still upcoming · ' + (total - upcomingN) + ' earlier today'
    : d < TODAY ? 'This day has passed' : 'All still upcoming';
  $('stats').innerHTML =
    '<div class="card stat hot"><div class="lab">Planned visits<span class="tag plan">Plan</span></div><div class="big">' + total + '</div><div class="m">' + whenSub + '</div></div>' +
    '<div class="card stat"><div class="lab">Busiest planned hour</div><div class="big" style="font-size:' + (peakTxt.length > 8 ? '30' : '46') + 'px">' + esc(peakTxt) + '</div><div class="m">' + peakSub + '</div></div>' +
    '<div class="card stat actual"><div class="lab">Checked in<span class="tag act">Actual</span></div><div class="big">' + (hist ? checkedIn : '—') + '</div><div class="m">' + (hist ? 'Planned members who arrived' : 'No attendance history') + '</div></div>' +
    '<div class="card stat"><div class="lab">Cancelled</div><div class="big" style="color:var(--mut)">' + cancelled + '</div><div class="m">Not counted as planned</div></div>';

  /* ---------- board ---------- */
  $('boardTitle').textContent = 'Expected visits — ' + mdate(d);
  $('boardSub').textContent = longDate(d) + (d === TODAY ? ' · Today' : '') + ' · gym open ' + fmtH(hours[0]) + ' – ' + fmtH(hours[1]) + ' · exact arrival times shown';

  var list = all.filter(function (v) {
    if (v.status === 'cancelled' && !S.showCx) return false;
    if (S.when === 'up' && visitIsPast(v)) return false;
    if (S.when === 'past' && !visitIsPast(v)) return false;
    return true;
  });
  var gShow = group(list), keys = Object.keys(gShow).map(Number).sort(function (a, b) { return a - b; });
  list.forEach(function (v) { if (flash[v.id]) openH[d + ':' + hrOf(v.time)] = true; });
  var html = '';
  if (BOOT.loadError && d === BOOT.day.date && !all.length) {
    html += '<div class="vs-empty"><b>Could not load visits</b>' + esc(BOOT.loadError) + '</div>';
  }
  if (DAY.drift && DAY.drift.length) {
    html += '<form method="post" action="visits.php" class="vs-drift"><input type="hidden" name="csrf" value="' + esc(CSRF) + '">' +
      '<input type="hidden" name="action" value="repair"><input type="hidden" name="back" value="' + esc(d) + '">' +
      '<span>The app\'s counters differ from the visits for ' + DAY.drift.length + ' hour(s) (' +
      DAY.drift.map(function (x) { return esc(fmtH(x.h).replace(':00', '') + ' shows ' + pad(x.counter) + '/' + CAP); }).join(', ') +
      '). Usually visits booked before slots existed.</span><button class="btn sm">Repair counts</button></form>';
  }
  if (!keys.length) {
    html += '<div class="vs-empty"><b>No planned visits</b>' + (S.when === 'up' ? 'Nothing else is planned for the rest of this day.' : S.when === 'past' ? 'No earlier planned visits on this day.' : 'Members haven\'t planned any visits for this day yet.') + '</div>';
  } else {
    html += '<div class="vs-ctl" role="group" aria-label="Hourly sections">' +
      '<button class="chip" type="button" id="expAll">' + CHEV_DN + 'Expand all</button>' +
      '<button class="chip" type="button" id="colAll">' + CHEV_UP + 'Collapse all</button></div>';
    html += '<div class="vs-head2"><span>Member</span><span>Planned arrival</span><span>Actual (check-in / out)</span></div>';
    keys.forEach(function (k) {
      var rows = gShow[k], n = (gAll[k] || []).length, pct = peak ? Math.round(n * 100 / peak) : 0, hi = isHi(n), cur = isCurHour(d, k);
      var isOpen = !!openH[d + ':' + k];
      html += '<section class="vs2-group' + (hi ? ' hi' : '') + (cur ? ' cur' : '') + (isOpen ? ' open' : '') + '" id="h' + k + '" data-h="' + k + '">' +
        '<div class="vs2-gh" role="button" tabindex="0" aria-expanded="' + isOpen + '" aria-controls="hb' + k + '"><div class="lt">' + CHEV_RT + '<h3>' + lbl(k) + ' <span class="m">|</span> ' + n + ' Planned Visit' + (n === 1 ? '' : 's') + '</h3></div>' +
        '<div class="badges">' + (n >= CAP ? '<span class="pill bad">Full · ' + n + '/' + CAP + '</span>' : '') + (hi ? '<span class="pill">Higher planned arrivals</span>' : '') + (cur ? '<span class="pill ok">Current hour</span>' : '') + '</div></div>' +
        '<div class="prog" title="Relative to the busiest planned hour of the day"><i style="width:' + pct + '%"></i></div>' +
        '<div class="vs2-body" id="hb' + k + '"><div>';
      rows.forEach(function (v) {
        var c = v.status === 'cancelled', past = visitIsPast(v), pill, ac;
        if (c) pill = '<span class="pill gr">Cancelled</span>';
        else pill = '<span class="pill">Planned</span>';
        if (c) ac = '<div class="vs-ac none">—</div>';
        else if (v.inAt) ac = '<div class="vs-ac in"><b>✓ Checked in ' + fmtT(v.inAt) + '</b><span class="m">' + (v.outAt ? 'Checked out ' + fmtT(v.outAt) : (v.date === TODAY ? 'Still inside' : 'No check-out recorded')) + '</span></div>';
        else if (v.st === 'Checked in') ac = '<div class="vs-ac in"><b>✓ Checked in</b><span class="m">Marked at the front desk</span></div>';
        else if (past && hist) ac = '<div class="vs-ac none">Hasn\'t checked in<span class="m">No attendance recorded</span></div>';
        else if (past) ac = '<div class="vs-ac none">No attendance data</div>';
        else ac = '<div class="vs-ac none">Not arrived yet<span class="m">Plan is not a check-in</span></div>';
        html += '<div class="vs-row' + (c ? ' c' : '') + (flash[v.id] ? ' flash' : '') + '">' +
          '<div class="av">' + esc(initials(v)) + '</div>' +
          '<div class="grow"><div class="nm">' + esc(v.fn + ' ' + v.ln) + '</div><div class="m mono">' + esc(v.mid || '—') + ' · ' + planText(v) + '</div></div>' +
          '<div class="tm"><span class="vs-time">' + fmtT(v.time).replace(/ (AM|PM)/, '<small>$1</small>') + '</span> ' + pill + '</div>' +
          '<div class="ac">' + ac + deskActs(v) + '</div></div>';
      });
      html += '</div></div></section>';
    });
  }
  $('board').innerHTML = html;
  syncCtl();

  /* ---------- crowd anticipation: chart ---------- */
  var chart = '', axis = '', maxC = Math.max(peak, 1);
  for (h = hours[0]; h < hours[1]; h++) {
    var c = counts[h] || 0, ph = isPastHour(d, h), ch = isCurHour(d, h), ht = Math.round(c / maxC * 128);
    var showAct = S.cmp && hist && (ph || ch || d < TODAY); var a = showAct ? actualFor(h) : 0;
    chart += '<a class="vs-col' + (isHi(c) ? ' hi' : '') + (ph ? ' past' : '') + (ch ? ' now' : '') + '" href="#h' + h + '" title="' + lbl(h) + ': ' + c + ' planned' + (showAct ? ' · ' + a + ' checked in' : '') + '">' +
      '<span class="n">' + c + '</span><div class="bar" style="height:' + (c ? Math.max(ht, 6) : 3) + 'px">' + (showAct && a > 0 ? '<span class="act" style="bottom:0;height:' + Math.max(Math.round(a / maxC * 128), 4) + 'px"></span>' : '') + '</div></a>';
    axis += '<span>' + shortH(h) + '</span>';
  }
  $('chart').innerHTML = chart; $('axis').innerHTML = axis;
  $('lgAct').style.display = (S.cmp && hist) ? '' : 'none';
  $('lgNow').style.display = (d === TODAY) ? '' : 'none';
  $('repSub').textContent = 'Planned arrivals per clock hour · ' + longDate(d);

  /* attendance history status */
  if (hist) {
    $('histNote').innerHTML = '<div class="vs-hist ok"><svg viewBox="0 0 24 24"><path d="m5 12 4.5 4.5L19 7"/></svg><span>Attendance history is available for this date, so planned visits can be compared with actual check-ins' + (d === TODAY ? ' for hours that have already finished' : '') + '.</span></div>';
  } else {
    $('histNote').innerHTML = '<div class="vs-hist na"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 8v.01M11 12h1v5h1"/></svg><span>No reliable attendance history for this date. Showing planned-visit counts only; no crowd estimates are made up.</span></div>';
  }
  var cmpOn = S.cmp && hist;
  document.querySelectorAll('.cmpcol').forEach(function (x) { x.style.display = cmpOn ? '' : 'none'; });

  /* ---------- crowd anticipation: table ---------- */
  var rr = '';
  for (h = hours[0]; h < hours[1]; h++) {
    var c2 = counts[h] || 0, hi2 = isHi(c2), cur = isCurHour(d, h), ph2 = isPastHour(d, h);
    var actCell = '';
    if (cmpOn) {
      if (cur) actCell = '<td><span class="m">In progress</span></td>';
      else if (ph2 || d < TODAY) { var aa = arrivedOf(h); actCell = '<td><span class="num2">' + aa + '</span> <span class="m">of ' + c2 + ' planned arrived</span></td>'; }
      else actCell = '<td><span class="dash">—</span></td>';
    }
    rr += '<tr class="' + (hi2 ? 'hi' : '') + '"><td><b>' + fmtH(h) + '</b>' + (cur ? ' <span class="pill ok">now</span>' : '') + '</td>' +
      '<td class="num2">' + c2 + '</td>' +
      '<td><div class="mini' + (hi2 ? '' : ' low') + '"><i style="width:' + (peak ? Math.round(c2 * 100 / peak) : 0) + '%;' + (hi2 ? '' : 'background:#6d6d6d') + '"></i></div></td>' +
      '<td>' + (hi2 ? '<span class="pill">Higher</span>' : (c2 === 0 ? '<span class="m">None planned</span>' : '<span class="m">Typical for this day</span>')) + '</td>' + actCell + '</tr>';
  }
  $('repRows').innerHTML = rr;
}

/* ---- loading another date, and noticing changes made in the Android app ---- */
var loading = false, stopped = false;
function sessionGone() {
  if (stopped) return;
  stopped = true;
  if (window.fsSay) window.fsSay('Your session ended. Reload the page to sign in again.', true);
}
function getJSON(url) {
  return fetch(url, { credentials: 'same-origin', headers: { Accept: 'application/json' } }).then(function (res) {
    var ct = res.headers.get('Content-Type') || '';
    if (res.redirected || ct.indexOf('application/json') === -1) { sessionGone(); throw new Error('session'); }
    return res.json().then(function (j) { if (!res.ok) throw new Error(j.error || 'Could not load visits.'); return j; });
  });
}
function loadDay(d, background) {
  if (!d || loading || stopped) return Promise.resolve();
  loading = true;
  if (!background) $('board').classList.add('vs-loading');
  var before = {};
  if (background && d === DAY.date) DAY.visits.forEach(function (v) { before[v.id] = v.status + '|' + v.time; });
  return getJSON(API + '?a=day&date=' + encodeURIComponent(d) + (background ? '&bg=1' : '')).then(function (data) {
    var flash = {};
    if (background) data.visits.forEach(function (v) { if (before[v.id] !== v.status + '|' + v.time) flash[v.id] = true; });
    DAY = data; setNow(data.now); S.day = data.date;
    BOOT.loadError = null;
    try { history.replaceState(null, '', 'visits.php?date=' + encodeURIComponent(S.day) + location.hash); } catch (e) { /* ignore */ }
    render(flash);
  }).catch(function (err) {
    if (err && err.message !== 'session' && !background && window.fsSay) window.fsSay(err.message, true);
  }).then(function () { loading = false; $('board').classList.remove('vs-loading'); });
}
/* The app moves a slot counter whenever a member books, cancels or changes a visit. Checking that small signature
   costs a few reads; the whole board is reloaded only when it changed. Not counted as staff activity (bg=1). */
function poll() {
  if (stopped || loading || document.visibilityState !== 'visible' || !DAY.sig) return;
  if (!$('viewRep').hidden) return;
  getJSON(API + '?a=sig&bg=1&date=' + encodeURIComponent(S.day)).then(function (r) {
    var hourChanged = r.now && (r.now.date !== NOW.date || r.now.h !== NOW.h);
    setNow(r.now);
    if (r.date === S.day && r.sig !== DAY.sig) loadDay(S.day, true);
    else if (hourChanged) render();
  }).catch(function () { /* next poll tries again */ });
}
setInterval(poll, 45000);
document.addEventListener('visibilitychange', function () { if (document.visibilityState === 'visible') poll(); });

/* ---- events ---- */
$('dayNav').addEventListener('submit', function (e) { e.preventDefault(); loadDay($('day').value); });
$('day').addEventListener('change', function (e) { if (e.target.value) loadDay(e.target.value); });
$('prevDay').onclick = function () { loadDay(shift(S.day, -1)); };
$('nextDay').onclick = function () { loadDay(shift(S.day, 1)); };
$('todayBtn').onclick = function () { loadDay(TODAY); };
$('showCx').onchange = function (e) { S.showCx = e.target.checked; render(); };
$('cmp').onchange = function (e) { S.cmp = e.target.checked; render(); };
document.querySelectorAll('#whenChips .chip').forEach(function (b) {
  b.onclick = function () { S.when = b.dataset.w; document.querySelectorAll('#whenChips .chip').forEach(function (x) { x.classList.toggle('on', x === b); }); render(); };
});

/* accordion events: delegated, so they survive every re-render */
$('board').addEventListener('click', function (e) {
  var gh = e.target.closest('.vs2-gh');
  if (gh) { var sec = gh.parentNode; setOpen(sec, !sec.classList.contains('open')); syncCtl(); return; }
  if (e.target.closest('#expAll')) { document.querySelectorAll('#board .vs2-group').forEach(function (x) { setOpen(x, true); }); syncCtl(); }
  else if (e.target.closest('#colAll')) { document.querySelectorAll('#board .vs2-group').forEach(function (x) { setOpen(x, false); }); syncCtl(); }
});
$('board').addEventListener('keydown', function (e) {
  var gh = e.target.closest && e.target.closest('.vs2-gh');
  if (gh && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); gh.click(); }
});
/* chart columns jump to an hour: open it first so the jump lands on visible rows */
$('chart').addEventListener('click', function (e) {
  var a = e.target.closest('a.vs-col'); if (!a) return;
  var sec = document.getElementById((a.getAttribute('href') || '').slice(1));
  if (!sec || !sec.classList.contains('vs2-group')) return;
  e.preventDefault(); setOpen(sec, true); syncCtl(); sec.scrollIntoView({ behavior: 'smooth', block: 'start' });
});

/* =====================================================================
   REPORTS
   Each period is ONE request: visits dated in the period and the check-in records of the same days (ranged
   reads on the existing collections). Planned counts only use status !== 'cancelled'. Arrivals only come from
   check-in records, never from planned visits.
   ===================================================================== */
var R = { mode: 'day', anchor: TODAY, from: shift(TODAY, -6), to: TODAY }, cache = {}, want = '';

function mondayOf(d) { var w = (new Date(d + 'T00:00:00Z').getUTCDay() + 6) % 7; return shift(d, -w); }
function monthEnd(d) { return new Date(Date.UTC(+d.slice(0, 4), +d.slice(5, 7), 0)).toISOString().slice(0, 10); }
function monthShift(d, n) { return new Date(Date.UTC(+d.slice(0, 4), +d.slice(5, 7) - 1 + n, 1)).toISOString().slice(0, 10); }
function fmtD(d, o) { o.timeZone = 'UTC'; return new Date(d + 'T00:00:00Z').toLocaleDateString('en-US', o); }
function sDate(d) { return fmtD(d, { month: 'short', day: 'numeric', year: 'numeric' }); }
function sDay(d) { return fmtD(d, { month: 'short', day: 'numeric' }); }
function wkd(d) { return fmtD(d, { weekday: 'short' }); }
function wkdLong(d) { return fmtD(d, { weekday: 'long' }); }
function datesIn(a, b) { var o = [], x = a; while (x <= b) { o.push(x); x = shift(x, 1); } return o; }
function hrRange(h) { return fmtH(h) + '–' + fmtH((h + 1) % 24); }           /* 5:00 PM–6:00 PM */
function notCx(v) { return v.status !== 'cancelled'; }
/* "Generated" uses the gym time zone, whatever the computer's own time zone is */
function genStamp() {
  var tz = NOW.tz || 'Asia/Manila';
  try {
    var p = {}; new Intl.DateTimeFormat('en-US', { timeZone: tz, month: 'long', day: 'numeric', year: 'numeric', hour: 'numeric', minute: '2-digit', hour12: true })
      .formatToParts(new Date()).forEach(function (x) { p[x.type] = x.value; });
    return p.month + ' ' + p.day + ', ' + p.year + ', ' + p.hour + ':' + p.minute + ' ' + (p.dayPeriod || '').toUpperCase() + (tz === 'Asia/Manila' ? ' PHT' : ' (' + tz + ')');
  } catch (e) { return longDate(TODAY); }
}
function stamp() { var s = genStamp(); $('rdGen').textContent = s; $('rdFoot').textContent = 'Generated ' + s; }

function period() {
  var p = { mode: R.mode, err: '', hint: '' };
  if (R.mode === 'day') { p.from = p.to = R.anchor; p.label = longDate(R.anchor); p.type = 'Daily report'; }
  else if (R.mode === 'week') { p.from = mondayOf(R.anchor); p.to = shift(p.from, 6); p.label = sDay(p.from) + ' – ' + sDate(p.to); p.type = 'Weekly report'; p.hint = 'Week runs Monday to Sunday'; }
  else if (R.mode === 'month') { p.from = R.anchor.slice(0, 8) + '01'; p.to = monthEnd(p.from); p.label = fmtD(p.from, { month: 'long', year: 'numeric' }); p.type = 'Monthly report'; }
  else {
    p.from = R.from; p.to = R.to; p.type = 'Custom range'; p.hint = 'Up to ' + MAXSPAN + ' days';
    if (!p.from || !p.to) p.err = 'Choose both a start and an end date.';
    else if (p.from > p.to) p.err = 'The start date must be on or before the end date.';
    else if (datesIn(p.from, p.to).length > MAXSPAN) p.err = 'Custom ranges are limited to ' + MAXSPAN + ' days to keep Firestore reads small.';
    p.label = (p.from && p.to && !p.err) ? (p.from === p.to ? longDate(p.from) : sDate(p.from) + ' – ' + sDate(p.to)) : '—';
  }
  p.dates = p.err ? [] : datesIn(p.from, p.to);
  p.pat = (p.mode === 'day' && !p.err) ? [1, 2, 3, 4].map(function (k) { return shift(p.from, -7 * k); }).filter(function (x) { return x < TODAY; }) : [];
  return p;
}

/* one pass over the period: every number in the report comes from here */
function build(p, P) {
  var a = { planned: 0, cancelled: 0, arrivals: 0, arrMem: 0, arrWalk: 0, counts: {}, acts: {}, cmpP: 0, cmpA: 0, cmpN: 0, histDays: 0, futDays: 0, days: [], hMin: 24, hMax: 0, peak: 0, peakHours: [] };
  var byDate = {}, arrBy = {};
  P.visits.forEach(function (v) { (byDate[v.date] = byDate[v.date] || []).push(v); });
  P.arrivals.forEach(function (x) { (arrBy[x[0]] = arrBy[x[0]] || []).push(x); });
  p.dates.forEach(function (date) {
    var all = byDate[date] || [], act = all.filter(notCx), info = P.days[date] || { hours: [6, 22], hist: false }, hist = !!info.hist, hrs = info.hours;
    var day = { date: date, planned: act.length, arrivals: 0, cmpP: 0, cmpA: 0, hist: hist, counts: {} };
    a.cancelled += all.length - act.length; a.planned += act.length;
    if (hrs[0] < a.hMin) a.hMin = hrs[0]; if (hrs[1] > a.hMax) a.hMax = hrs[1];
    if (hist) a.histDays++; if (date > TODAY) a.futDays++;
    act.forEach(function (v) {
      var h = hrOf(v.time); a.counts[h] = (a.counts[h] || 0) + 1; day.counts[h] = (day.counts[h] || 0) + 1;
      if (hist && isPastHour(date, h)) { a.cmpP++; day.cmpP++; if (v.inAt) { a.cmpA++; day.cmpA++; } else a.cmpN++; }
    });
    if (hist) (arrBy[date] || []).forEach(function (x) {
      a.arrivals++; day.arrivals++; if (x[2]) a.arrWalk++; else a.arrMem++;
      a.acts[x[1]] = (a.acts[x[1]] || 0) + 1;
    });
    a.days.push(day);
  });
  [a.counts, a.acts].forEach(function (o) { Object.keys(o).forEach(function (k) { k = +k; if (k < a.hMin) a.hMin = k; if (k + 1 > a.hMax) a.hMax = k + 1; }); });
  if (a.hMin >= a.hMax) { a.hMin = 6; a.hMax = 22; }
  Object.keys(a.counts).forEach(function (k) { if (a.counts[k] > a.peak) a.peak = a.counts[k]; });
  if (a.peak > 0) a.peakHours = Object.keys(a.counts).map(Number).filter(function (k) { return a.counts[k] === a.peak; }).sort(function (x, y) { return x - y; });
  return a;
}

function peakOf(c) { var m = 0, hh = null; Object.keys(c).map(Number).sort(function (x, y) { return x - y; }).forEach(function (h) { if (c[h] > m) { m = c[h]; hh = h; } }); return hh; }
function mostCommon(arr) { var t = {}, best = 0, out = []; arr.forEach(function (x) { t[x] = (t[x] || 0) + 1; if (t[x] > best) best = t[x]; }); Object.keys(t).forEach(function (k) { if (t[k] === best) out.push(+k); }); return { hours: out.sort(function (x, y) { return x - y; }), n: best }; }

/* historical pattern: only when there are enough comparable days; otherwise say so */
function patternHtml(p, a, P) {
  var na = '<div class="vs-hist na"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 8v.01M11 12h1v5h1"/></svg><span>Not enough history for a reliable pattern. It needs at least 3 comparable days with planned visits, so none is shown.</span></div>';
  if (p.mode === 'day') {
    var data = p.pat.map(function (d) {
      var act = P.pattern.filter(function (v) { return v.date === d && notCx(v); }), c = {};
      act.forEach(function (v) { var h = hrOf(v.time); c[h] = (c[h] || 0) + 1; });
      return { date: d, n: act.length, pk: peakOf(c) };
    }).filter(function (x) { return x.n > 0; });
    if (data.length < 3) return na;
    var mc = mostCommon(data.map(function (x) { return x.pk; }));
    return '<p class="m">Previous ' + data.length + ' ' + wkdLong(p.from) + 's with planned visits (planned counts only).</p>' +
      '<div class="tw"><table><thead><tr><th>Date</th><th>Planned visits</th><th>Busiest planned hour</th></tr></thead><tbody>' +
      data.map(function (x) { return '<tr><td><b>' + sDate(x.date) + '</b></td><td class="num2">' + x.n + '</td><td>' + hrRange(x.pk) + '</td></tr>'; }).join('') +
      '</tbody></table></div>' +
      '<p class="m" style="margin-top:10px">Most common busiest hour: <b style="color:var(--txt)">' + mc.hours.map(hrRange).join(' / ') + '</b> (' + mc.n + ' of ' + data.length + ' days).</p>';
  }
  var by = {};
  a.days.forEach(function (dy) { if (dy.planned > 0) { var w = new Date(dy.date + 'T00:00:00Z').getUTCDay(); (by[w] = by[w] || []).push(dy); } });
  var rows = Object.keys(by).map(Number).sort(function (x, y) { return ((x + 6) % 7) - ((y + 6) % 7); }).filter(function (w) { return by[w].length >= 3; });
  if (rows.length < 2) return na;
  return '<p class="m">Weekdays with at least 3 days of planned visits in this period (planned counts only).</p>' +
    '<div class="tw"><table><thead><tr><th>Weekday</th><th>Days counted</th><th>Average planned / day</th><th>Most common busiest hour</th></tr></thead><tbody>' +
    rows.map(function (w) {
      var ds = by[w], avg = Math.round(ds.reduce(function (s, x) { return s + x.planned; }, 0) * 10 / ds.length) / 10, mc = mostCommon(ds.map(function (x) { return peakOf(x.counts); }));
      return '<tr><td><b>' + wkdLong(ds[0].date) + '</b></td><td>' + ds.length + '</td><td class="num2">' + avg + '</td><td>' + mc.hours.map(hrRange).join(' / ') + ' <span class="m">(' + mc.n + ' of ' + ds.length + ')</span></td></tr>';
    }).join('') + '</tbody></table></div>';
}

function renderReport() {
  var p = period();
  /* ---- controls ---- */
  document.querySelectorAll('#rpChips .chip').forEach(function (b) { b.classList.toggle('on', b.dataset.p === R.mode); });
  $('rpDate').hidden = !(R.mode === 'day' || R.mode === 'week'); $('rpMonth').hidden = R.mode !== 'month';
  $('rpFrom').hidden = $('rpEnd').hidden = $('rpTo').hidden = R.mode !== 'custom';
  $('rpDate').value = R.anchor; $('rpMonth').value = R.anchor.slice(0, 7); $('rpFrom').value = R.from || ''; $('rpEnd').value = R.to || '';
  $('rpNow').textContent = R.mode === 'day' ? 'Today' : R.mode === 'week' ? 'This week' : R.mode === 'month' ? 'This month' : 'Last 7 days';
  $('rpHint').textContent = p.hint;
  $('rpErr').hidden = !p.err; $('rpErr').textContent = p.err;

  /* ---- header ---- */
  $('rdType').textContent = p.type; $('rdPeriod').textContent = p.label; stamp();
  if (p.err) {
    $('printBtn').disabled = true; $('rdStatus').textContent = '—';
    $('rdBody').innerHTML = '<div class="vs-empty"><b>Choose a valid period</b>' + esc(p.err) + '</div>'; return;
  }
  var key = p.from + '|' + p.to + '|' + p.pat.join(',');
  want = key;
  if (cache[key]) { draw(p, cache[key]); return; }
  $('printBtn').disabled = true; $('rdStatus').textContent = '—';
  $('rdBody').innerHTML = '<div class="vs-empty"><b>Loading report…</b>Reading planned visits and check-ins for this period.</div>';
  getJSON(API + '?a=report&from=' + p.from + '&to=' + p.to + (p.pat.length ? '&pat=' + p.pat.join(',') : '')).then(function (P) {
    cache[key] = P;
    if (want === key) { setNow(P.now); draw(p, P); }
  }).catch(function (err) {
    if (want !== key) return;
    $('rdBody').innerHTML = '<div class="vs-empty"><b>Could not load this report</b>' + esc(err && err.message !== 'session' ? err.message : 'Your session ended. Reload the page to sign in again.') + '</div>';
  });
}

function draw(p, P) {
  var h;
  $('printBtn').disabled = false;
  var ended = p.to < TODAY;
  $('rdStatus').textContent = ended ? 'Period ended' : (p.from > TODAY ? 'Not started yet' : 'In progress');

  var a = build(p, P), n = p.dates.length, ak = a.histDays === 0 ? 'na' : (a.histDays < n ? 'part' : 'ok');
  var includesToday = p.from <= TODAY && p.to >= TODAY, dayToday = (R.mode === 'day' && p.from === TODAY);
  var html = '';

  /* ---- attendance availability banner ---- */
  var ic = '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 8v.01M11 12h1v5h1"/></svg>', okic = '<svg viewBox="0 0 24 24"><path d="m5 12 4.5 4.5L19 7"/></svg>';
  if (ak === 'ok') html += '<div class="vs-hist ok">' + okic + '<span>Attendance records are available for the whole period. Actual arrivals come from check-ins only; planned visits are never counted as arrivals.' + (includesToday ? ' Hours that have not finished are left out of the planned-vs-actual comparison.' : '') + '</span></div>';
  else if (ak === 'part') {
    var rest = n - a.histDays - a.futDays, why = [];
    if (a.futDays) why.push(a.futDays + ' upcoming day' + (a.futDays === 1 ? '' : 's') + ' not yet happened');
    if (rest > 0) why.push(rest + ' day' + (rest === 1 ? '' : 's') + ' with no attendance history');
    html += '<div class="vs-hist part">' + ic + '<span><b>Attendance data is incomplete.</b> Available for ' + a.histDays + ' of ' + n + ' days (' + why.join(', ') + '). Actual arrivals and comparisons only include those days.</span></div>';
  } else html += '<div class="vs-hist na">' + ic + '<span>' + (p.from > TODAY ? 'This period has not started, so there are no check-ins yet. Showing planned visits only.' : 'Attendance data is unavailable for this period. Showing planned visits only; nothing is estimated.') + '</span></div>';

  var empty = (a.planned === 0 && a.arrivals === 0);
  if (empty) {
    html += '<div class="vs-empty"><b>No planned visits in this period</b>Members haven\'t planned any visits ' + (p.from === p.to ? 'on ' + sDate(p.from) : 'between ' + sDate(p.from) + ' and ' + sDate(p.to)) + '.' + (a.cancelled ? ' (' + a.cancelled + ' cancelled plan' + (a.cancelled === 1 ? '' : 's') + ' not counted.)' : '') + '</div>';
  } else {
    /* ---- summary ---- */
    var pt = a.peak > 0 ? a.peakHours.map(hrRange).join(', ') : '—', ptLen = pt.length;
    var pct = a.cmpP > 0 ? Math.round(a.cmpA * 100 / a.cmpP) : null;
    var arrSplit = a.arrivals > 0 ? ' · ' + a.arrMem + ' member' + (a.arrMem === 1 ? '' : 's') + ', ' + a.arrWalk + ' walk-in' + (a.arrWalk === 1 ? '' : 's') : '';
    html += '<section class="rd-sec"><h2>Summary</h2><div class="g vs-stats rd-stats">' +
      '<div class="card stat hot"><div class="lab">Total planned visits<span class="tag plan">Plan</span></div><div class="big">' + a.planned + '</div><div class="m">' + (a.cancelled ? a.cancelled + ' cancelled · not counted' : 'Cancelled visits are not counted') + '</div></div>' +
      '<div class="card stat actual"><div class="lab">Total actual arrivals<span class="tag act">Actual</span></div><div class="big">' + (ak === 'na' ? '—' : a.arrivals) + '</div><div class="m">' + (ak === 'na' ? 'No attendance data' : (ak === 'part' ? 'From ' + a.histDays + ' of ' + n + ' days with check-in data' : 'From check-in records') + arrSplit) + '</div></div>' +
      '<div class="card stat"><div class="lab">Peak planned arrival hour</div><div class="big" style="font-size:' + (ptLen > 20 ? '22' : ptLen > 9 ? '27' : '46') + 'px;line-height:1.15;padding:' + (ptLen > 9 ? '8' : '0') + 'px 0">' + esc(pt) + '</div><div class="m">' + (a.peak > 0 ? a.peak + ' planned visit' + (a.peak === 1 ? '' : 's') + (n > 1 ? ' in that hour, all days combined' : '') : 'No planned visits') + '</div></div>' +
      '<div class="card stat"><div class="lab">Planned visits that arrived</div><div class="big">' + (pct === null ? '—' : pct + '%') + '</div><div class="m">' + (pct === null ? 'Nothing to compare yet' : a.cmpA + ' of ' + a.cmpP + ' matched a check-in') + '</div></div>' +
      '</div></section>';

    /* ---- hourly breakdown ---- */
    var maxC = Math.max(a.peak, 1), showAct = ak !== 'na', chart = '', axis = '', rows = '', totA = 0;
    if (showAct) Object.keys(a.acts).forEach(function (k) { if (a.acts[k] > maxC) maxC = a.acts[k]; });
    for (h = a.hMin; h < a.hMax; h++) {
      var c = a.counts[h] || 0, ac = showAct ? (a.acts[h] || 0) : 0, pk = a.peak > 0 && c === a.peak, ht = Math.round(c / maxC * 128);
      chart += '<div class="rc-col' + (pk ? ' pk' : '') + '" title="' + hrRange(h) + ': ' + c + ' planned' + (showAct ? ' · ' + ac + ' checked in' : '') + '"><span class="n">' + c + '</span><div class="bar" style="height:' + (c ? Math.max(ht, 6) : 3) + 'px">' + (showAct && ac > 0 ? '<span class="act" style="height:' + Math.max(Math.round(ac / maxC * 128), 4) + 'px"></span>' : '') + '</div></div>';
      axis += '<span>' + shortH(h) + '</span>';
      var cell;
      if (!showAct) cell = '<span class="dash">—</span>';
      else if (dayToday && h > NOW.h) cell = '<span class="dash">—</span>';
      else if (dayToday && h === NOW.h) cell = '<span class="num2">' + ac + '</span> <span class="m">so far</span>';
      else cell = '<span class="num2">' + ac + '</span>';
      totA += ac;
      rows += '<tr class="' + (pk ? 'pk' : '') + '"><td><b>' + hrRange(h) + '</b>' + (pk ? ' <span class="pill">Peak</span>' : '') + '</td><td class="num2">' + c + '</td>' +
        '<td><div class="rmini' + (pk ? ' pk' : '') + '"><i style="width:' + (a.peak ? Math.round(c * 100 / a.peak) : 0) + '%"></i></div></td>' +
        '<td>' + cell + '</td></tr>';
    }
    html += '<section class="rd-sec"><h2>Hourly breakdown</h2><div class="m">Planned arrivals per clock hour' + (n > 1 ? ', all days in the period combined' : '') + '. A visit planned for 5:30 PM counts in the 5:00 PM–6:00 PM hour.</div>' +
      '<div class="rc-wrap"><div class="rc-chart" role="img" aria-label="Planned visits per hour">' + chart + '</div><div class="rc-axis" aria-hidden="true">' + axis + '</div>' +
      '<div class="rc-legend"><span><i></i>Planned visits</span><span><i class="y"></i>Peak planned hour</span>' + (showAct ? '<span><i class="g"></i>Actual check-ins</span>' : '') + '</div></div>' +
      '<div class="tw"><table><thead><tr><th>Hour</th><th>Planned visits</th><th>Share of peak hour</th><th>Actual arrivals</th></tr></thead><tbody>' + rows + '</tbody>' +
      '<tfoot><tr><td>Total</td><td class="num2">' + a.planned + '</td><td></td><td>' + (showAct ? '<span class="num2">' + totA + '</span>' : '<span class="dash">—</span>') + '</td></tr></tfoot></table></div></section>';

    /* ---- planned vs actual ---- */
    if (ak !== 'na') {
      html += '<section class="rd-sec"><h2>Planned vs actual attendance</h2>';
      if (a.cmpP > 0) {
        html += '<div class="rd-cmp">' +
          '<div class="rd-kv"><div class="lab">Planned visits compared</div><span class="num">' + a.cmpP + '</span><span class="m">In finished hours, on days with attendance data</span></div>' +
          '<div class="rd-kv ok"><div class="lab">Arrived · matched to a check-in</div><span class="num">' + a.cmpA + '</span><span class="m">' + pct + '% of planned visits compared</span></div>' +
          '<div class="rd-kv"><div class="lab">No matching check-in</div><span class="num">' + a.cmpN + '</span><span class="m">Not classified as no-shows</span></div></div>' +
          '<p class="m" style="margin-top:10px">A planned visit is matched by member ID and planned day, and each check-in is matched to one plan only. A missing check-in alone does not confirm a no-show, and planned visits are never treated as arrivals.</p>';
      } else html += '<div class="vs-empty"><b>Nothing to compare yet</b>There are no finished hours with attendance data in this period.</div>';
      html += '</section>';
    }

    /* ---- daily breakdown (multi-day) ---- */
    if (n > 1) {
      var dr = '', tP = 0, tA = 0;
      a.days.forEach(function (dd) {
        tP += dd.planned; tA += dd.hist ? dd.arrivals : 0;
        var st = dd.hist ? '<span class="pill ok">' + (dd.date === TODAY ? 'Recorded so far' : 'Recorded') + '</span>' : (dd.date > TODAY ? '<span class="pill gr">Upcoming</span>' : '<span class="pill gr">Not available</span>');
        dr += '<tr><td><b>' + wkd(dd.date) + ' ' + sDay(dd.date) + '</b></td><td class="num2">' + dd.planned + '</td><td>' + (dd.hist ? '<span class="num2">' + dd.arrivals + '</span>' : '<span class="dash">—</span>') + '</td>' +
          '<td>' + (dd.hist && dd.cmpP > 0 ? dd.cmpA + ' <span class="m">of ' + dd.cmpP + ' planned</span>' : '<span class="dash">—</span>') + '</td><td>' + st + '</td></tr>';
      });
      html += '<section class="rd-sec"><h2>Daily breakdown</h2><div class="tw"><table><thead><tr><th>Date</th><th>Planned visits</th><th>Actual arrivals</th><th>Arrived from plan</th><th>Attendance data</th></tr></thead><tbody>' + dr + '</tbody>' +
        '<tfoot><tr><td>Total</td><td class="num2">' + tP + '</td><td>' + (ak === 'na' ? '<span class="dash">—</span>' : '<span class="num2">' + tA + '</span>') + '</td><td></td><td></td></tr></tfoot></table></div></section>';
    }

    /* ---- historical patterns ---- */
    html += '<section class="rd-sec"><h2>Historical patterns</h2>' + patternHtml(p, a, P) + '</section>';
  }

  /* ---- notes ---- */
  html += '<section class="rd-sec"><h2>Notes</h2><ul class="rd-notes">' +
    '<li>All times use ' + esc(BOOT.tzText || 'Asia/Manila (PHT, UTC+8)') + '.</li>' +
    '<li>Planned visits are what members intend, from the app or booked for them at the front desk. They are not arrivals. Cancelled plans are excluded.</li>' +
    '<li>Actual arrivals come from check-in records only (members and walk-ins), and each check-in is counted once.</li>' +
    '<li>A day counts as having attendance data when check-ins were recorded on it. Days with no records are shown as unavailable, never as zero arrivals.</li>' +
    '<li>Daily arrival totals are not current gym occupancy. Live occupancy is on the Overview page.</li>' +
    '<li>Peak hour compares planned counts only. No visitor numbers are predicted or estimated.</li></ul></section>';

  $('rdBody').innerHTML = html;
}

/* ---- report events ---- */
function shiftPeriod(dir) {
  if (R.mode === 'day') R.anchor = shift(R.anchor, dir);
  else if (R.mode === 'week') R.anchor = shift(R.anchor, 7 * dir);
  else if (R.mode === 'month') R.anchor = monthShift(R.anchor, dir);
  else if (R.from && R.to && R.from <= R.to) { var span = datesIn(R.from, R.to).length; R.from = shift(R.from, span * dir); R.to = shift(R.to, span * dir); }
  renderReport();
}
$('rpNav').addEventListener('submit', function (e) { e.preventDefault(); });
$('rpPrev').onclick = function () { shiftPeriod(-1); };
$('rpNext').onclick = function () { shiftPeriod(1); };
$('rpNow').onclick = function () { R.anchor = TODAY; if (R.mode === 'custom') { R.from = shift(TODAY, -6); R.to = TODAY; } renderReport(); };
$('rpDate').onchange = function (e) { if (e.target.value) { R.anchor = e.target.value; renderReport(); } };
$('rpMonth').onchange = function (e) { if (e.target.value) { R.anchor = e.target.value + '-01'; renderReport(); } };
$('rpFrom').onchange = function (e) { R.from = e.target.value; renderReport(); };
$('rpEnd').onchange = function (e) { R.to = e.target.value; renderReport(); };
document.querySelectorAll('#rpChips .chip').forEach(function (b) { b.onclick = function () { R.mode = b.dataset.p; renderReport(); }; });

/* ---- tabs + print ---- */
function showTab(rep) {
  $('viewSched').hidden = rep; $('viewRep').hidden = !rep;
  document.body.classList.toggle('on-report', rep);
  $('tabSched').setAttribute('aria-selected', String(!rep)); $('tabRep').setAttribute('aria-selected', String(rep));
  try { history.replaceState(null, '', location.pathname + location.search + (rep ? '#reports' : '')); } catch (e) { /* ignore */ }
  if (rep) renderReport(); else poll();
}
$('tabSched').onclick = function () { showTab(false); };
$('tabRep').onclick = function () { showTab(true); };
$('printBtn').onclick = function () { stamp(); window.print(); };   /* native browser print / Save as PDF */
window.addEventListener('beforeprint', function () { if (!$('viewRep').hidden) stamp(); });

render();
if (location.hash === '#reports') showTab(true);
})();
