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
        } else {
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

/** Admin-only actions: delete members, change capacity / open-close, send broadcasts, view audit log. */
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
 * 6. Audit log: who did what, when, from where (admin can review it)
 * ===================================================================== */
function audit(string $action, string $target = '', string $detail = ''): void
{
    try {
        db()->getReference('audit')->push([
            'who' => $_SESSION['admin'] ?? 'anonymous',
            'action' => $action,
            'target' => mb_substr($target, 0, 120),
            'detail' => mb_substr($detail, 0, 300),
            'ip' => client_ip(),
            'at' => time(),
        ]);
    } catch (Throwable $t) {
        error_log('[FitSync] audit failed: ' . $t->getMessage());
    }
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
    return (bool)preg_match('/^FS-\d{4}-\d{3,6}$/', $id);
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
function members(): array
{
    $out = [];
    foreach (fetch('members') as $id => $m) {
        if (!is_array($m)) continue;
        $m['id'] = (string)$id;
        $out[$id] = $m;
    }
    return $out;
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
    $d = days_left($m['exp'] ?? today());
    if ($d < 0) return '<span class="pill bad">Expired</span>';
    if ($d <= 7) return '<span class="pill">Expires in ' . $d . 'd</span>';
    return '<span class="pill ok">Active</span>';
}

function next_member_id(array $members): string
{
    $max = 500;
    foreach ($members as $id => $_) {
        if (preg_match('/^FS-\d{4}-(\d+)$/', (string)$id, $x)) {
            $max = max($max, (int)$x[1]);
        }
    }
    return 'FS-' . date('Y') . '-' . ($max + 1);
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
 * Front-desk QR scan: toggles check-in / check-out.
 * Returns [bool ok, string message].
 */
function process_scan(string $rawId): array
{
    $id = strtoupper(trim($rawId));
    if ($id === '') return [false, 'Enter or scan a member ID.'];
    if (!valid_member_id($id)) return [false, 'That is not a valid FitSync member ID (example: FS-2026-501).'];

    $ref = db()->getReference('members/' . $id);
    $m = $ref->getValue();
    if (!is_array($m)) return [false, 'No member found with ID "' . $id . '". Check the ID and scan again.'];
    $name = ($m['fn'] ?? '') . ' ' . ($m['ln'] ?? '');

    if (days_left($m['exp'] ?? '1970-01-01') < 0) {
        audit('checkin.denied', $id, 'expired');
        return [false, $name . '\'s membership expired on ' . fmt_date($m['exp']) . '. Ask them to renew first.'];
    }

    $checkins = db()->getReference('checkins')->orderByKey()->limitToLast(300)->getValue() ?: [];

    // Already inside -> check out
    if (!empty($m['inside'])) {
        foreach (array_reverse($checkins, true) as $key => $c) {
            if (($c['mid'] ?? '') === $id && empty($c['out'])) {
                db()->getReference('checkins/' . $key . '/out')->set(time());
                break;
            }
        }
        $ref->getChild('inside')->set(false);
        audit('checkout', $id);
        return [true, $name . ' checked out.'];
    }

    // Check in
    $s = settings();
    if (empty($s['open'])) return [false, 'The gym is closed. Open it from Overview to check members in.'];
    $inside = 0;
    foreach (members() as $x) if (!empty($x['inside'])) $inside++;
    $inside = $inside + walkin_live_count(walkins_all());
    if ($inside >= (int)$s['cap']) return [false, 'The gym is at capacity (' . $s['cap'] . ').'];

    db()->getReference('checkins')->push(['mid' => $id, 'in' => time(), 'out' => 0, 'by' => $_SESSION['admin'] ?? '']);
    $ref->getChild('inside')->set(true);
    audit('checkin', $id);

    foreach (fetch('visits') as $vk => $v) {
        if (($v['mid'] ?? '') === $id && ($v['st'] ?? '') === 'Scheduled' && ($v['date'] ?? '') === today()) {
            db()->getReference('visits/' . $vk . '/st')->set('Checked in');
            break;
        }
    }
    return [true, $name . ' checked in.'];
}

require_once __DIR__ . '/walkin.php';   // rates + walk-in sessions
require_once __DIR__ . '/payments.php';   // cash payments (front desk)
