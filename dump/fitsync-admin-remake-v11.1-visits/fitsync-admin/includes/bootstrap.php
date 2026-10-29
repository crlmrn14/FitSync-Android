<?php
declare(strict_types=1);

$GLOBALS['CFG'] = require __DIR__ . '/../config.php';
date_default_timezone_set($GLOBALS['CFG']['timezone']);

/* =====================================================================
 * 1. Error handling: never leak stack traces, keys or paths to the browser
 * ===================================================================== */
ini_set('display_errors', '0');
ini_set('log_errors', '1');
error_reporting(E_ALL);

set_exception_handler(function (Throwable $t) {
    error_log('[FitSync] ' . get_class($t) . ': ' . $t->getMessage() . ' @ ' . $t->getFile() . ':' . $t->getLine());
    if (!headers_sent()) http_response_code(500);
    echo '<!DOCTYPE html><meta charset="utf-8"><title>Error</title>'
       . '<body style="font-family:sans-serif;padding:40px"><h1>Something went wrong</h1>'
       . '<p>The request could not be completed. Please try again, or contact the administrator.</p></body>';
    exit;
});

/* =====================================================================
 * 2. Transport security: HTTPS everywhere except localhost
 * ===================================================================== */
function is_https(): bool
{
    return (!empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off')
        || (($_SERVER['HTTP_X_FORWARDED_PROTO'] ?? '') === 'https' && !empty($GLOBALS['CFG']['trust_proxy']));
}

function is_local(): bool
{
    $h = strtolower(preg_replace('/:\d+$/', '', $_SERVER['HTTP_HOST'] ?? ''));
    return in_array($h, ['localhost', '127.0.0.1', '[::1]'], true) || PHP_SAPI === 'cli';
}

if (PHP_SAPI !== 'cli' && !is_https() && !is_local() && !empty($GLOBALS['CFG']['force_https'])) {
    $host = $_SERVER['HTTP_HOST'] ?? '';
    // only redirect to the host we expect, never to an attacker-supplied Host header
    $allowed = $GLOBALS['CFG']['allowed_hosts'] ?? [];
    if ($allowed && !in_array(strtolower($host), array_map('strtolower', $allowed), true)) {
        http_response_code(400);
        exit('Invalid host.');
    }
    header('Location: https://' . $host . ($_SERVER['REQUEST_URI'] ?? '/'), true, 301);
    exit;
}

/* =====================================================================
 * 3. Security headers + Content-Security-Policy (script nonce)
 * ===================================================================== */
$GLOBALS['NONCE'] = base64_encode(random_bytes(16));

function nonce(): string
{
    return $GLOBALS['NONCE'];
}

if (PHP_SAPI !== 'cli') {
    $n = $GLOBALS['NONCE'];
    header("Content-Security-Policy: default-src 'self'; "
        . "script-src 'self' 'nonce-$n' https://cdnjs.cloudflare.com https://unpkg.com; "
        . "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; "
        . "font-src https://fonts.gstatic.com; "
        . "img-src 'self' data: blob:; connect-src 'self'; "
        . "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'none'");
    header('X-Frame-Options: DENY');
    header('X-Content-Type-Options: nosniff');
    header('Referrer-Policy: no-referrer');
    header('Permissions-Policy: camera=(self), microphone=(), geolocation=(), payment=()');
    header('Cross-Origin-Opener-Policy: same-origin');
    header('Cross-Origin-Resource-Policy: same-origin');
    header('Cache-Control: no-store, no-cache, must-revalidate, private');
    header('Pragma: no-cache');
    header_remove('X-Powered-By');
    if (is_https()) header('Strict-Transport-Security: max-age=31536000; includeSubDomains');
}

/* =====================================================================
 * 4. Hardened sessions
 * ===================================================================== */
if (PHP_SAPI !== 'cli') {
    ini_set('session.use_strict_mode', '1');
    ini_set('session.use_only_cookies', '1');
    ini_set('session.cookie_httponly', '1');
    session_name('fitsync_sid');
    session_set_cookie_params([
        'lifetime' => 0,
        'path' => '/',
        'secure' => is_https(),
        'httponly' => true,
        'samesite' => 'Strict',
    ]);
    session_start();

    if (!empty($_SESSION['admin'])) {
        $idle = (int)($GLOBALS['CFG']['session_idle_minutes'] ?? 30) * 60;
        $max = (int)($GLOBALS['CFG']['session_max_hours'] ?? 8) * 3600;
        $ua = hash('sha256', $_SERVER['HTTP_USER_AGENT'] ?? '');
        $expired = (time() - ($_SESSION['last'] ?? 0) > $idle)
            || (time() - ($_SESSION['born'] ?? 0) > $max)
            || !hash_equals($_SESSION['ua'] ?? '', $ua);   // session stolen to another browser
        if ($expired) {
            $_SESSION = [];
            session_destroy();
            session_start();
            $_SESSION['flash'] = ['Your session ended. Please sign in again.', 'err'];
        } elseif (!defined('FS_NO_TOUCH')) {   // background polling (signin_prompt.php) must not keep a session alive
            $_SESSION['last'] = time();
        }
    }
}

require __DIR__ . '/firebase.php';    // built-in Realtime Database client: no Composer needed
require __DIR__ . '/firestore.php';   // built-in Cloud Firestore client: no Composer needed

/* ---------- Config + Firebase ---------- */
function cfg(string $k)
{
    return $GLOBALS['CFG'][$k] ?? null;
}

/** 'firestore' or 'rtdb' (Realtime Database). Set 'database' in config.php. */
function db_backend(): string
{
    return strtolower((string)cfg('database')) === 'firestore' ? 'firestore' : 'rtdb';
}

function db()
{
    static $db = null;
    if ($db === null) {
        if (db_backend() === 'firestore') {
            $db = new FsDatabase((string)cfg('service_account'), (string)(cfg('firestore_database') ?: '(default)'));
        } else {
            $db = new FbDatabase((string)cfg('service_account'), (string)cfg('database_url'));
        }
    }
    return $db;
}

function fetch(string $path): array
{
    $v = db()->getReference($path)->getValue();
    return is_array($v) ? $v : [];
}

/* =====================================================================
 * 5. Roles & permissions
 *    admin_emails in config.php may be ['a@x.com'] (all admins) or
 *    ['a@x.com' => 'admin', 'b@x.com' => 'staff'].
 * ===================================================================== */
function role_for_email(string $email): ?string
{
    foreach ((array)cfg('admin_emails') as $k => $v) {
        $mail = is_int($k) ? $v : $k;
        $role = is_int($k) ? 'admin' : $v;
        if (strcasecmp((string)$mail, $email) === 0) return $role === 'staff' ? 'staff' : 'admin';
    }
    return null;
}

function is_admin(): bool
{
    return ($_SESSION['role'] ?? '') === 'admin';
}

/** Admin-only actions: delete members, change capacity / open-close, send broadcasts, manage app accounts. */
function require_admin(): void
{
    if (!is_admin()) {
        http_response_code(403);
        flash('Only an administrator can do that.', 'err');
        redirect('index.php');
    }
}

/* ---------- Helpers ---------- */
function e($s): string
{
    return htmlspecialchars((string)($s ?? ''), ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
}

function redirect(string $to): void
{
    header('Location: ' . $to);
    exit;
}

function flash(?string $msg = null, string $type = 'ok')
{
    if ($msg !== null) {
        $_SESSION['flash'] = [$msg, $type];
        return null;
    }
    $f = $_SESSION['flash'] ?? null;
    unset($_SESSION['flash']);
    return $f;
}

function client_ip(): string
{
    $ip = $_SERVER['REMOTE_ADDR'] ?? '0.0.0.0';
    if (!empty($GLOBALS['CFG']['trust_proxy']) && !empty($_SERVER['HTTP_X_FORWARDED_FOR'])) {
        $ip = trim(explode(',', $_SERVER['HTTP_X_FORWARDED_FOR'])[0]);
    }
    return filter_var($ip, FILTER_VALIDATE_IP) ? $ip : '0.0.0.0';
}

/* ---------- CSRF ---------- */
function csrf(): string
{
    if (empty($_SESSION['csrf'])) {
        $_SESSION['csrf'] = bin2hex(random_bytes(32));
    }
    return $_SESSION['csrf'];
}

function csrf_field(): string
{
    return '<input type="hidden" name="csrf" value="' . e(csrf()) . '">';
}

function require_post(): void
{
    if ($_SERVER['REQUEST_METHOD'] !== 'POST' || !hash_equals(csrf(), (string)($_POST['csrf'] ?? ''))) {
        http_response_code(400);
        exit('Invalid or expired request. Go back, refresh the page and try again.');
    }
}

function require_login(): void
{
    if (empty($_SESSION['admin'])) {
        redirect('login.php');
    }
}

/* =====================================================================
 * 6. Audit log: REMOVED. audit() is kept as an empty function only so the
 *    pages that still call it keep working. It stores nothing.
 * ===================================================================== */
function audit(string $action, string $target = '', string $detail = ''): void
{
}

/* =====================================================================
 * 7. Login throttling (per IP and per email), stored in Firebase
 * ===================================================================== */
function throttle_key(string $kind, string $v): string
{
    return 'throttle/' . $kind . '_' . substr(hash('sha256', strtolower($v) . '|' . ($GLOBALS['CFG']['web_api_key'] ?? '')), 0, 32);
}

function throttle_locked(string $email): int
{
    $max = (int)(cfg('max_login_attempts') ?: 5);
    $win = (int)(cfg('lockout_minutes') ?: 15) * 60;
    $wait = 0;
    foreach ([throttle_key('ip', client_ip()), throttle_key('em', $email)] as $p) {
        $r = db()->getReference($p)->getValue();
        if (is_array($r) && ($r['n'] ?? 0) >= $max && time() - ($r['t'] ?? 0) < $win) {
            $wait = max($wait, $win - (time() - $r['t']));
        }
    }
    return $wait;
}

function throttle_fail(string $email): void
{
    $win = (int)(cfg('lockout_minutes') ?: 15) * 60;
    foreach ([throttle_key('ip', client_ip()), throttle_key('em', $email)] as $p) {
        $ref = db()->getReference($p);
        $r = $ref->getValue();
        $n = (is_array($r) && time() - ($r['t'] ?? 0) < $win) ? ($r['n'] ?? 0) + 1 : 1;
        $ref->set(['n' => $n, 't' => time()]);
    }
}

function throttle_clear(string $email): void
{
    db()->getReference(throttle_key('em', $email))->remove();
    db()->getReference(throttle_key('ip', client_ip()))->remove();
}

/* =====================================================================
 * 8. Input validation helpers
 * ===================================================================== */
function valid_member_id(string $id): bool
{
    // App members: FS-XXXXXXXX (8 letters/digits, created when they register in the Android app).
    // The older style FS-2026-501 is still accepted.
    return (bool)preg_match('/^FS-([A-Z0-9]{8}|\d{4}-\d{3,6})$/', $id);
}

function valid_date(string $d): bool
{
    $x = DateTime::createFromFormat('Y-m-d', $d);
    return $x && $x->format('Y-m-d') === $d && (int)$x->format('Y') >= 1900 && (int)$x->format('Y') <= 2100;
}

function clean_text(string $s, int $max): string
{
    $s = preg_replace('/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F]/u', '', $s) ?? '';
    return mb_substr(trim($s), 0, $max);
}

/** Use a self-hosted copy in assets/vendor/ when present (php scripts/install-vendor.php), else the CDN. */
function vendor_url(string $file, string $cdn): string
{
    return is_file(__DIR__ . '/../assets/vendor/' . $file) ? 'assets/vendor/' . $file : $cdn;
}

/* ---------- Domain helpers ---------- */
/**
 * Members = the documents in the Firestore collection "users" (the Android app writes them
 * when someone registers). Each one is converted into the short field names this admin site uses.
 */
function members(): array
{
    $out = [];
    foreach (fetch('users') as $docId => $u) {
        if (!is_array($u)) continue;
        if (($u['role'] ?? 'member') !== 'member') continue;   // ignore non-member accounts
        $m = member_from_user((string)$docId, $u);
        $out[$m['id']] = $m;
    }
    return $out;
}

/** users/{docId} (app field names) -> admin field names. */
function member_from_user(string $docId, array $u): array
{
    $id = (string)($u['memberId'] ?? '');
    if ($id === '') $id = 'FS-' . strtoupper(substr($docId, 0, 8));   // same rule the app uses
    $m = [
        'doc'      => $docId,                          // the Firestore document ID (needed for saving)
        'id'       => $id,                             // the member ID shown on screen / in the QR
        'fn'       => (string)($u['firstName'] ?? ''),
        'ln'       => (string)($u['lastName'] ?? ''),
        'email'    => (string)($u['email'] ?? ''),
        'phone'    => (string)($u['phone'] ?? ''),
        'bd'       => (string)($u['birthdate'] ?? ''),
        'gender'   => (string)($u['gender'] ?? ''),
        'region'   => (string)($u['region'] ?? ''),
        'province' => (string)($u['province'] ?? ''),
        'city'     => (string)($u['city'] ?? ''),
        'brgy'     => (string)($u['barangay'] ?? ''),
        'status'   => (string)($u['accountStatus'] ?? 'active'),
        'source'   => (string)($u['source'] ?? 'app'),   // 'app' = registered in the app, 'admin' = added at the desk
        'inside'   => !empty($u['inside']),
        'created'  => !empty($u['createdAt']) ? date('c', intdiv((int)$u['createdAt'], 1000)) : '',
    ];
    // Plan + expiry are assigned by staff; a brand-new app member has neither yet.
    if (!empty($u['membershipType'])) $m['type'] = (string)$u['membershipType'];
    if (!empty($u['membershipExp']))  $m['exp']  = (string)$u['membershipExp'];
    return $m;
}

/** One member (admin shape) by member ID, or null. */
function member_doc(string $id): ?array
{
    return members()[$id] ?? null;
}

function settings(): array
{
    $s = db()->getReference('settings/gym')->getValue();
    return array_merge(['open' => true, 'cap' => 40, 'hours' => '10:00 PM'], is_array($s) ? $s : []);
}

function today(): string
{
    return date('Y-m-d');
}

function days_left(string $exp): int
{
    $a = new DateTime(today());
    $b = new DateTime($exp);
    return (int)$a->diff($b)->format('%r%a');
}

function fmt_date(?string $d, string $f = 'F j, Y'): string
{
    return $d ? date($f, strtotime($d)) : '—';
}

function full_name(?array $m): string
{
    return $m ? e(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '')) : 'Unknown member';
}

function member_status_pill(array $m): string
{
    if (($m['status'] ?? 'active') !== 'active') return '<span class="pill bad">Inactive</span>';
    if (empty($m['exp'])) return '<span class="pill">No plan yet</span>';
    $d = days_left($m['exp']);
    if ($d < 0) return '<span class="pill bad">Expired</span>';
    if ($d <= 7) return '<span class="pill">Expires in ' . $d . 'd</span>';
    return '<span class="pill ok">Active</span>';
}

/** New ID for a member added at the front desk (same style as app members: FS-XXXXXXXX). */
function new_member_id(array $members): string
{
    $chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    do {
        $id = 'FS-';
        for ($i = 0; $i < 8; $i++) $id .= $chars[random_int(0, strlen($chars) - 1)];
    } while (isset($members[$id]));
    return $id;
}

/** Push a notice into a member's notification inbox (read by the member app). */
function notify_member(string $mid, string $type, string $body): void
{
    if (!valid_member_id($mid)) return;
    db()->getReference('notifications/' . $mid)->push([
        'type' => $type, 'body' => $body, 'at' => time(), 'read' => false,
    ]);
}

/**
 * Seconds during which a second scan of the same member is refused. It stops a double scan
 * (camera firing twice, double click, two desks) from checking someone in and straight back out.
 * Optional: add 'scan_cooldown_seconds' => 15 to config.php to change it (0 turns it off).
 */
function scan_cooldown_seconds(): int
{
    $v = cfg('scan_cooldown_seconds');
    return is_numeric($v) ? max(0, (int)$v) : 15;
}

/** "1h 20m" / "35m" / "under a minute" */
function scan_duration_text(int $seconds): string
{
    $m = intdiv(max(0, $seconds), 60);
    if ($m < 1) return 'under a minute';
    return $m >= 60 ? intdiv($m, 60) . 'h ' . ($m % 60) . 'm' : $m . 'm';
}

/**
 * Front-desk QR scan: toggles check-in / check-out.
 * Returns [bool ok, string message].
 *
 * Scans are handled one at a time (file lock), so two scans of the same member that arrive together
 * can never create two check-in records.
 */
function process_scan(string $rawId, bool $checkInOnly = false, string $via = ''): array
{
    $lock = @fopen(sys_get_temp_dir() . '/fitsync-scan.lock', 'c');
    if ($lock) flock($lock, LOCK_EX);
    try {
        $result = process_scan_locked($rawId, $checkInOnly, $via);
        occupancy_sync();               // re-count for the app (inside the lock, so scans never overlap)
        return $result;
    } finally {
        if ($lock) {
            flock($lock, LOCK_UN);
            fclose($lock);
        }
    }
}

function process_scan_locked(string $rawId, bool $checkInOnly = false, string $via = ''): array
{
    $id = strtoupper(trim($rawId));
    if ($id === '') return [false, 'Enter or scan a member ID.'];
    if (!valid_member_id($id)) return [false, 'That is not a valid FitSync member ID (example: FS-A1B2C3D4).'];

    $all = members();
    $m = $all[$id] ?? null;
    if (!is_array($m)) return [false, 'No member found with ID "' . $id . '". Check the ID and scan again.'];
    $ref = db()->getReference('users/' . $m['doc']);
    $name = trim(($m['fn'] ?? '') . ' ' . ($m['ln'] ?? ''));
    $now = time();

    // This member's sessions in the log: still open (no "out" time), and their latest activity
    $checkins = db()->getReference('checkins')->orderByKey()->limitToLast(300)->getValue() ?: [];
    $open = [];
    $lastEvent = 0;
    foreach ($checkins as $key => $c) {
        if (!is_array($c) || ($c['mid'] ?? '') !== $id) continue;
        $lastEvent = max($lastEvent, (int)($c['in'] ?? 0), (int)($c['out'] ?? 0));
        if (empty($c['out'])) $open[$key] = (int)($c['in'] ?? 0);
    }

    // A session left open from a PREVIOUS day (member forgot to scan out): close it at the end of that
    // day, mark it auto-closed, and clear the "inside" flag. Otherwise today's first scan would be
    // read as a check-out of yesterday's visit.
    $todayStart = (int)strtotime(today() . ' 00:00:00');
    foreach ($open as $key => $in) {
        if ($in < $todayStart) {
            db()->getReference('checkins/' . $key . '/out')->set((int)strtotime(date('Y-m-d', $in) . ' 23:59:59'));
            db()->getReference('checkins/' . $key . '/auto')->set(true);
            unset($open[$key]);
            audit('checkout.auto', $id, 'left open from ' . date('Y-m-d', $in));
            if (!empty($m['inside']) && !$open) {
                $ref->getChild('inside')->set(false);
                $m['inside'] = false;
            }
        }
    }

    $insideNow = $open !== [] || !empty($m['inside']);
    $cool = scan_cooldown_seconds();
    if ($cool > 0 && $lastEvent > 0 && ($now - $lastEvent) < $cool) {
        audit('scan.duplicate', $id, ($now - $lastEvent) . 's');
        return [false, $name . ' was just ' . ($insideNow ? 'checked in' : 'checked out')
            . ' (' . ($now - $lastEvent) . 's ago). Scan ignored. If this is not a double scan, try again in a few seconds.'];
    }

    // Face check-in only ever checks IN. Someone standing in front of the camera after check-in must not
    // be checked straight back out; check-out stays on the QR / manual scan.
    if ($checkInOnly && $insideNow) {
        return [false, $name . ' is already inside. Face check-in only checks in; scan the QR to check out.'];
    }

    // Already inside -> check out. Always allowed, even if the plan has since expired or the account
    // was deactivated, so nobody gets stuck "inside".
    if ($insideNow) {
        $since = $open ? min($open) : 0;
        foreach (array_keys($open) as $key) {
            db()->getReference('checkins/' . $key . '/out')->set($now);   // closes every open session
        }
        $ref->getChild('inside')->set(false);
        audit('checkout', $id);
        return [true, $name . ' checked out at ' . date('g:i A', $now)
            . ($since ? ' (' . scan_duration_text($now - $since) . ' inside).' : '.')];
    }

    // Check in: the account and plan must be valid
    if (($m['status'] ?? 'active') !== 'active') {
        audit('checkin.denied', $id, 'inactive');
        return [false, $name . '\'s account is inactive. Ask a manager to reactivate it.'];
    }
    if (empty($m['exp'])) {
        audit('checkin.denied', $id, 'no plan');
        return [false, $name . ' has no membership plan yet. Assign a plan under Members first.'];
    }
    if (days_left($m['exp']) < 0) {
        audit('checkin.denied', $id, 'expired');
        return [false, $name . '\'s membership expired on ' . fmt_date($m['exp']) . '. Ask them to renew first.'];
    }

    $s = settings();
    if (empty($s['open'])) return [false, 'The gym is closed. Open it from Overview to check members in.'];
    $inside = 0;
    foreach ($all as $x) if (!empty($x['inside'])) $inside++;
    $inside += walkin_live_count(walkins_all());   // walk-ins count toward capacity
    if ($inside >= (int)$s['cap']) return [false, 'The gym is at capacity (' . $s['cap'] . ').'];

    $row = ['mid' => $id, 'in' => $now, 'out' => 0, 'by' => $_SESSION['admin'] ?? ''];
    if ($via !== '') $row['via'] = $via;               // e.g. 'face'
    db()->getReference('checkins')->push($row);
    $ref->getChild('inside')->set(true);
    audit($via === 'face' ? 'checkin.face' : 'checkin', $id);

    // Mark today's planned visit as attended (app visits too: visits_all() maps their uid to the member ID,
    // and visit_set_status() updates both the desk's "st" and the app's "status").
    $todays = [];
    foreach (visits_all() as $vk => $v) {
        if (($v['mid'] ?? '') === $id && ($v['st'] ?? '') === 'Scheduled' && ($v['date'] ?? '') === today()) {
            $todays[$vk] = abs((int)vs_visit_hour($v) - (int)date('G', $now));   // the one closest to now
        }
    }
    if ($todays) {
        asort($todays);
        visit_set_status((string)array_key_first($todays), 'Checked in');
    }
    return [true, $name . ' checked in at ' . date('g:i A', $now) . '. Membership valid until ' . fmt_date($m['exp']) . '.'];
}

require_once __DIR__ . '/walkin.php';   // rates + walk-in sessions
require_once __DIR__ . '/payments.php'; // payment records + receipts
require_once __DIR__ . '/flows.php';    // walk-in passes, closing time, app membership requests
require_once __DIR__ . '/occupancy.php'; // live occupancy published for the Android app
require_once __DIR__ . '/faces.php';    // face recognition check-in (templates, photo lookup, matching)
require_once __DIR__ . '/visitslots.php'; // hourly visit slots shared with the app (capacity, Expected Visits)

//NEWLY ADDED 8/10/26 2:30am
/** All visits in the admin's shape, whether written by the app or by the desk. */
function visits_all(): array
{
    $docToMid = [];
    foreach (members() as $m) $docToMid[$m['doc']] = $m['id'];
    $out = [];
    foreach (fetch('visits') as $key => $v) {
        if (!is_array($v)) continue;
        $out[$key] = visit_normalize($v, $docToMid);
    }
    return $out;
}

/**
 * One visit document in the admin's shape. App visits (they carry userId) get the member ID, the "h:mm AM"
 * slot text and the desk status word from the app's own fields. Shared by visits_all() and the Visits page,
 * which reads only the days it shows.
 */
function visit_normalize(array $v, array $docToMid): array
{
    if (isset($v['userId'])) {                      // written by the Android app
        $v['mid']  = $docToMid[$v['userId']] ?? '';
        $v['slot'] = !empty($v['time']) ? date('g:i A', strtotime((string)$v['time'])) : '';
        $v['st']   = match ($v['status'] ?? 'scheduled') {
            'cancelled'  => 'Cancelled',
            'checked_in' => 'Checked in',
            default      => 'Scheduled',
        };
    }
    return $v;
}

/** Keeps both vocabularies in sync so the app sees admin actions. */
function visit_set_status(string $key, string $st): void
{
    $ref = db()->getReference('visits/' . $key);
    $ref->getChild('st')->set($st);
    $ref->getChild('status')->set($st === 'Checked in' ? 'checked_in' : strtolower($st));
}