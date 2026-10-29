<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

/* Which day the Expected Visits board shows (?date=yyyy-mm-dd, default today) */
$day = (string)($_GET['date'] ?? $_POST['back'] ?? '');
if (!valid_date($day)) $day = today();
$back = 'visits.php?date=' . urlencode($day);

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = $_POST['action'] ?? '';

    if ($act === 'add') {
        $mid = strtoupper(trim((string)($_POST['mid'] ?? '')));
        $date = (string)($_POST['date'] ?? '');
        $time = (string)($_POST['time'] ?? '');
        $mem = valid_member_id($mid) ? member_doc($mid) : null;
        if (!is_array($mem) || !valid_date($date) || !preg_match('/^([01]\d|2[0-3]):[0-5]\d$/', $time)) {
            flash('Choose a member, a date and a time.', 'err');
        } elseif ($date < today()) {
            flash('Pick today or a future date.', 'err');
        } elseif (empty($mem['exp']) || days_left($mem['exp']) < 0 || $mem['exp'] < $date) {
            flash('That member has no active pass on that date (no plan yet, or it will be expired).', 'err');
        } else {
            try {
                [$ok, $msg] = vs_book($mem, $mid, $date, $time);
            } catch (RuntimeException $ex) {
                [$ok, $msg] = [false, $ex->getMessage()];
            }
            if ($ok) {
                notify_member($mid, 'Visit reminder', 'Your visit is scheduled for ' . fmt_date($date, 'D, M j')
                    . ' at ' . date('g:i A', strtotime($date . ' ' . $time)) . '.');
                audit('visit.create', $mid, $date . ' ' . $time);
                flash($msg);
                redirect('visits.php?date=' . urlencode($date));
            }
            flash($msg, 'err');
        }
    } elseif (in_array($act, ['in', 'x'], true)) {
        $key = preg_replace('/[^A-Za-z0-9_\-]/', '', (string)($_POST['key'] ?? ''));
        $v = $key !== '' ? (visits_all()[$key] ?? null) : null;
        if (is_array($v) && ($v['st'] ?? '') === 'Scheduled') {
            if ($act === 'x') {
                try {
                    vs_cancel($key, $v);
                    audit('visit.cancel', (string)($v['mid'] ?? ''), $key);
                    flash('Visit cancelled. Its place is free again.');
                } catch (RuntimeException $ex) {
                    flash($ex->getMessage(), 'err');
                }
            } else {
                $cur = !empty((member_doc((string)$v['mid']) ?? [])['inside']);
                if ($cur) {
                    // already inside: just mark this visit as attended, don't check them out
                    [$ok, $msg] = [true, ''];
                } else {
                    [$ok, $msg] = process_scan($v['mid']);
                }
                if ($ok) {
                    visit_set_status($key, 'Checked in');
                    flash('Checked in');
                } else {
                    flash($msg, 'err');
                }
            }
        }
    } elseif ($act === 'repair') {
        try {
            $n = vs_repair($day);
            flash($n === 0 ? 'Slot counts were already correct.' : 'Slot counts corrected for ' . $n . ' hour(s).');
        } catch (RuntimeException $ex) {
            flash($ex->getMessage(), 'err');
        }
    }
    redirect($back);
}


/* ---------- Page: Expected visits board + Reports (layout follows visit-scheduling-preview-v3) ---------- */
try {
    $payload = vs_day_payload($day);         // first paint; other days and the reports come from visits_api.php
    $loadError = null;
} catch (RuntimeException $ex) {
    $payload = ['date' => $day, 'now' => vs_now(), 'hours' => vs_hours($day), 'capacity' => vs_capacity(),
                'hist' => false, 'visits' => [], 'sig' => '', 'drift' => []];
    $loadError = $ex->getMessage();
}
[, $memberInfo] = vs_member_maps();          // session-cached, so the form below costs no extra read
uasort($memberInfo, fn($a, $b) => strcasecmp($a['fn'] . ' ' . $a['ln'], $b['fn'] . ' ' . $b['ln']));
[$openH, $closeH] = vs_hours($day);
$tz = date_default_timezone_get();
$tzText = $tz === 'Asia/Manila' ? 'Asia/Manila (PHT, UTC+8)' : $tz;

$boot = [
    'day' => $payload,
    'csrf' => csrf(),
    'api' => 'visits_api.php',
    'gym' => (string)cfg('gym_name'),
    'tzText' => $tzText,
    'maxSpan' => VS_MAX_SPAN,
    'loadError' => $loadError,
];

page_start('Visit Scheduling', 'visits');
?>
<link rel="stylesheet" href="assets/visits.css?v=<?= (int)@filemtime(__DIR__ . '/assets/visits.css') ?>">

  <div class="top">
    <div>
      <h1>Visit <em>Scheduling</em></h1>
      <p class="sub">Members' <b>planned</b> visits, to anticipate how busy the gym will be. Plans are not reservations.</p>
    </div>
    <span class="vs-tz" title="All times use the gym's local time"><i></i>Philippine Time (PHT, UTC+8)</span>
  </div>

  <div class="vs-note" role="note">
    <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 8v.01M11 12h1v5h1"/></svg>
    <div><b>For crowd anticipation only.</b> A planned visit is what a member <em>intends</em> to do from the app. It isn't a booking: nothing needs approval and it doesn't open the door. Each hour takes up to <?= (int)vs_capacity() ?> planned visits, the same limit members see in the app. Real attendance comes from check-ins and check-outs.</div>
  </div>

  <!-- ============ view tabs ============ -->
  <div class="vs-tabs" role="tablist" aria-label="Visit Scheduling sections">
    <button class="vs-tab" type="button" role="tab" id="tabSched" aria-selected="true" aria-controls="viewSched">
      <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/></svg>Expected visits</button>
    <button class="vs-tab" type="button" role="tab" id="tabRep" aria-selected="false" aria-controls="viewRep">
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 3h9l4 4v14H6z"/><path d="M14 3v5h5M9 13h7M9 17h7M9 9h2"/></svg>Reports</button>
  </div>

  <div id="viewSched" role="tabpanel" aria-labelledby="tabSched">

  <!-- ============ date + filters ============ -->
  <div class="vs-toolbar">
    <form class="vs-nav" id="dayNav" method="get" action="visits.php" aria-label="Choose date">
      <button class="btn gh sm" type="button" id="prevDay" aria-label="Previous day">‹</button>
      <input type="date" id="day" name="date" value="<?= e($day) ?>" aria-label="Show day">
      <button class="btn gh sm" type="button" id="nextDay" aria-label="Next day">›</button>
      <button class="btn gh sm" type="button" id="todayBtn">Today</button>
    </form>
    <div class="chips" id="whenChips" role="group" aria-label="Show">
      <button class="chip on" type="button" data-w="all">All</button>
      <button class="chip" type="button" data-w="up">Upcoming</button>
      <button class="chip" type="button" data-w="past">Past</button>
    </div>
    <label class="vs-sw"><input type="checkbox" id="showCx"> Show cancelled</label>
  </div>

  <!-- ============ summary ============ -->
  <div class="g vs-stats" id="stats"></div>

  <!-- ============ expected visits board ============ -->
  <div class="card vs-board" style="margin-top:16px">
    <div class="vs-head">
      <div>
        <div class="t" id="boardTitle">Expected visits</div>
        <div class="m" id="boardSub"></div>
      </div>
      <span class="tag plan" style="margin:0">Planned = intention, not attendance</span>
    </div>
    <div id="board" aria-live="polite"><p class="m" style="margin-top:14px">Loading planned visits…</p></div>
  </div>

  <!-- ============ crowd anticipation report ============ -->
  <div class="card vs-rep" style="margin-top:16px">
    <div class="vs-head">
      <div>
        <div class="t">Crowd anticipation</div>
        <div class="m" id="repSub"></div>
      </div>
      <label class="vs-sw"><input type="checkbox" id="cmp" checked> Compare with actual attendance</label>
    </div>

    <div class="vs-chart" id="chart" role="img" aria-label="Planned visits per hour"></div>
    <div class="vs-axis" id="axis" aria-hidden="true"></div>
    <div class="vs-legend">
      <span><i></i>Planned visits</span>
      <span><i class="y"></i>Higher number of planned arrivals (vs. the rest of this day)</span>
      <span id="lgAct"><i class="g"></i>Actual check-ins (history)</span>
      <span id="lgNow"><i class="r"></i>Current hour</span>
    </div>

    <div id="histNote"></div>

    <div class="tw" style="margin-top:12px;padding:0"><table>
      <thead><tr><th>Hour</th><th>Planned visits</th><th></th><th>Planned arrivals</th><th class="cmpcol">Actual check-ins</th></tr></thead>
      <tbody id="repRows"></tbody>
    </table></div>
    <p class="m" style="margin-top:12px">“Higher” only compares hours <i>within the same day</i>, using planned counts. No visitor numbers are predicted. Actual gym occupancy is on the Overview page and is never combined with planned arrivals.</p>
  </div>

  <!-- ============ desk booking (kept from the previous page) ============ -->
  <details class="card vs-add no-print" id="addVisit">
    <summary><span class="t">Schedule a visit for a member</span><span class="m">Front desk · counts toward the same <?= (int)vs_capacity() ?>-per-hour limit as the app</span></summary>
    <form method="post" action="visits.php">
      <?= csrf_field() ?><input type="hidden" name="action" value="add"><input type="hidden" name="back" value="<?= e($day) ?>">
      <div class="f2 vs-form">
        <div><label for="mid">Member</label><select id="mid" name="mid" required>
          <option value="">Choose a member</option>
          <?php foreach ($memberInfo as $mid => $mi): ?><option value="<?= e($mid) ?>"><?= e(trim($mi['fn'] . ' ' . $mi['ln'])) ?> · <?= e($mid) ?></option><?php endforeach; ?>
        </select></div>
        <div><label for="date">Date</label><input id="date" name="date" type="date" min="<?= today() ?>" value="<?= e(max($day, today())) ?>" required></div>
        <div><label for="time">Time (any minute)</label><input id="time" name="time" type="time" step="60" value="<?= e(sprintf('%02d:00', max($openH, min($closeH - 1, (int)date('G') + 1)))) ?>" required></div>
        <button class="btn">+ Add</button>
      </div>
      <p class="m" style="margin-top:8px">The visit counts in the hour it falls in (10:20 → 10:00 – 10:59 AM). Open Mon–Fri <?= e(vs_range_text(vs_cfg()['weekday'])) ?>, Sat–Sun <?= e(vs_range_text(vs_cfg()['weekend'])) ?>. A full hour is refused.</p>
    </form>
  </details>
  </div><!-- /viewSched -->

  <!-- ============ REPORTS ============ -->
  <div id="viewRep" role="tabpanel" aria-labelledby="tabRep" hidden>

    <div class="card rc-controls">
      <div class="rc-row">
        <div class="chips" id="rpChips" role="group" aria-label="Report period">
          <button class="chip on" type="button" data-p="day">Daily</button>
          <button class="chip" type="button" data-p="week">Weekly</button>
          <button class="chip" type="button" data-p="month">Monthly</button>
          <button class="chip" type="button" data-p="custom">Custom range</button>
        </div>
        <button class="btn rc-print" id="printBtn" type="button" title="Opens your browser's print dialog. Choose “Save as PDF” to save a copy.">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 9V3h10v6M7 17H4a1 1 0 0 1-1-1v-6a1 1 0 0 1 1-1h16a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-3"/><rect x="7" y="14" width="10" height="7" rx="1"/></svg>
          Print Report</button>
      </div>
      <div class="rc-row">
        <form class="rc-nav" id="rpNav" aria-label="Choose reporting period">
          <button class="btn gh sm" type="button" id="rpPrev" aria-label="Previous period">‹</button>
          <input type="date" id="rpDate" aria-label="Report date">
          <input type="month" id="rpMonth" aria-label="Report month" hidden>
          <input type="date" id="rpFrom" aria-label="From date" hidden>
          <span class="to" id="rpTo" hidden>to</span>
          <input type="date" id="rpEnd" aria-label="To date" hidden>
          <button class="btn gh sm" type="button" id="rpNext" aria-label="Next period">›</button>
          <button class="btn gh sm" type="button" id="rpNow">This period</button>
        </form>
        <span class="m" id="rpHint"></span>
      </div>
      <p class="m" style="margin-top:12px">Print Report opens the browser's print dialog, formatted for A4. Choose <b>Save as PDF</b> as the destination to keep a copy.</p>
      <div class="rc-msg bad" id="rpErr" role="alert" hidden></div>
    </div>

    <article class="card rdoc" id="reportDoc" aria-live="polite">
      <header class="rd-head">
        <div class="rd-brand">
          <img class="rd-logo" id="rdLogo" src="assets/logo.png" alt="" width="54" height="54">
          <div>
            <div class="rd-title">FitSync <em>—</em> Visit Scheduling Report</div>
            <div class="rd-org"><?= e(cfg('gym_name')) ?> · Gym administration</div>
          </div>
        </div>
        <div class="rd-type"><span>Report type</span><b id="rdType"></b></div>
      </header>

      <div class="rd-meta">
        <div><div class="lab">Reporting period</div><b id="rdPeriod"></b></div>
        <div><div class="lab">Period status</div><b id="rdStatus"></b></div>
        <div><div class="lab">Generated</div><b id="rdGen"></b></div>
        <div><div class="lab">Time zone</div><b><?= e($tzText) ?></b></div>
      </div>

      <div id="rdBody"></div>

      <footer class="rd-foot">
        <span>FitSync Admin · Visit Scheduling Report</span>
        <span id="rdFoot"></span>
      </footer>
    </article>
  </div><!-- /viewRep -->

<script type="application/json" id="vsBoot"><?= json_encode($boot, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT | JSON_INVALID_UTF8_SUBSTITUTE) ?></script>
<script src="assets/visits.js?v=<?= (int)@filemtime(__DIR__ . '/assets/visits.js') ?>"></script>
<?php page_end();
