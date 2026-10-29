<?php
declare(strict_types=1);

/**
 * Visit slots - the admin side of the Android app's hourly slots (app: util/VisitSlots.java).
 *
 * Every clock hour of the gym day is ONE slot with 40 places. A visit at 10:20 or 10:50 counts in the
 * 10:00 - 10:59 AM slot. Firestore:
 *   visits/{uid}_{yyyy-MM-dd}_{HH}  userId, date, time "10:20", slotKey "2026-10-22_10", slotHour 10, status, ...
 *   slots/{yyyy-MM-dd}_{HH}         date, hour, count, updatedAt   (live counter the app shows as 03/40)
 *
 * The visits are the source of truth: the Expected Visits board counts them. The slots counter is what the
 * app reads; the desk keeps it right (book / cancel in one transaction) and can re-count it (Repair).
 *
 * Capacity and opening hours come from config.php 'visit_slots' and MUST match VisitSlots.java in the app.
 */

function vs_cfg(): array
{
    $c = (array)(cfg('visit_slots') ?? []);
    $pair = function ($v, array $def): array {
        return is_array($v) && count($v) === 2 ? [(int)$v[0], (int)$v[1]] : $def;
    };
    return [
        'capacity' => max(1, (int)($c['capacity'] ?? 40)),
        'weekday'  => $pair($c['weekday'] ?? null, [6, 22]),   // [first hour, closing hour)
        'weekend'  => $pair($c['weekend'] ?? null, [8, 18]),
    ];
}

function vs_capacity(): int
{
    return vs_cfg()['capacity'];
}

/** [open, close) for that date: Mon-Fri weekday hours, Sat-Sun weekend hours. */
function vs_hours(string $date): array
{
    $c = vs_cfg();
    return (int)date('N', strtotime($date)) >= 6 ? $c['weekend'] : $c['weekday'];
}

function vs_is_open(string $date, int $hour): bool
{
    [$open, $close] = vs_hours($date);
    return $hour >= $open && $hour < $close;
}

/** "6:00 AM – 10:00 PM" for that date */
function vs_hours_text(string $date): string
{
    return vs_range_text(vs_hours($date));
}

/** [6, 22] -> "6:00 AM – 10:00 PM" */
function vs_range_text(array $pair): string
{
    return date('g:i A', mktime($pair[0] % 24, 0)) . ' – ' . date('g:i A', mktime($pair[1] % 24, 0));
}

/** "2026-10-22" + 10 -> "2026-10-22_10" */
function vs_key(string $date, int $hour): string
{
    return sprintf('%s_%02d', $date, $hour);
}

/** 10 -> "10:00 AM – 10:59 AM" */
function vs_label(int $hour): string
{
    return date('g:00 A', mktime($hour, 0)) . ' – ' . date('g:59 A', mktime($hour, 0));
}

/** 10 -> "10 AM" (short, for the capacity strip) */
function vs_short(int $hour): string
{
    return date('g A', mktime($hour, 0));
}

/** 3 -> "03/40" */
function vs_counter(int $n): string
{
    return sprintf('%02d/%d', $n, vs_capacity());
}

/**
 * The hour group of any visit: the clock hour of its exact planned time (10:30 -> 10, 11:00 -> 11).
 * Falls back to slotHour, then to the desk's "h:mm AM" text, for visits that carry no "time".
 */
function vs_visit_hour(array $v): ?int
{
    if (!empty($v['time']) && preg_match('/^(\d{1,2}):\d{2}$/', (string)$v['time'], $m)) return (int)$m[1];
    if (isset($v['slotHour']) && is_numeric($v['slotHour'])) return (int)$v['slotHour'];
    if (!empty($v['slot']) && ($t = strtotime('2000-01-01 ' . $v['slot'])) !== false) return (int)date('G', $t);
    return null;
}

/** "HH:mm" of a visit, for sorting inside an hour. */
function vs_visit_time(array $v): string
{
    if (!empty($v['time']) && preg_match('/^\d{1,2}:\d{2}$/', (string)$v['time'])) return sprintf('%05s', $v['time']);
    if (!empty($v['slot']) && ($t = strtotime('2000-01-01 ' . $v['slot'])) !== false) return date('H:i', $t);
    return '00:00';
}

/** A visit holds a place unless it was cancelled (checked-in visits keep theirs, like in the app). */
function vs_holds_place(array $v): bool
{
    return ($v['st'] ?? 'Scheduled') !== 'Cancelled';
}

/** Planned / Checked in / Missed / Cancelled as the desk sees it at $now. */
function vs_status(array $v, ?int $now = null): string
{
    $st = $v['st'] ?? 'Scheduled';
    if ($st !== 'Scheduled') return $st;
    $now = $now ?? time();
    $date = (string)($v['date'] ?? '');
    $hour = vs_visit_hour($v);
    $endOfSlot = $hour === null ? strtotime($date . ' 23:59:59') : strtotime($date . ' ' . sprintf('%02d', $hour) . ':59:59');
    return $endOfSlot !== false && $endOfSlot < $now ? 'Missed' : 'Planned';
}

/**
 * Expected visits of one date, grouped by hour: [hour => ['count' => places taken, 'visits' => [key => visit]]].
 * Only hours with at least one visit holding a place; hours and visits are in time order.
 */
function vs_day(array $visits, string $date): array
{
    $out = [];
    foreach ($visits as $key => $v) {
        if (!is_array($v) || ($v['date'] ?? '') !== $date || !vs_holds_place($v)) continue;
        $h = vs_visit_hour($v);
        if ($h === null) continue;
        $out[$h]['visits'][$key] = $v;
    }
    ksort($out);
    foreach ($out as $h => $g) {
        uasort($g['visits'], fn($a, $b) => strcmp(vs_visit_time($a), vs_visit_time($b)));
        $out[$h] = ['count' => count($g['visits']), 'visits' => $g['visits']];
    }
    return $out;
}

/** Places taken per hour on a date, counted from the visits (the truth). */
function vs_counts(array $visits, string $date): array
{
    $c = [];
    foreach (vs_day($visits, $date) as $h => $g) $c[$h] = $g['count'];
    return $c;
}

/** The app's live counters for a date: [hour => count] from slots/ (empty on the Realtime Database backend). */
function vs_counter_docs(string $date): array
{
    $db = db();
    if (!($db instanceof FsDatabase)) return [];
    $out = [];
    foreach ($db->queryEqual('slots', 'date', $date) as $doc) {
        if (isset($doc['hour'], $doc['count'])) $out[(int)$doc['hour']] = max(0, (int)$doc['count']);
    }
    return $out;
}

/**
 * Books a visit from the desk, the same way the app does: one visit per member per hour, refused when the
 * hour is full. Firestore: visit + slot counter in one transaction. Returns [ok, message].
 */
function vs_book(array $mem, string $mid, string $date, string $time): array
{
    $hour = (int)substr($time, 0, 2);
    if (!vs_is_open($date, $hour)) {
        return [false, 'The gym is closed at that time. Open ' . vs_hours_text($date) . ' that day.'];
    }
    $at = strtotime($date . ' ' . $time);
    if ($at === false || $at <= time()) return [false, 'That date and time has already passed. Pick a future time.'];

    // Older visits used other document ids (uid_date_HHmm or push ids): check them by member + hour too.
    foreach (visits_all() as $v) {
        if (($v['mid'] ?? '') === $mid && ($v['date'] ?? '') === $date && vs_holds_place($v) && vs_visit_hour($v) === $hour) {
            return [false, 'That member already has a visit in the ' . vs_label($hour) . ' slot.'];
        }
    }

    $key = vs_key($date, $hour);
    $vid = $mem['doc'] . '_' . $key;
    $now = time() * 1000;
    $slotText = date('g:i A', $at);
    $visit = [
        // the app's fields
        'userId' => $mem['doc'], 'date' => $date, 'time' => $time, 'scheduledAt' => $at * 1000,
        'slotKey' => $key, 'slotHour' => $hour, 'status' => 'scheduled',
        'createdAt' => $now, 'updatedAt' => $now,
        // the desk's fields
        'mid' => $mid, 'slot' => $slotText, 'st' => 'Scheduled', 'by' => $_SESSION['admin'] ?? '',
    ];
    $cap = vs_capacity();

    $db = db();
    if ($db instanceof FsDatabase) {
        $result = $db->transact(function (callable $read) use ($vid, $key, $date, $hour, $visit, $cap, $now) {
            $existing = $read('visits/' . $vid);
            if (is_array($existing) && ($existing['status'] ?? 'scheduled') !== 'cancelled') return ['result' => 'dup'];
            $slot = $read('slots/' . $key);
            $count = max(0, (int)($slot['count'] ?? 0));
            if ($count >= $cap) return ['result' => 'full'];
            return ['result' => 'ok', 'writes' => [
                ['path' => 'slots/' . $key, 'fields' => ['date' => $date, 'hour' => $hour, 'count' => $count + 1, 'updatedAt' => $now]],
                ['path' => 'visits/' . $vid, 'fields' => $visit],
            ]];
        });
    } else {
        // Realtime Database backend (no slot counters in the app there): count from the visits
        $result = (vs_counts(visits_all(), $date)[$hour] ?? 0) >= $cap ? 'full' : 'ok';
        if ($result === 'ok') $db->getReference('visits/' . $vid)->set($visit);
    }

    if ($result === 'dup') return [false, 'That member already has a visit in the ' . vs_label($hour) . ' slot.'];
    if ($result === 'full') return [false, 'The ' . vs_label($hour) . ' slot is full (' . vs_counter($cap) . '). Pick another hour.'];
    return [true, 'Visit scheduled for ' . fmt_date($date, 'D, M j') . ' at ' . $slotText . ' (' . vs_label($hour) . ').'];
}

/** Cancels a visit and gives its place back to the slot counter (one transaction on Firestore). */
function vs_cancel(string $key, array $v): void
{
    $db = db();
    $slotKey = (string)($v['slotKey'] ?? '');
    if (!($db instanceof FsDatabase) || $slotKey === '') {
        visit_set_status($key, 'Cancelled');            // older visit: no counter to give back
        return;
    }
    $db->transact(function (callable $read) use ($key, $slotKey) {
        $cur = $read('visits/' . $key);
        if (!is_array($cur) || ($cur['status'] ?? 'scheduled') === 'cancelled') return ['result' => false];
        $now = time() * 1000;
        $writes = [['path' => 'visits/' . $key, 'fields' => ['status' => 'cancelled', 'st' => 'Cancelled', 'updatedAt' => $now],
                    'mask' => ['status', 'st', 'updatedAt']]];
        $slot = $read('slots/' . $slotKey);
        if (is_array($slot)) {
            $writes[] = ['path' => 'slots/' . $slotKey, 'fields' => ['count' => max(0, (int)($slot['count'] ?? 0) - 1), 'updatedAt' => $now],
                         'mask' => ['count', 'updatedAt']];
        }
        return ['result' => true, 'writes' => $writes];
    });
}

/**
 * Re-counts the app's slot counters of a date from the visits (fixes drift, and adds visits made before slots
 * existed). Returns how many hours were corrected.
 */
function vs_repair(string $date): int
{
    $db = db();
    if (!($db instanceof FsDatabase)) return 0;
    $truth = vs_counts(visits_all(), $date);
    $stored = vs_counter_docs($date);
    $fixed = 0;
    foreach (array_unique(array_merge(array_keys($truth), array_keys($stored))) as $h) {
        $want = $truth[$h] ?? 0;
        if (($stored[$h] ?? null) === $want) continue;
        $db->getReference('slots/' . vs_key($date, (int)$h))->set([
            'date' => $date, 'hour' => (int)$h, 'count' => $want, 'updatedAt' => time() * 1000,
        ]);
        $fixed++;
    }
    return $fixed;
}

/* =====================================================================
 * Visit Scheduling page (visits.php + visits_api.php): data for the Expected visits board and the reports.
 *
 *   Planned visits  = the `visits` collection (status scheduled / checked_in; cancelled is never counted).
 *   Actual arrivals = the `checkins` collection only (one record = one arrival, members and walk-ins).
 *   Occupancy       = settings/occupancy, shown on Overview; never mixed in here.
 *
 * Reads are kept small: only the days on screen (visits.date range / IN) and only the check-ins of those days
 * (checkins.in range) are read, each with a single-field filter, so no composite index is needed.
 * All dates and hours use the gym time zone set in config.php (Asia/Manila).
 * ===================================================================== */

/** Longest custom report range, in days (keeps one report's reads small). */
const VS_MAX_SPAN = 62;

/**
 * Members for the Visits page: [docId => memberId] and [memberId => [fn, ln, plan]].
 * Cached in the session for 2 minutes, like the attention list, so the page's own refreshes do not re-read
 * every member each time.
 */
function vs_member_maps(): array
{
    $c = $_SESSION['vs_mem'] ?? null;
    if (is_array($c) && time() - (int)($c['t'] ?? 0) < 120) return [$c['doc'], $c['info']];
    $doc = [];
    $info = [];
    foreach (members() as $m) {
        $doc[$m['doc']] = $m['id'];
        $info[$m['id']] = ['fn' => (string)$m['fn'], 'ln' => (string)$m['ln'], 'plan' => (string)($m['type'] ?? '')];
    }
    $_SESSION['vs_mem'] = ['t' => time(), 'doc' => $doc, 'info' => $info];
    return [$doc, $info];
}

/** Visits dated $from..$to (yyyy-mm-dd, inclusive), in the admin's shape. Firestore reads only those days. */
function vs_visits_between(string $from, string $to, array $docToMid): array
{
    $db = db();
    $rows = $db instanceof FsDatabase ? $db->queryRange('visits', 'date', $from, $to) : fetch('visits');
    $out = [];
    foreach ($rows as $k => $v) {
        if (!is_array($v)) continue;
        $d = (string)($v['date'] ?? '');
        if ($d < $from || $d > $to) continue;
        $out[(string)$k] = visit_normalize($v, $docToMid);
    }
    return $out;
}

/** Visits on a list of dates, in the admin's shape (one IN query). */
function vs_visits_on(array $dates, array $docToMid): array
{
    $dates = array_values(array_filter($dates, fn($d) => is_string($d) && valid_date($d)));
    if (!$dates) return [];
    $db = db();
    $rows = $db instanceof FsDatabase ? $db->queryIn('visits', 'date', $dates) : fetch('visits');
    $want = array_flip($dates);
    $out = [];
    foreach ($rows as $k => $v) {
        if (!is_array($v) || !isset($want[(string)($v['date'] ?? '')])) continue;
        $out[(string)$k] = visit_normalize($v, $docToMid);
    }
    return $out;
}

/** Check-in records whose check-in time falls on $from..$to: [id => [mid, in, out, walk]]. */
function vs_checkins_between(string $from, string $to): array
{
    $lo = (int)strtotime($from . ' 00:00:00');
    $hi = (int)strtotime($to . ' 23:59:59');
    $db = db();
    $rows = $db instanceof FsDatabase ? $db->queryRange('checkins', 'in', $lo, $hi) : fetch('checkins');
    $out = [];
    foreach ($rows as $k => $c) {
        if (!is_array($c)) continue;
        $in = (int)($c['in'] ?? 0);
        if ($in < $lo || $in > $hi) continue;
        $mid = strtoupper(trim((string)($c['mid'] ?? '')));
        $out[(string)$k] = [
            'mid' => $mid, 'in' => $in, 'out' => (int)($c['out'] ?? 0),
            'walk' => !empty($c['walk']) || strncmp($mid, 'WALK-', 5) === 0,
        ];
    }
    return $out;
}

/**
 * Pairs planned visits with check-ins: same member, same day, visits already marked "Checked in" first, then
 * in time order, and each check-in is used for one visit only. Matched visits get inAt / outAt ("HH:mm"). A visit with no match is NOT called a no-show.
 */
function vs_match_checkins(array $visits, array $checkins): array
{
    $ins = [];
    foreach ($checkins as $c) {
        if ($c['walk'] || $c['mid'] === '') continue;
        $ins[date('Y-m-d', $c['in']) . '|' . $c['mid']][] = $c;
    }
    foreach ($ins as &$list) usort($list, fn($a, $b) => $a['in'] <=> $b['in']);
    unset($list);

    $byKey = [];
    foreach ($visits as $id => $v) {
        $mid = strtoupper((string)($v['mid'] ?? ''));
        if (!vs_holds_place($v) || $mid === '') continue;
        $byKey[($v['date'] ?? '') . '|' . $mid][] = $id;
    }
    foreach ($byKey as $k => $ids) {
        // visits the desk or app already marked "Checked in" take a check-in first, then the rest in time order
        usort($ids, fn($a, $b) => [($visits[$a]['st'] ?? '') === 'Checked in' ? 0 : 1, vs_visit_time($visits[$a])]
                              <=> [($visits[$b]['st'] ?? '') === 'Checked in' ? 0 : 1, vs_visit_time($visits[$b])]);
        foreach ($ids as $i => $id) {
            $c = $ins[$k][$i] ?? null;
            if ($c === null) break;
            $visits[$id]['inAt'] = date('H:i', $c['in']);
            $visits[$id]['outAt'] = $c['out'] > 0 ? date('H:i', $c['out']) : null;
        }
    }
    return $visits;
}

/** Visits as the page's rows (names from the member map), sorted by date and exact time. */
function vs_rows(array $visits, array $info): array
{
    $out = [];
    foreach ($visits as $id => $v) {
        $mid = strtoupper((string)($v['mid'] ?? ''));
        $p = $info[$mid] ?? null;
        $st = (string)($v['st'] ?? 'Scheduled');
        $out[] = [
            'id' => (string)$id,
            'date' => (string)($v['date'] ?? ''),
            'time' => vs_visit_time($v),
            'status' => $st === 'Cancelled' ? 'cancelled' : 'planned',
            'st' => $st,
            'mid' => $mid,
            'fn' => $p ? $p['fn'] : 'Unknown',
            'ln' => $p ? $p['ln'] : 'member',
            'plan' => $p ? $p['plan'] : '',
            'inAt' => $v['inAt'] ?? null,
            'outAt' => $v['outAt'] ?? null,
            'src' => (isset($v['userId']) && empty($v['by'])) ? 'app' : 'desk',
        ];
    }
    usort($out, fn($a, $b) => strcmp($a['date'] . $a['time'] . $a['id'], $b['date'] . $b['time'] . $b['id']));
    return $out;
}

/**
 * True when a day has attendance records the page can rely on: today (check-ins are being recorded now),
 * or a past day with at least one check-in record. A past day with no records at all is treated as
 * "no attendance data", never as "everybody stayed home".
 */
function vs_has_attendance(string $date, array $checkinsThatDay): bool
{
    if ($date > today()) return false;
    return $date === today() || count($checkinsThatDay) > 0;
}

/**
 * The slot counters of a date: a short signature that changes whenever the app (or the desk) books,
 * cancels or moves a visit on that date, plus the hours where the counter disagrees with the visits.
 */
function vs_slot_state(string $date, ?array $visits = null): array
{
    $db = db();
    if (!($db instanceof FsDatabase)) return ['sig' => '', 'drift' => []];
    $docs = $db->queryEqual('slots', 'date', $date);
    ksort($docs);
    $parts = [];
    $stored = [];
    foreach ($docs as $id => $d) {
        $parts[] = $id . ':' . (int)($d['count'] ?? 0) . ':' . (int)($d['updatedAt'] ?? 0);
        if (isset($d['hour'], $d['count'])) $stored[(int)$d['hour']] = max(0, (int)$d['count']);
    }
    $drift = [];
    if ($visits !== null) {
        $truth = vs_counts($visits, $date);
        foreach (array_unique(array_merge(array_keys($truth), array_keys($stored))) as $h) {
            if (($stored[$h] ?? 0) !== ($truth[$h] ?? 0)) $drift[] = ['h' => (int)$h, 'counter' => $stored[$h] ?? 0, 'visits' => $truth[$h] ?? 0];
        }
        usort($drift, fn($a, $b) => $a['h'] <=> $b['h']);
    }
    return ['sig' => substr(hash('sha256', implode('|', $parts)), 0, 16), 'drift' => $drift];
}

/** Gym clock right now, for the page (all comparisons happen in the gym time zone, never the browser's). */
function vs_now(): array
{
    return ['date' => today(), 'h' => (int)date('G'), 'm' => (int)date('i'), 'tz' => date_default_timezone_get()];
}

/** Everything the Expected visits board needs for one date. */
function vs_day_payload(string $date): array
{
    [$docToMid, $info] = vs_member_maps();
    $visits = vs_visits_between($date, $date, $docToMid);
    $checkins = $date <= today() ? vs_checkins_between($date, $date) : [];
    $visits = vs_match_checkins($visits, $checkins);
    $slot = vs_slot_state($date, $visits);
    return [
        'date' => $date,
        'now' => vs_now(),
        'hours' => vs_hours($date),
        'capacity' => vs_capacity(),
        'hist' => vs_has_attendance($date, $checkins),
        'visits' => vs_rows($visits, $info),
        'sig' => $slot['sig'],
        'drift' => $slot['drift'],
    ];
}

/** Every number a report needs for $from..$to. $extra = earlier dates for the daily report's history pattern. */
function vs_report_payload(string $from, string $to, array $extra = []): array
{
    [$docToMid, $info] = vs_member_maps();
    $today = today();
    $visits = vs_visits_between($from, $to, $docToMid);
    $checkins = $from <= $today ? vs_checkins_between($from, min($to, $today)) : [];
    $visits = vs_match_checkins($visits, $checkins);

    $perDay = [];
    foreach ($checkins as $c) $perDay[date('Y-m-d', $c['in'])][] = $c;
    $days = [];
    for ($d = $from; $d <= $to; $d = date('Y-m-d', strtotime($d . ' +1 day'))) {
        $days[$d] = ['hours' => vs_hours($d), 'hist' => vs_has_attendance($d, $perDay[$d] ?? [])];
    }
    $arrivals = [];
    foreach ($checkins as $c) $arrivals[] = [date('Y-m-d', $c['in']), (int)date('G', $c['in']), $c['walk'] ? 1 : 0];

    $pattern = [];
    foreach (vs_rows(vs_visits_on($extra, $docToMid), $info) as $r) {
        $pattern[] = ['date' => $r['date'], 'time' => $r['time'], 'status' => $r['status']];
    }
    return [
        'from' => $from, 'to' => $to, 'now' => vs_now(), 'days' => $days,
        'visits' => vs_rows($visits, $info), 'arrivals' => $arrivals, 'pattern' => $pattern,
    ];
}
