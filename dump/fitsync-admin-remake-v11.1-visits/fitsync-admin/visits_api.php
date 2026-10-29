<?php
declare(strict_types=1);
/**
 * visits_api.php - read-only JSON for the Visit Scheduling page (visits.php).
 *
 *   GET ?a=day&date=yyyy-mm-dd                         the Expected visits board for one date
 *   GET ?a=sig&date=yyyy-mm-dd                         a short signature of that date's slot counters; the page
 *                                                      polls it to notice visits the Android app adds, moves or
 *                                                      cancels, and reloads the board only when it changes
 *   GET ?a=report&from=yyyy-mm-dd&to=yyyy-mm-dd[&pat=d1,d2,d3,d4]
 *                                                      every number of a report (pat = earlier dates for the
 *                                                      daily report's history pattern)
 *
 * Staff login required. Loads bootstrap only (not layout.php), so the page's polling never triggers the
 * once-a-minute closing sweep or occupancy re-count, which read whole collections. Nothing is written here.
 * Background calls (&bg=1: the page's automatic refresh) do not count as activity, so an open Visits tab
 * still signs out after the idle limit, like signin_prompt.php's polling.
 */
if (($_GET['bg'] ?? '') === '1') define('FS_NO_TOUCH', true);
require __DIR__ . '/includes/bootstrap.php';
require_login();

header('Content-Type: application/json; charset=utf-8');

function vsa_out(int $code, array $data): void
{
    http_response_code($code);
    echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'GET') {
    header('Allow: GET');
    vsa_out(405, ['error' => 'Use GET.']);
}

$a = (string)($_GET['a'] ?? '');
try {
    if ($a === 'day' || $a === 'sig') {
        $date = (string)($_GET['date'] ?? '');
        if (!valid_date($date)) vsa_out(400, ['error' => 'Choose a valid date.']);
        if ($a === 'sig') vsa_out(200, ['date' => $date, 'sig' => vs_slot_state($date)['sig'], 'now' => vs_now()]);
        vsa_out(200, vs_day_payload($date));
    }

    if ($a === 'report') {
        $from = (string)($_GET['from'] ?? '');
        $to = (string)($_GET['to'] ?? '');
        if (!valid_date($from) || !valid_date($to)) vsa_out(400, ['error' => 'Choose both a start and an end date.']);
        if ($from > $to) vsa_out(400, ['error' => 'The start date must be on or before the end date.']);
        $span = (int)(new DateTime($from))->diff(new DateTime($to))->days + 1;
        if ($span > VS_MAX_SPAN) vsa_out(400, ['error' => 'Reports are limited to ' . VS_MAX_SPAN . ' days to keep Firestore reads small.']);
        $pat = [];
        foreach (explode(',', (string)($_GET['pat'] ?? '')) as $d) {
            if (valid_date($d) && $d < $from) $pat[] = $d;
        }
        vsa_out(200, vs_report_payload($from, $to, array_slice(array_values(array_unique($pat)), 0, 4)));
    }

    vsa_out(400, ['error' => 'Unknown request.']);
} catch (Throwable $t) {
    error_log('[FitSync] visits_api ' . $a . ': ' . $t->getMessage());
    vsa_out(500, ['error' => 'Could not load visits right now. Please try again.']);
}
