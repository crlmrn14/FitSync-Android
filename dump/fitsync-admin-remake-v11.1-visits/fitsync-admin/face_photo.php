<?php
declare(strict_types=1);
/**
 * Serves a member's app profile picture from THIS site, so the browser can read it for face enrollment
 * (the page's security policy only allows same-site images) and the desk can see who was recognised.
 * Staff login required. The server fetches the picture itself and only from allowed hosts.
 */
require __DIR__ . '/includes/bootstrap.php';
require_login();

$id = strtoupper(trim((string)($_GET['id'] ?? '')));
$fail = function (int $code, string $why): void {
    http_response_code($code);
    header('Content-Type: text/plain; charset=utf-8');
    echo $why;
    exit;
};
if (!valid_member_id($id)) $fail(400, 'Bad member ID');

[$img, $why] = face_photo_load(face_photo_value($id));
if ($img === null) $fail(404, $why);

header('Content-Type: ' . $img['mime']);
header('Content-Length: ' . strlen($img['bytes']));
header('Cache-Control: private, max-age=300');
header('Content-Security-Policy: default-src \'none\'; sandbox');
echo $img['bytes'];
