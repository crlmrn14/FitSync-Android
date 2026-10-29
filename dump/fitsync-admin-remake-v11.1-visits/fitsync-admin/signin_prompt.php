<?php
declare(strict_types=1);
/* Used by assets/signin-prompt.js on every admin page.
   GET  -> JSON: sign-in requests waiting for a "Yes / No" from this signed-in device.
   POST -> answer one (CSRF protected). Polling here must NOT keep the session alive, so the idle timeout still works. */
define('FS_NO_TOUCH', true);
require __DIR__ . '/includes/bootstrap.php';
require __DIR__ . '/includes/signin.php';

header('Content-Type: application/json; charset=utf-8');
if (empty($_SESSION['admin'])) {
    http_response_code(401);
    echo '{"items":[]}';
    exit;
}
$email = (string)$_SESSION['admin'];

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $id = (string)($_POST['id'] ?? '');
    $yes = ($_POST['answer'] ?? '') === 'yes';
    $r = sr_get(sr_user($email), $id);
    $ok = $r && ($r['kind'] ?? '') === 'device' && sr_answer(sr_user($email), $id, $yes);
    echo json_encode(['ok' => (bool)$ok]);
    exit;
}

session_write_close();
echo json_encode(['items' => sr_prompts($email)]);
