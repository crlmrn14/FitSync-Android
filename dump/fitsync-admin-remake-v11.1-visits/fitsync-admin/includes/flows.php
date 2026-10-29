<?php
declare(strict_types=1);

/* =====================================================================
 * Customer flows (walk-ins, membership payments from the app, closing time)
 *
 *   walkins/{WALK-0001}  name, phone, lead, grp (GRP-0001 or ''), code (FSW-XXXXXXXX), pay (payment id),
 *                        status: ready (paid, not scanned) -> running -> paused -> done
 *                        rem (seconds), t0, price, created, by, ck, ended, reason, method,
 *                        noapp (1 = no app / no phone: staff checks them in and out, no QR needed; 0 = normal)
 *   requests/{FSR-XXXXXXXX}  written by the Android app when a member asks to pay for a plan:
 *                        uid (users doc id), plan (rate name) or rateId, status (pending | paid | cancelled),
 *                        createdAt (ms). The website fills in paidAt, paymentNo, checkedIn.
 * ===================================================================== */

/** Run $fn while holding the same lock the front-desk scanner uses (one scan / payment at a time). */
function with_scan_lock(callable $fn)
{
    $lock = @fopen(sys_get_temp_dir() . '/fitsync-scan.lock', 'c');
    if ($lock) {
        flock($lock, LOCK_EX);
    }
    try {
        return $fn();
    } finally {
        if ($lock) {
            flock($lock, LOCK_UN);
            fclose($lock);
        }
    }
}

/* ---------------------------------------------------------------------
 * Public address used inside the QR codes (customers open it with their phone camera)
 * ------------------------------------------------------------------- */
function public_base_url(): string
{
    $u = trim((string)cfg('public_url'));
    if ($u !== '' && preg_match('#^https?://[A-Za-z0-9.\-:\[\]]+(/[A-Za-z0-9._~\-/]*)?$#', $u) === 1) {
        return rtrim($u, '/');
    }
    $host = (string)($_SERVER['HTTP_HOST'] ?? 'localhost');
    if (preg_match('/^[A-Za-z0-9.\-:\[\]]{1,100}$/', $host) !== 1) {
        $host = 'localhost';
    }
    $dir = rtrim(str_replace('\\', '/', dirname((string)($_SERVER['SCRIPT_NAME'] ?? '/'))), '/');
    return (is_https() ? 'https' : 'http') . '://' . $host . $dir;
}

function pass_url(string $code): string
{
    return public_base_url() . '/checkin.php?c=' . rawurlencode($code);
}

/** True when the QR address would only work on this computer (a phone cannot open "localhost"). */
function public_url_is_local(): bool
{
    $h = strtolower((string)parse_url(public_base_url(), PHP_URL_HOST));
    return in_array($h, ['localhost', '127.0.0.1', '::1', '[::1]'], true);
}

/* ---------------------------------------------------------------------
 * Closing time (Overview shows it as settings "hours", e.g. 10:00 PM)
 * ------------------------------------------------------------------- */
/** Unix time the gym closes on the given day (Y-m-d, default today). 0 if the closing time is not set. */
function gym_close_ts(?string $ymd = null): int
{
    static $hours = null;                      // read the setting once per request, not once per walk-in row
    if ($hours === null) {
        $hours = trim((string)(settings()['hours'] ?? ''));
    }
    $h = $hours;
    if ($h === '') {
        return 0;
    }
    $t = strtotime(($ymd ?? today()) . ' ' . $h);
    return $t === false ? 0 : (int)$t;
}

/**
 * Should a walk-in session be cut at closing time? OFF by default: every walk-in gets the FULL paid time
 * (e.g. 3 hours) counted from THEIR OWN check-in. Before, a check-in near closing was shortened to "time until
 * closing", so every late check-in showed the same end time as the one before it.
 * Add 'walkin_stop_at_closing' => true to config.php to bring the old behaviour back.
 */
function walkin_stop_at_closing(): bool
{
    return (bool)cfg('walkin_stop_at_closing');
}

/** Seconds a new check-in gets. Always the full paid time unless walkin_stop_at_closing is on. */
function walkin_session_seconds(int $full, int $now): int
{
    $full = max(60, $full);
    if (!walkin_stop_at_closing()) {
        return $full;                                   // fresh timer from this person's own IN time
    }
    $close = gym_close_ts(date('Y-m-d', $now));
    if ($close > 0 && ($close - $now) < $full) {
        return max(0, $close - $now);
    }
    return $full;
}

/**
 * Members who forgot to check out are checked out at closing time. Runs at most once a minute per
 * staff session, on every staff page.
 */
function sweep_closing(): void
{
    if (!empty($_SESSION['sweep_t']) && time() - (int)$_SESSION['sweep_t'] < 60) {
        return;
    }
    $_SESSION['sweep_t'] = time();
    try {
        $now = time();
        $rows = db()->getReference('checkins')->orderByKey()->limitToLast(300)->getValue() ?: [];
        $closed = [];
        foreach ($rows as $key => $c) {
            if (!is_array($c) || !empty($c['out']) || !empty($c['walk'])) {
                continue;                              // walk-ins are closed by their own timer
            }
            $in = (int)($c['in'] ?? 0);
            if ($in <= 0) {
                continue;
            }
            $close = gym_close_ts(date('Y-m-d', $in));
            if ($close > $in && $now >= $close) {
                db()->getReference('checkins/' . $key . '/out')->set($close);
                db()->getReference('checkins/' . $key . '/auto')->set(true);
                $rows[$key]['out'] = $close;
                $closed[(string)($c['mid'] ?? '')] = 1;
            }
        }
        foreach (array_keys($closed) as $mid) {
            $still = 0;
            foreach ($rows as $c) {
                if (is_array($c) && (string)($c['mid'] ?? '') === $mid && empty($c['out'])) {
                    $still = 1;
                }
            }
            $m = ($mid !== '') ? member_doc($mid) : null;
            if ($still === 0 && is_array($m)) {
                db()->getReference('users/' . $m['doc'] . '/inside')->set(false);
            }
        }
        if ($closed) {
            occupancy_sync();
        }
    } catch (Throwable $t) {
        error_log('[FitSync] closing sweep failed: ' . $t->getMessage());
    }
}

/* ---------------------------------------------------------------------
 * Pass codes
 * ------------------------------------------------------------------- */
function new_pass_code(string $prefix, array $taken): string
{
    $alpha = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';        // no 0/O/1/I, easy to read and type
    do {
        $c = $prefix . '-';
        for ($i = 0; $i < 8; $i++) {
            $c .= $alpha[random_int(0, strlen($alpha) - 1)];
        }
    } while (isset($taken[$c]));
    return $c;
}

function valid_pass_code(string $c, string $prefix): bool
{
    return preg_match('/^' . $prefix . '-[A-Z0-9]{8}$/', $c) === 1;
}

/** What the scanner read -> the code inside it (a pass URL gives its FSW code; anything else is returned as typed). */
function scan_extract(string $raw): string
{
    $raw = trim($raw);
    if (preg_match('/(?:^|[?&])c=(FSW-[A-Za-z0-9]{8})(?:$|[&#])/i', $raw, $m) === 1) {
        return strtoupper($m[1]);
    }
    if (preg_match('/^(FSW|FSR)-[A-Za-z0-9]{8}$/i', $raw) === 1) {
        return strtoupper($raw);
    }
    return $raw;
}

/* ---------------------------------------------------------------------
 * Payment fields shared by the walk-in desk, app receipts and the Payments page
 * ------------------------------------------------------------------- */
function pay_channels(): array
{
    return ['GCash', 'Maya', 'Bank transfer', 'Card'];
}

/** Cash / Online fields. The page calls window.pfSetAmount(n) whenever the amount due changes. */
function payment_fields_html(int $amount): string
{
    $h = '<div class="pf" id="pf" data-amount="' . $amount . '">';
    $h .= '<label>Payment</label><div class="chips" style="margin:6px 0 4px">';
    $h .= '<label class="chip on" id="pf-c1"><input type="radio" name="method" value="Cash" checked hidden>Cash</label>';
    $h .= '<label class="chip" id="pf-c2"><input type="radio" name="method" value="Online" hidden>Online</label></div>';
    $h .= '<div id="pf-cash"><label for="pf_tend">Cash received (₱)</label>'
        . '<input id="pf_tend" name="tendered" type="number" min="0" step="1" inputmode="numeric">'
        . '<div class="m" id="pf-change" style="margin-top:4px"></div></div>';
    $h .= '<div id="pf-online" hidden><label for="pf_ch">Paid through</label><select id="pf_ch" name="channel">';
    foreach (pay_channels() as $c) {
        $h .= '<option>' . e($c) . '</option>';
    }
    $h .= '</select><label for="pf_ref">Reference number</label>'
        . '<input id="pf_ref" name="ref" maxlength="40" autocomplete="off" placeholder="From the payment confirmation">'
        . '<div class="m" style="margin-top:4px">Check the payment arrived before you continue.</div></div>';
    $h .= '</div>';
    return $h;
}

function payment_fields_js(): string
{
    return <<<'JS'
(function () {
  var pf = document.getElementById('pf');
  if (!pf) { return; }
  var amount = parseInt(pf.getAttribute('data-amount') || '0', 10);
  var cash = document.getElementById('pf-cash'), online = document.getElementById('pf-online');
  var tend = document.getElementById('pf_tend'), ref = document.getElementById('pf_ref');
  var chg = document.getElementById('pf-change');
  var radios = pf.querySelectorAll('input[name=method]');
  function method() { for (var i = 0; i < radios.length; i++) { if (radios[i].checked) { return radios[i].value; } } return 'Cash'; }
  function peso(n) { return '₱' + Number(n).toLocaleString('en-US'); }
  function paint() {
    var m = method();
    document.getElementById('pf-c1').className = 'chip' + (m === 'Cash' ? ' on' : '');
    document.getElementById('pf-c2').className = 'chip' + (m === 'Online' ? ' on' : '');
    cash.hidden = (m !== 'Cash'); online.hidden = (m !== 'Online');
    tend.required = (m === 'Cash'); ref.required = (m === 'Online');
    var t = parseInt(tend.value || '0', 10);
    chg.textContent = (m === 'Cash' && tend.value !== '') ? (t >= amount ? 'Change: ' + peso(t - amount) : 'Short by ' + peso(amount - t)) : '';
  }
  for (var i = 0; i < radios.length; i++) { radios[i].addEventListener('change', paint); }
  tend.addEventListener('input', paint);
  window.pfSetAmount = function (n) { amount = n; pf.setAttribute('data-amount', String(n)); paint(); };
  paint();
})();
JS;
}

/** Validate the fields above. Returns [payment fields | null, error message]. */
function payment_from_post(int $amount): array
{
    $method = (string)($_POST['method'] ?? 'Cash');
    if ($method === 'Online') {
        $ref = clean_text((string)($_POST['ref'] ?? ''), 40);
        $ch = (string)($_POST['channel'] ?? 'GCash');
        if (in_array($ch, pay_channels(), true) === false) {
            $ch = 'GCash';
        }
        if (strlen($ref) < 4) {
            return [null, 'Enter the reference number from the online payment.'];
        }
        foreach (payments_all() as $p) {                // one reference number can only pay once
            if ($p['status'] === 'paid' && strcasecmp((string)pick($p, 'ref', ''), $ref) === 0) {
                return [null, 'That reference number was already used for ' . $p['no'] . '.'];
            }
        }
        return [['method' => 'Online', 'channel' => $ch, 'ref' => $ref, 'tendered' => $amount], ''];
    }
    $tendered = (int)round((float)($_POST['tendered'] ?? 0));
    if ($tendered < $amount) {
        return [null, 'Cash received is less than the amount due (' . peso($amount) . ').'];
    }
    return [['method' => 'Cash', 'channel' => '', 'ref' => '', 'tendered' => $tendered], ''];
}

/* ---------------------------------------------------------------------
 * Walk-in passes
 * ------------------------------------------------------------------- */
function valid_group_id(string $id): int
{
    return preg_match('/^GRP-\d{4,8}$/', $id) === 1 ? 1 : 0;
}

function walkin_next_group(array $walk): string
{
    $max = 0;
    foreach ($walk as $w) {
        if (preg_match('/^GRP-(\d+)$/', (string)pick($w, 'grp', ''), $x) === 1 && (int)$x[1] > $max) {
            $max = (int)$x[1];
        }
    }
    return 'GRP-' . str_pad((string)($max + 1), 4, '0', STR_PAD_LEFT);
}

/** The walk-ins behind a reference: one WALK-id, or every person in a GRP-id. */
function walkins_of(array $walk, string $ref): array
{
    $out = [];
    foreach ($walk as $id => $w) {
        if ((string)$id === $ref || (string)pick($w, 'grp', '') === $ref) {
            $out[(string)$id] = $w;
        }
    }
    return $out;
}

function walkin_by_code(string $code): ?array
{
    foreach (walkins_all(1) as $w) {
        if ((string)pick($w, 'code', '') === $code) {
            return $w;
        }
    }
    return null;
}

/**
 * Staff took the name, phone and payment: create one paid pass per person and ONE combined payment.
 * $pay comes from payment_from_post(). Returns [reference to show (WALK-id or GRP-id), payment id].
 */
function walkin_issue(string $lead, string $phone, int $size, array $guestNames, array $pay, int $noApp = 0): array
{
    return with_scan_lock(function () use ($lead, $phone, $size, $guestNames, $pay, $noApp) {
        $now = time();
        $r = wrate();
        $price = (int)$r['price'];
        $secs = max(60, (int)$r['mins'] * 60);
        $walk = walkins_all(1);
        $taken = [];
        foreach ($walk as $w) {
            if ((string)pick($w, 'code', '') !== '') {
                $taken[(string)$w['code']] = 1;
            }
        }
        $grp = ($size > 1) ? walkin_next_group($walk) : '';
        $sim = $walk;
        $ids = [];
        $docs = [];
        for ($i = 0; $i < $size; $i++) {
            $id = walkin_next_id($sim);
            $sim[$id] = [];
            $name = $lead;
            if ($i > 0) {
                $g = trim((string)($guestNames[$i - 1] ?? ''));
                $name = ($g !== '') ? $g : $lead . ' · guest ' . ($i + 1);
            }
            $code = '';                                 // staff-managed walk-ins get no QR code
            if ($noApp === 0) {
                $code = new_pass_code('FSW', $taken);
                $taken[$code] = 1;
            }
            $ids[] = $id;
            $docs[$id] = [
                'name' => $name, 'lead' => $lead, 'phone' => $phone, 'grp' => $grp, 'code' => $code,
                'status' => 'ready', 'rem' => $secs, 't0' => 0, 'price' => $price, 'created' => $now,
                'by' => (string)$_SESSION['admin'], 'ck' => '', 'ended' => 0, 'reason' => '',
                'method' => (string)$pay['method'], 'noapp' => $noApp,
            ];
        }
        $ref = ($grp !== '') ? $grp : $ids[0];
        $payId = payment_record($pay + [
            'item' => (string)$r['name'] . ($size > 1 ? ' × ' . $size : ''), 'cat' => 'Walk-in',
            'rate_id' => (string)($r['id'] ?? ''), 'amount' => $price * $size, 'payer' => $lead,
            'wid' => $ref, 'wids' => implode(',', $ids), 'grp' => $grp,
        ]);
        foreach ($docs as $id => $d) {
            $d['pay'] = $payId;
            db()->getReference('walkins/' . $id)->set($d);
        }
        walkins_all(1);
        return [$ref, $payId];
    });
}

/** Check a paid walk-in pass in (QR scanned by the customer or by staff). Starts the timer. Returns [ok, message]. */
function walkin_checkin(string $wid, string $by): array
{
    return with_scan_lock(function () use ($wid, $by) {
        $now = time();
        $walk = walkins_all(1);
        $w = $walk[$wid] ?? null;
        if (!is_array($w)) {
            return [false, 'Walk-in pass not found.'];
        }
        $name = (string)$w['name'];
        $st = (string)$w['status'];
        if ($st === 'running' || $st === 'paused') {
            return [false, $name . ' is already checked in.'];
        }
        if ($st === 'done') {
            return [false, 'This pass was already used or cancelled.'];
        }
        if ($st !== 'ready') {
            return [false, 'This pass is not paid yet. Please pay at the front desk first.'];
        }
        if (gym_is_open() === 0) {
            return [false, 'The gym is closed right now.'];
        }
        $secs = walkin_session_seconds((int)pick($w, 'rem', 0), $now);
        if ($secs <= 0) {
            return [false, 'The gym has closed for today.'];
        }
        $inside = 0;
        foreach (members() as $x) {
            if (!empty($x['inside'])) {
                $inside++;
            }
        }
        $inside += walkin_live_count($walk);
        if ($inside >= (int)settings()['cap']) {
            return [false, 'The gym is at capacity (' . settings()['cap'] . '). Please wait a moment.'];
        }
        $ref = db()->getReference('checkins')->push([
            'mid' => $wid, 'in' => $now, 'out' => 0, 'by' => $by, 'walk' => 1,
        ]);
        db()->getReference('walkins/' . $wid)->update([
            'status' => 'running', 't0' => $now, 'rem' => $secs, 'ck' => $ref->getKey(),
        ]);
        walkins_all(1);
        occupancy_sync();
        return [true, $name . ' checked in at ' . date('g:i A', $now) . ' — timer started (' . scan_duration_text($secs) . ').'];
    });
}

/** A voided payment cancels the passes that were bought with it and not used yet. */
function walkin_void_passes(string $payId): int
{
    $n = 0;
    foreach (walkins_all(1) as $id => $w) {
        if ((string)pick($w, 'pay', '') === $payId && (string)$w['status'] === 'ready') {
            db()->getReference('walkins/' . $id)->update(['status' => 'done', 'reason' => 'cancelled', 'ended' => time()]);
            $n++;
        }
    }
    return $n;
}

/* ---------------------------------------------------------------------
 * Members: plan changes and check-in after payment
 * ------------------------------------------------------------------- */
/** Write the plan + expiry the app reads (users/{uid}: membershipType, membershipExp). */
function member_plan_set(string $mid, string $type, string $exp): bool
{
    $m = member_doc($mid);
    if (!is_array($m)) {
        return false;
    }
    db()->getReference('users/' . $m['doc'])->update(['membershipType' => $type, 'membershipExp' => $exp]);
    return true;
}

/** Check a member in, but never check them OUT by accident. Returns [ok, message]. */
function member_try_checkin(string $mid): array
{
    $m = member_doc($mid);
    if (!is_array($m)) {
        return [false, 'Member not found.'];
    }
    if (!empty($m['inside'])) {
        return [true, trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')) . ' is already inside.'];
    }
    return process_scan($mid);
}

/* ---------------------------------------------------------------------
 * Membership requests created in the app (the unpaid QR receipt)
 * ------------------------------------------------------------------- */
function request_load(string $code): ?array
{
    if (valid_pass_code($code, 'FSR') === false) {
        return null;
    }
    $r = db()->getReference('requests/' . $code)->getValue();
    if (!is_array($r) || $r === []) {
        return null;
    }
    $made = (int)pick($r, 'createdAt', 0);
    if ($made > 99999999999) {
        $made = intdiv($made, 1000);                      // the app stores milliseconds
    }
    return [
        'code' => $code,
        'uid' => (string)pick($r, 'uid', ''),
        'plan' => (string)pick($r, 'plan', ''),
        'rateId' => (string)pick($r, 'rateId', ''),
        'status' => (string)pick($r, 'status', 'pending'),
        'created' => $made,
    ];
}

/** The Gym rate the request is for. The price always comes from the Rates page, never from the app. */
function request_rate(array $q): ?array
{
    $g = gym_rates();
    if ($q['rateId'] !== '' && isset($g[$q['rateId']])) {
        return $g[$q['rateId']];
    }
    foreach ($g as $r) {
        if ($q['plan'] !== '' && strcasecmp($r['name'], $q['plan']) === 0) {
            return $r;
        }
    }
    return null;
}

function request_member(array $q): ?array
{
    foreach (members() as $m) {
        if ($m['doc'] === $q['uid']) {
            return $m;
        }
    }
    return null;
}

/* ---------------------------------------------------------------------
 * App payments (Batch 2): the app pays online (GCash / Maya, test mode for now) and writes
 *   requests/{FSR-XXXXXXXX}: uid, plan, rateId, status="pending", createdAt(ms), source="app", mock=true,
 *                            method="Online", channel, ref, amountShown (display only, NEVER used as the price)
 * Staff confirm it on apppayments.php, or api_confirm.php confirms it for the phone right away.
 * ------------------------------------------------------------------- */

/** Who is acting: the signed-in staff member, or "app-auto" when api_confirm.php works for the phone (no session). */
function actor_label(): string
{
    $a = (string)($_SESSION['admin'] ?? '');
    return $a !== '' ? $a : 'app-auto';
}

/** requests/{code} (raw fields) -> the shape used by the app-payment code. request_load() is left as it was. */
function app_request_parse(string $code, array $r): array
{
    $s = static function (string $k) use ($r): string {
        $v = $r[$k] ?? '';
        return is_scalar($v) ? trim((string)$v) : '';
    };
    $made = (int)$s('createdAt');
    if ($made > 99999999999) {
        $made = intdiv($made, 1000);                      // the app stores milliseconds
    }
    $mock = $r['mock'] ?? false;
    return [
        'code' => $code,
        'uid' => $s('uid'),
        'plan' => $s('plan'),
        'rateId' => $s('rateId'),
        'status' => $s('status') !== '' ? $s('status') : 'pending',
        'created' => $made,
        'source' => $s('source'),
        'method' => $s('method'),
        'channel' => $s('channel'),
        'ref' => $s('ref'),
        'mock' => ($mock === true || $mock === 1 || $mock === '1' || $mock === 'true') ? 1 : 0,
        'amountShown' => (int)$s('amountShown'),
        'newExp' => $s('newExp'),
        'cancelReason' => $s('cancelReason'),
        'paymentId' => $s('paymentId'),
    ];
}

/** One request by code, or null. */
function app_request_load(string $code): ?array
{
    if (valid_pass_code($code, 'FSR') === false) {
        return null;
    }
    $r = db()->getReference('requests/' . $code)->getValue();
    if (!is_array($r) || $r === []) {
        return null;
    }
    return app_request_parse($code, $r);
}

/** Only requests from the app that pay online belong on the App payments page. Old QR receipts have no method. */
function app_is_payment(array $q): bool
{
    return $q['source'] === 'app' && $q['method'] === 'Online';
}

/** The Gym rate for a request, looked up in an already loaded $gym list (so a page can load the rates once). */
function app_pay_rate(array $q, array $gym): ?array
{
    if ($q['rateId'] !== '' && isset($gym[$q['rateId']])) {
        return $gym[$q['rateId']];
    }
    foreach ($gym as $r) {
        if ($q['plan'] !== '' && strcasecmp((string)$r['name'], $q['plan']) === 0) {
            return $r;
        }
    }
    return null;
}

/** Take the "payment asked for" marks off the member (the app shows them while a request is pending). */
function app_user_clear_pending(array $m): void
{
    foreach (['membershipRequestStatus', 'membershipRequestPlan'] as $f) {
        try {
            db()->getReference('users/' . $m['doc'] . '/' . $f)->remove();      // field-path remove
        } catch (Throwable $t) {
            try {
                db()->getReference('users/' . $m['doc'] . '/' . $f)->set(null);  // fallback
            } catch (Throwable $t2) {
                error_log('[FitSync] could not clear ' . $f . ' for ' . $m['doc'] . ': ' . $t2->getMessage());
            }
        }
    }
}

/** [ok, message, http code to use if it came from api_confirm.php, extra keys] */
function app_pay_result(bool $ok, string $msg, int $http, array $extra = []): array
{
    return array_merge(['ok' => $ok, 'message' => $msg, 'http' => $http, 'newExp' => '', 'payId' => '', 'partial' => false], $extra);
}

/**
 * Confirm an app payment: records the payment, extends the membership, closes the request.
 * Safe to call twice or from two places at once (staff + api_confirm.php): the work runs under the scan lock and the
 * request is read again inside it, so only the first call finds it "pending". The member is NOT checked in here.
 * Returns ['ok', 'message', 'http', 'newExp', 'payId', 'partial'].
 */
function app_payment_confirm(string $code): array
{
    if (valid_pass_code($code, 'FSR') === false) {
        return app_pay_result(false, 'That is not a valid payment code.', 400);
    }
    return with_scan_lock(function () use ($code): array {
        $q = app_request_load($code);                                   // read again inside the lock
        if ($q === null) {
            return app_pay_result(false, 'Payment request not found.', 404);
        }
        // 1. an app payment that is still pending
        if (app_is_payment($q) === false) {
            return app_pay_result(false, 'This is not an app payment.', 409);
        }
        if ($q['status'] !== 'pending') {
            return app_pay_result(false, $q['status'] === 'paid' ? 'This payment was already confirmed.' : 'This payment request was cancelled.', 409);
        }
        // 2. the member exists and is active, the rate is a Gym rate
        $m = null;
        foreach (members() as $x) {
            if ($x['doc'] === $q['uid']) {
                $m = $x;
                break;
            }
        }
        if ($m === null) {
            return app_pay_result(false, 'No member account matches this payment.', 422);
        }
        if (($m['status'] ?? 'active') !== 'active') {
            return app_pay_result(false, 'This member account is inactive.', 422);
        }
        $rate = app_pay_rate($q, gym_rates());
        if ($rate === null) {
            return app_pay_result(false, 'The plan on this payment (' . ($q['plan'] !== '' ? $q['plan'] : 'none') . ') is not a Gym rate.', 422);
        }
        $channel = $q['channel'];
        $ref = clean_text($q['ref'], 40);
        if (in_array($channel, pay_channels(), true) === false || $ref === '') {
            return app_pay_result(false, 'The payment channel or reference number is missing.', 422);
        }
        // 3. the amount is the Rates price, never amountShown
        $amount = (int)$rate['price'];
        // 4. new expiry: later of the current expiry and today, plus the rate days (same as requests.php)
        $prevExp = !empty($m['exp']) ? (string)$m['exp'] : today();
        $base = max(strtotime($prevExp), strtotime(today()));
        $newExp = date('Y-m-d', strtotime('+' . (int)$rate['days'] . ' days', $base));
        // 5. one reference number can only pay once
        foreach (payments_all() as $p) {
            if ($p['status'] === 'paid' && $p['ref'] !== '' && strcasecmp($p['ref'], $ref) === 0) {
                error_log('[FitSync] app payment ' . $code . ' refused: ref already used by ' . $p['no']);
                return app_pay_result(false, 'That reference number was already used for another payment.', 409);
            }
        }
        // 6. the payment
        $payId = payment_record([
            'item' => (string)$rate['name'], 'cat' => 'Gym', 'rate_id' => (string)$rate['id'], 'amount' => $amount,
            'mid' => $m['id'], 'payer' => trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')),
            'method' => 'Online', 'channel' => $channel, 'ref' => $ref,
            'prev_exp' => $prevExp, 'new_exp' => $newExp, 'prev_type' => (string)pick($m, 'type', ''),
            'mock' => $q['mock'], 'req' => $code,
        ]);
        // 7. close the request
        db()->getReference('requests/' . $code)->update([
            'status' => 'paid', 'paidAt' => time() * 1000, 'amount' => $amount, 'paymentId' => $payId,
            'newExp' => $newExp, 'checkedIn' => false,
        ]);
        // 8 + 9. membership, clear the pending marks, tell the member
        try {
            member_plan_set($m['id'], (string)$rate['name'], $newExp);
            app_user_clear_pending($m);
            notify_member($m['id'], 'Payment received', 'We received ' . peso($amount) . ' for ' . $rate['name'] . '. Your membership is active until ' . fmt_date($newExp) . '.');
            audit('apppay.confirm', $code, $payId . ' · ' . $m['id'] . ' · ' . $rate['name'] . ' · ' . peso($amount) . ' · by ' . actor_label());
        } catch (Throwable $t) {
            error_log('[FitSync] app payment ' . $code . ' saved as ' . $payId . ' but updating the member failed: ' . $t->getMessage());
            return app_pay_result(false, 'The payment was saved, but activating the membership failed. Please tell the front desk.', 500,
                ['payId' => $payId, 'newExp' => $newExp, 'partial' => true]);
        }
        return app_pay_result(true, 'Payment received. Membership active until ' . fmt_date($newExp) . '.', 200,
            ['payId' => $payId, 'newExp' => $newExp]);
    });
}

/** Staff turn an app payment down: no payment row, the member can try again. Returns the same shape as the confirm. */
function app_payment_reject(string $code, string $reason): array
{
    $reason = clean_text($reason, 120);
    if (valid_pass_code($code, 'FSR') === false) {
        return app_pay_result(false, 'That is not a valid payment code.', 400);
    }
    if ($reason === '') {
        return app_pay_result(false, 'Give a reason for rejecting.', 400);
    }
    return with_scan_lock(function () use ($code, $reason): array {
        $q = app_request_load($code);
        if ($q === null || app_is_payment($q) === false) {
            return app_pay_result(false, 'Payment request not found.', 404);
        }
        if ($q['status'] !== 'pending') {
            return app_pay_result(false, 'Only a pending payment can be rejected.', 409);
        }
        db()->getReference('requests/' . $code)->update([
            'status' => 'cancelled', 'cancelledAt' => time() * 1000, 'cancelReason' => $reason,
        ]);
        $m = null;                                                       // never write to a user that does not exist
        foreach (members() as $x) {
            if ($x['doc'] === $q['uid']) {
                $m = $x;
                break;
            }
        }
        try {
            if ($m !== null) {
                app_user_clear_pending($m);
                notify_member($m['id'], 'Payment rejected', 'Your membership payment (' . ($q['plan'] !== '' ? $q['plan'] : 'plan') . ') was not accepted: ' . $reason . '. Please try again or ask the front desk.');
            }
            audit('apppay.reject', $code, $reason . ' · by ' . actor_label());
        } catch (Throwable $t) {
            error_log('[FitSync] app payment ' . $code . ' rejected, but the follow-up failed: ' . $t->getMessage());
        }
        return app_pay_result(true, 'Payment rejected.', 200);
    });
}
