<?php
declare(strict_types=1);

/* =====================================================================
 * Live gym occupancy for the Android app  ->  Firestore document settings/occupancy
 *
 * The app is not allowed to read users / checkins / walkins (they hold other people's private data), so the
 * website publishes ONE small public document instead. It is always RE-COUNTED from the real records
 * (never "+1 / -1"), so a check-in can only count once, a check-out can only remove once, and the number can
 * never drift or go negative.
 *
 *   settings/occupancy
 *     members        people with an open member session today (and not past closing time)
 *     memberCloseTs  unix time today's closing sweep will check those members out (0 = closing time not set)
 *     walkinPaused   walk-ins whose timer is paused (still inside)
 *     walkinEnds     unix end time of every RUNNING walk-in; the app stops counting each one when its time passes
 *     inside         members + walk-ins at the moment of this write
 *     cap            capacity from Overview (settings/gym.cap)
 *     day            Y-m-d this was counted for
 *     updatedAt      unix time of the write
 *
 * It is written only when something changed, so it is cheap to call often.
 * ===================================================================== */

/** Count the people inside right now from the real records. */
function occupancy_compute(): array
{
    $now = time();
    $todayStart = (int)strtotime(today() . ' 00:00:00');
    $cap = max(1, (int)(settings()['cap'] ?? 40));

    // Member sessions: still open (no "out"), started today, and not already past the closing-time sweep
    // (same rule as sweep_closing(), but this only READS - it never changes any record).
    $rows = db()->getReference('checkins')->orderByKey()->limitToLast(300)->getValue() ?: [];
    $openToday = [];
    foreach ($rows as $c) {
        if (!is_array($c) || !empty($c['walk']) || !empty($c['out'])) {
            continue;
        }
        $in = (int)($c['in'] ?? 0);
        if ($in < $todayStart) {
            continue;
        }
        $close = gym_close_ts(date('Y-m-d', $in));
        if ($close > $in && $now >= $close) {
            continue;
        }
        $openToday[(string)($c['mid'] ?? '')] = 1;
    }
    $members = 0;
    foreach (members() as $m) {
        // both the member flag AND an open session must agree, so a stale flag alone is never counted
        if (!empty($m['inside']) && isset($openToday[(string)$m['id']])) {
            $members++;
        }
    }

    // Walk-ins: paused ones stay inside; running ones count until their own end time.
    $paused = 0;
    $ends = [];
    foreach (walkins_all(1) as $w) {
        $st = (string)$w['status'];
        if ($st === 'paused') {
            $paused++;
        } elseif ($st === 'running') {
            $end = (int)pick($w, 't0', 0) + (int)pick($w, 'rem', 0);
            if ($end > $now) {
                $ends[] = $end;
            }
        }
    }
    sort($ends);

    return [
        'members' => $members,
        'memberCloseTs' => gym_close_ts(today()),
        'walkinPaused' => $paused,
        'walkinEnds' => $ends,
        'inside' => $members + $paused + count($ends),
        'cap' => $cap,
        'day' => today(),
    ];
}

/** Re-count and publish for the app. Never throws: the front desk must not break because of this. */
function occupancy_sync(): void
{
    static $busy = false;
    if ($busy) {
        return;
    }
    $busy = true;
    try {
        $new = occupancy_compute();
        $old = db()->getReference('settings/occupancy')->getValue();
        $same = is_array($old);
        if ($same) {
            foreach (['members', 'memberCloseTs', 'walkinPaused', 'cap', 'day'] as $k) {
                if (($old[$k] ?? null) !== $new[$k]) {
                    $same = false;
                }
            }
            // an empty list is stored as an empty map, so compare as plain lists
            if (array_values((array)($old['walkinEnds'] ?? [])) !== $new['walkinEnds']) {
                $same = false;
            }
        }
        if (!$same) {
            $new['updatedAt'] = time();
            db()->getReference('settings/occupancy')->set($new);
        }
    } catch (Throwable $t) {
        error_log('[FitSync] occupancy sync failed: ' . $t->getMessage());
    } finally {
        $busy = false;
    }
}

/** Safety net on every staff page (at most once a minute per staff session): fixes anything an action missed. */
function occupancy_heal(): void
{
    if (!empty($_SESSION['occ_t']) && time() - (int)$_SESSION['occ_t'] < 60) {
        return;
    }
    $_SESSION['occ_t'] = time();
    occupancy_sync();
}
