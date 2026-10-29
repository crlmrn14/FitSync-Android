<?php
declare(strict_types=1);

/**
 * api_confirm.php: the phone calls this right after its (test) online payment so the membership starts at once.
 *
 *   POST  {"code": "FSR-XXXXXXXX", "idToken": "<Firebase ID token>"}
 *   ->    {"ok": bool, "message": string, "newExp": "yyyy-MM-dd"}      JSON only, never HTML or a stack trace
 *
 * There is NO admin login and NO CSRF token here: the Firebase ID token is the authentication. It is checked with the
 * Identity Toolkit REST call accounts:lookup, and the uid it returns must be the owner of the request.
 * This file loads includes/bootstrap.php only (it does not load includes/layout.php, which is what calls require_login()).
 *
 * It confirms a request ONLY when ALL of these are true:
 *   - config.php has 'auto_confirm_mock' => true   (off when the line is missing)
 *   - config.php has 'auto_confirm_mock_project' equal to the project_id of the service account JSON in use
 *     (demo copy only: on the live site this stays unset, so the switch cannot work there even if it is turned on by mistake)
 *   - the request exists, is pending, source = app, mock = true
 *   - request.uid is the uid of the token
 *   - it was created in the last 10 minutes
 * Real (mock = false) payments are never confirmed here. Staff use apppayments.php for those.
 */

function api_out(int $http, bool $ok, string $message, string $newExp = ''): void
{
    if (!headers_sent()) {
        http_response_code($http);
        header('Content-Type: application/json; charset=utf-8');
    }
    echo json_encode(['ok' => $ok, 'message' => $message, 'newExp' => $newExp], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    exit;
}

function api_fail(int $http, string $message, string $why = ''): void
{
    error_log('[FitSync] api_confirm ' . $http . ': ' . ($why !== '' ? $why : $message));   // every refusal is logged (never the token)
    api_out($http, false, $message);
}

/** project_id inside the service account JSON this copy runs on, or '' if it cannot be read (then auto-confirm stays off). */
function api_service_account_project(): string
{
    $file = (string)cfg('service_account');
    $raw = ($file !== '' && is_file($file) && is_readable($file)) ? file_get_contents($file) : false;
    $sa = is_string($raw) ? json_decode($raw, true) : null;
    return (is_array($sa) && isset($sa['project_id']) && is_string($sa['project_id'])) ? trim($sa['project_id']) : '';
}

/** Firebase ID token -> uid. Returns [uid, http code, message]; uid is '' when the token is not accepted. */
function api_verify_token(string $idToken): array
{
    $key = trim((string)cfg('web_api_key'));
    if ($key === '' || strpos($key, 'YOUR_') !== false) {
        error_log('[FitSync] api_confirm: web_api_key is not set in config.php');
        return ['', 500, 'The service is not set up yet.'];
    }
    $ch = curl_init('https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=' . rawurlencode($key));
    curl_setopt_array($ch, [
        CURLOPT_POST => true,
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_POSTFIELDS => json_encode(['idToken' => $idToken]),
        CURLOPT_HTTPHEADER => ['Content-Type: application/json', 'Accept: application/json'],
        CURLOPT_TIMEOUT => 10,
        CURLOPT_CONNECTTIMEOUT => 5,
        CURLOPT_SSL_VERIFYPEER => true,
        CURLOPT_SSL_VERIFYHOST => 2,
        CURLOPT_FOLLOWLOCATION => false,
    ]);
    $raw = curl_exec($ch);
    $http = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
    $cerr = curl_error($ch);
    curl_close($ch);
    if ($raw === false) {
        error_log('[FitSync] api_confirm: token check could not reach Google: ' . $cerr);
        return ['', 502, 'Could not check your sign-in right now. Please try again.'];
    }
    $res = json_decode((string)$raw, true);
    if ($http === 200 && is_array($res) && !empty($res['users'][0]['localId']) && is_string($res['users'][0]['localId'])) {
        if (!empty($res['users'][0]['disabled'])) {
            return ['', 403, 'This account is disabled.'];
        }
        return [$res['users'][0]['localId'], 200, ''];
    }
    $why = is_array($res) ? (string)($res['error']['message'] ?? '') : '';
    if ($http === 400 && preg_match('/^(INVALID_ID_TOKEN|TOKEN_EXPIRED|USER_NOT_FOUND|CREDENTIAL_TOO_OLD_LOGIN_AGAIN)/', $why) === 1) {
        return ['', 401, 'Your sign-in is not valid. Please sign in again.'];
    }
    if ($http === 400 && strpos($why, 'USER_DISABLED') === 0) {
        return ['', 403, 'This account is disabled.'];
    }
    error_log('[FitSync] api_confirm: token check failed (HTTP ' . $http . ' ' . substr($why, 0, 80) . ')');   // e.g. a wrong web_api_key
    return ['', 502, 'Could not check your sign-in right now. Please try again.'];
}

/* ---------- start: only bootstrap is loaded, and any failure is answered as JSON ---------- */
try {
    require_once __DIR__ . '/includes/bootstrap.php';
} catch (Throwable $t) {
    error_log('[FitSync] api_confirm: bootstrap failed: ' . $t->getMessage());
    api_out(500, false, 'Server error. Please try again later.');
}
set_exception_handler(function (Throwable $t): void {
    error_log('[FitSync] api_confirm ' . get_class($t) . ': ' . $t->getMessage() . ' @ ' . $t->getFile() . ':' . $t->getLine());
    api_out(500, false, 'Server error. Please try again later.');
});

// Bootstrap opens a staff session. This call has none: drop it, send no cookie, and never act as a signed-in staff member.
if (session_status() === PHP_SESSION_ACTIVE) {
    if (empty($_COOKIE[session_name()])) {
        session_destroy();                         // a brand-new empty session: remove its file
    } else {
        session_abort();                           // a real staff cookie was sent: leave that session untouched
    }
}
header_remove('Set-Cookie');
$_SESSION = [];

if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') {
    header('Allow: POST');
    api_fail(405, 'Use POST.');
}
$body = (string)file_get_contents('php://input', false, null, 0, 8193);
if (strlen($body) > 8192) {
    api_fail(413, 'Request too large.');
}
$in = json_decode($body, true);
if (!is_array($in)) {
    api_fail(400, 'Send JSON: {"code": "...", "idToken": "..."}.');
}
$code = strtoupper(trim(is_string($in['code'] ?? null) ? $in['code'] : ''));
$idToken = trim(is_string($in['idToken'] ?? null) ? $in['idToken'] : '');
if (valid_pass_code($code, 'FSR') === false) {
    api_fail(400, 'That is not a valid payment code.');
}
if ($idToken === '' || strlen($idToken) > 4096) {
    api_fail(400, 'The sign-in token is missing.');
}

// switched off unless config.php says 'auto_confirm_mock' => true AND names the demo Firebase project this copy runs on
if (cfg('auto_confirm_mock') !== true) {
    api_fail(403, 'Automatic confirmation is turned off. The front desk will confirm your payment.');
}
$demoProject = cfg('auto_confirm_mock_project');
$thisProject = api_service_account_project();
if (!is_string($demoProject) || trim($demoProject) === '' || $thisProject === '' || hash_equals(trim($demoProject), $thisProject) === false) {
    api_fail(403, 'Automatic confirmation is turned off. The front desk will confirm your payment.',
        'auto_confirm_mock is true but auto_confirm_mock_project is missing or does not match this service account project; refused');
}

[$uid, $vHttp, $vMsg] = api_verify_token($idToken);
if ($uid === '') {
    api_fail($vHttp, $vMsg);
}

$q = app_request_load($code);
if ($q === null || app_is_payment($q) === false) {
    api_fail(404, 'Payment request not found.');
}
if (!hash_equals($q['uid'], $uid)) {
    api_fail(403, 'This payment belongs to another account.', 'uid mismatch for ' . $code);
}
if ($q['mock'] !== 1) {
    api_fail(403, 'Only test payments are confirmed automatically. The front desk will confirm yours.', 'non-mock request ' . $code);
}
if ($q['status'] === 'paid') {                      // a second tap or a retry: nothing more to do, answer the same way
    api_out(200, true, 'Payment already confirmed.', $q['newExp']);
}
if ($q['status'] !== 'pending') {
    api_fail(409, 'This payment request was cancelled.');
}
$age = time() - $q['created'];
if ($q['created'] <= 0 || $age > 600 || $age < -120) {
    api_fail(422, 'This payment request is too old. Please start again in the app.', 'request ' . $code . ' outside the 10 minute window (' . $age . 's)');
}

$res = app_payment_confirm($code);                  // locked, re-checks "pending", one payment only
if ($res['ok'] !== true) {
    api_fail((int)$res['http'], $res['http'] >= 500 ? 'The payment was saved, but we could not finish. Please tell the front desk.' : $res['message'], $code . ': ' . $res['message']);
}
api_out(200, true, $res['message'], $res['newExp']);
