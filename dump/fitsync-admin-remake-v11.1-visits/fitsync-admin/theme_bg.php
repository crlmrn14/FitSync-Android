<?php
declare(strict_types=1);
/** Serves the saved background picture to signed-in users. The file name is a content hash, so it can be cached. */
require __DIR__ . '/includes/bootstrap.php';
require_once __DIR__ . '/includes/theme.php';
require_login();

$path = theme_image_path((string)($_GET['f'] ?? ''));
if ($path === null) {
    http_response_code(404);
    exit;
}
$mime = ['jpg' => 'image/jpeg', 'png' => 'image/png', 'webp' => 'image/webp'];
header('Content-Type: ' . $mime[strtolower(pathinfo($path, PATHINFO_EXTENSION))]);
header('Content-Length: ' . filesize($path));
header('Cache-Control: private, max-age=604800, immutable');
header_remove('Pragma');
header("Content-Security-Policy: default-src 'none'; sandbox");
readfile($path);
