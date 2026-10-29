<?php
declare(strict_types=1);

/* =====================================================================
 * Rates + Walk-ins (data layer)
 *   rates/{id}     cat (Gym | Walk-in | Coach | Locker), name, days, mins, price, desc, ord
 *   walkins/{WALK-0001}  name, status (waiting | running | paused | done), rem (seconds left),
 *                  t0 (unix time the timer last started, 0 when not running), price, created,
 *                  by, ck (checkins key), ended, reason (stopped | timeup)
 *   walkqr/{code}  label, ord          (shared walk-in QR codes, e.g. FS-WALKIN, FS-WALKIN-B1)
 * Flags stored in the database use 1 / 0.
 * ===================================================================== */

function pick(array $a, string $k, $default)
{
    if (isset($a[$k]) === true) {
        return $a[$k];
    }
    return $default;
}

function peso($n): string
{
    return '₱' . number_format((float)$n);
}

/** 90 -> "90 min", 180 -> "3 hours", 60 -> "1 hour" */
function wdur(int $m): string
{
    if ($m % 60 === 0) {
        $h = intdiv($m, 60);
        if ($m === 60) {
            return '1 hour';
        }
        return $h . ' hours';
    }
    return $m . ' min';
}

/** Seconds -> "h:mm:ss" (hours only when needed), same as the UI v4 timer. */
function fmt_cd(int $s): string
{
    $h = intdiv($s, 3600);
    $m = intdiv($s % 3600, 60);
    $sec = $s % 60;
    $out = '';
    if ($h > 0) {
        $out = $h . ':';
    }
    return $out . sprintf('%02d:%02d', $m, $sec);
}

/* ---------------------------------------------------------------------
 * Rates
 * ------------------------------------------------------------------- */
function rate_default_desc(array $r): string
{
    $cat = (string)$r['cat'];
    $days = (int)$r['days'];
    if ($cat === 'Walk-in') {
        return 'Per session · unlimited gym access';
    }
    if ($cat === 'Locker') {
        return 'Locker rental for a month';
    }
    if ($days === 1) {
        $span = 'a day';
    } elseif ($days === 30) {
        $span = 'a month';
    } elseif ($days % 30 === 0) {
        $span = intdiv($days, 30) . ' months';
    } else {
        $span = $days . ' days';
    }
    if ($cat === 'Coach') {
        return 'Personal trainer for ' . $span;
    }
    return 'Unlimited gym access for ' . $span;
}

/** Duration shown big on the rate board: [number, LABEL] */
function rate_dur(array $r): array
{
    if ((string)$r['cat'] === 'Walk-in') {
        $mins = (int)$r['mins'];
        if ($mins % 60 === 0) {
            $h = intdiv($mins, 60);
            if ($mins === 60) {
                return [$h, 'HOUR'];
            }
            return [$h, 'HOURS'];
        }
        return [$mins, 'MIN'];
    }
    $days = (int)$r['days'];
    if ($days % 30 === 0) {
        $mo = intdiv($days, 30);
        if ($days === 30) {
            return [$mo, 'MONTH'];
        }
        return [$mo, 'MONTHS'];
    }
    if ($days === 1) {
        return [$days, 'DAY'];
    }
    return [$days, 'DAYS'];
}

/** "1 Month", "15 Days", "Per session" */
function rate_auto_name(array $r): string
{
    if ((string)$r['cat'] === 'Walk-in') {
        return 'Per session';
    }
    $d = rate_dur($r);
    return $d[0] . ' ' . ucfirst(strtolower($d[1]));
}

/** All rates, oldest first. Seeds the standard rate board the first time. */
function rates_all(int $fresh = 0): array
{
    static $cache = null;
    if ($cache !== null && $fresh === 0) {
        return $cache;
    }
    $rows = fetch('rates');
    if (count($rows) === 0) {
        $defaults = [
            [1, 'Gym', '1 Month', 30, 1000], [2, 'Gym', '15 Days', 15, 500], [3, 'Gym', '7 Days', 7, 300],
            [4, 'Walk-in', 'Per session', 180, 100],
            [5, 'Coach', '1 Day', 1, 300], [6, 'Coach', '15 Days', 15, 1000], [7, 'Coach', '30 Days', 30, 2000],
            [8, 'Locker', '1 Month', 30, 80],
        ];
        foreach ($defaults as $d) {
            $row = [
                'cat' => $d[1], 'name' => $d[2],
                'days' => ($d[1] === 'Walk-in') ? 30 : $d[3],
                'mins' => ($d[1] === 'Walk-in') ? $d[3] : 180,
                'price' => $d[4], 'ord' => $d[0],
            ];
            $row['desc'] = rate_default_desc($row);
            db()->getReference('rates/r00' . $d[0])->set($row);
        }
        $rows = fetch('rates');
    }
    $out = [];
    foreach ($rows as $id => $r) {
        if (is_array($r) === false) {
            continue;
        }
        $r['id'] = (string)$id;
        $r['cat'] = (string)pick($r, 'cat', 'Gym');
        $r['name'] = (string)pick($r, 'name', '');
        $r['days'] = (int)pick($r, 'days', 30);
        $r['mins'] = (int)pick($r, 'mins', 180);
        $r['price'] = (int)pick($r, 'price', 0);
        $r['desc'] = (string)pick($r, 'desc', '');
        $r['ord'] = (int)pick($r, 'ord', 0);
        $out[(string)$id] = $r;
    }
    uasort($out, function ($a, $b) {
        if ($a['ord'] === $b['ord']) {
            return strcmp($a['id'], $b['id']);
        }
        return $a['ord'] <=> $b['ord'];
    });
    $cache = $out;
    return $out;
}

function gym_rates(): array
{
    $out = [];
    foreach (rates_all() as $id => $r) {
        if ($r['cat'] === 'Gym') {
            $out[$id] = $r;
        }
    }
    return $out;
}

/** Membership plan names = the Gym rates (falls back to config.php 'plans' if there are none). */
function plan_names(): array
{
    $names = [];
    foreach (gym_rates() as $r) {
        $names[] = $r['name'];
    }
    if (count($names) === 0) {
        return array_values((array)cfg('plans'));
    }
    return $names;
}

function plan_days(string $name): int
{
    foreach (gym_rates() as $r) {
        if ($r['name'] === $name) {
            return $r['days'];
        }
    }
    return 30;
}

function plan_price(string $name): int
{
    foreach (gym_rates() as $r) {
        if ($r['name'] === $name) {
            return $r['price'];
        }
    }
    return 0;
}

/** The walk-in rate in use (first Walk-in rate). */
function wrate(): array
{
    foreach (rates_all() as $r) {
        if ($r['cat'] === 'Walk-in') {
            return $r;
        }
    }
    return ['cat' => 'Walk-in', 'name' => 'Per session', 'price' => 100, 'mins' => 180, 'days' => 30, 'desc' => ''];
}

/* ---------------------------------------------------------------------
 * Gym status helpers
 * ------------------------------------------------------------------- */
function gym_is_open(): int
{
    $s = settings();
    if (isset($s['open']) === true && $s['open'] == true) {
        return 1;
    }
    return 0;
}

/* ---------------------------------------------------------------------
 * Walk-in sessions
 * ------------------------------------------------------------------- */
function walkin_remaining(array $w, int $now): int
{
    $rem = (int)pick($w, 'rem', 0);
    if ((string)pick($w, 'status', '') === 'running') {
        $left = $rem - ($now - (int)pick($w, 't0', 0));
        if ($left < 0) {
            return 0;
        }
        return $left;
    }
    if ($rem < 0) {
        return 0;
    }
    return $rem;
}

/** End a session (stopped by staff, or time ran out) and close its check-in entry. */
function walkin_finish(string $id, array $w, string $reason, int $now): void
{
    $left = 0;
    if ($reason === 'stopped' || $reason === 'closing') {
        $left = walkin_remaining($w, $now);
    }
    db()->getReference('walkins/' . $id)->update([
        'status' => 'done', 'rem' => $left, 't0' => 0, 'ended' => $now, 'reason' => $reason,
    ]);
    $ck = (string)pick($w, 'ck', '');
    if ($ck !== '') {
        db()->getReference('checkins/' . $ck . '/out')->set($now);
    }
    if ($reason === 'timeup') {
        audit('walkin.timeup', $id, (string)pick($w, 'name', ''));
        flash('Time is up: ' . (string)pick($w, 'name', '') . ' (' . $id . ') has finished their session.', 'err');
    } else {
        audit('walkin.stop', $id, (string)pick($w, 'name', ''));
    }
}

/** All walk-ins keyed by id (WALK-0001). Running sessions whose time is up are closed here. */
function walkins_all(int $fresh = 0): array
{
    static $cache = null;
    if ($cache !== null && $fresh === 0) {
        return $cache;
    }
    $now = time();
    $rows = fetch('walkins');
    $out = [];
    foreach ($rows as $id => $w) {
        if (is_array($w) === false) {
            continue;
        }
        $w['id'] = (string)$id;
        $w['name'] = (string)pick($w, 'name', '');
        $w['status'] = (string)pick($w, 'status', 'waiting');
        $made = (int)pick($w, 'created', 0);
        $closeTs = walkin_stop_at_closing() ? gym_close_ts(date('Y-m-d', $now)) : 0;
        if (($w['status'] === 'running' || $w['status'] === 'paused')
            && (date('Y-m-d', $made) < today() || ($closeTs > 0 && $now >= $closeTs))) {
            // nobody stays past closing time (or into the next day): end the session
            walkin_finish((string)$id, $w, 'closing', $now);
            $w['status'] = 'done';
            $w['t0'] = 0;
            $w['ended'] = $now;
            $w['reason'] = 'closing';
        } elseif ($w['status'] === 'ready' && date('Y-m-d', $made) < today()) {
            // a pass bought on an earlier day and never scanned
            db()->getReference('walkins/' . $id)->update(['status' => 'done', 'reason' => 'unused', 'ended' => $now]);
            $w['status'] = 'done';
            $w['reason'] = 'unused';
            $w['ended'] = $now;
        } elseif ($w['status'] === 'waiting' && $made > 0 && ($now - $made) > 1800) {
            // old "awaiting payment" rows from before payment-first walk-ins
            db()->getReference('walkins/' . $id)->update(['status' => 'done', 'reason' => 'cancelled', 'ended' => $now]);
            $w['status'] = 'done';
            $w['reason'] = 'cancelled';
            $w['ended'] = $now;
        }
        if ($w['status'] === 'running' && walkin_remaining($w, $now) <= 0) {
            walkin_finish((string)$id, $w, 'timeup', $now);
            $w['status'] = 'done';
            $w['rem'] = 0;
            $w['t0'] = 0;
            $w['ended'] = $now;
            $w['reason'] = 'timeup';
        }
        $out[(string)$id] = $w;
    }
    ksort($out, SORT_STRING);
    $cache = $out;
    return $out;
}

function walkin_live_count(array $walk): int
{
    $n = 0;
    foreach ($walk as $w) {
        if ($w['status'] === 'running' || $w['status'] === 'paused') {
            $n++;
        }
    }
    return $n;
}

function walkin_next_id(array $walk): string
{
    $max = 0;
    foreach ($walk as $id => $w) {
        if (preg_match('/^WALK-(\d+)$/', (string)$id, $x) === 1) {
            if ((int)$x[1] > $max) {
                $max = (int)$x[1];
            }
        }
    }
    return 'WALK-' . str_pad((string)($max + 1), 4, '0', STR_PAD_LEFT);
}

function walkin_pill(array $w): string
{
    $s = $w['status'];
    if ($s === 'waiting') {
        return '<span class="pill">Awaiting payment</span>';
    }
    if ($s === 'ready') {
        if ((int)pick($w, 'noapp', 0) === 1) {
            return '<span class="pill">Paid · not checked in</span>';
        }
        return '<span class="pill">Paid · not scanned</span>';
    }
    if ($s === 'running') {
        return '<span class="pill ok">Running</span>';
    }
    if ($s === 'paused') {
        return '<span class="pill">Paused</span>';
    }
    return '<span class="pill gr">Done</span>';
}

function valid_walkin_id(string $id): int
{
    return preg_match('/^WALK-\d{4,8}$/', $id) === 1 ? 1 : 0;
}

/* ---------------------------------------------------------------------
 * Shared walk-in QR codes
 * ------------------------------------------------------------------- */
function valid_walkin_qr(string $code): int
{
    return preg_match('/^FS-WALKIN(-B[0-9]{1,3})?$/', $code) === 1 ? 1 : 0;
}

/** code => ['code','label','ord'], oldest first. Creates the main QR the first time. */
function walkqr_all(): array
{
    $rows = fetch('walkqr');
    if (count($rows) === 0) {
        db()->getReference('walkqr/FS-WALKIN')->set(['label' => 'Main QR', 'ord' => 1]);
        $rows = fetch('walkqr');
    }
    $out = [];
    foreach ($rows as $code => $q) {
        if (is_array($q) === false) {
            continue;
        }
        $out[(string)$code] = [
            'code' => (string)$code,
            'label' => (string)pick($q, 'label', (string)$code),
            'ord' => (int)pick($q, 'ord', 0),
        ];
    }
    uasort($out, function ($a, $b) {
        if ($a['ord'] === $b['ord']) {
            return strcmp($a['code'], $b['code']);
        }
        return $a['ord'] <=> $b['ord'];
    });
    return $out;
}

function walkqr_is_active(string $code): int
{
    if (valid_walkin_qr($code) === 0) {
        return 0;
    }
    $all = walkqr_all();
    if (isset($all[$code]) === true) {
        return 1;
    }
    return 0;
}
