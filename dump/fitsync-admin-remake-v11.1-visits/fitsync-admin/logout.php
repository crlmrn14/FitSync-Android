<?php
require __DIR__ . '/includes/bootstrap.php';
// POST + CSRF only, so another site can't sign staff out with a hidden link/image
require_post();
audit('logout', $_SESSION['admin'] ?? '');
$_SESSION = [];
if (ini_get('session.use_cookies')) {
    $p = session_get_cookie_params();
    setcookie(session_name(), '', time() - 3600, $p['path'], $p['domain'] ?? '', $p['secure'], $p['httponly']);
}
session_destroy();
redirect('login.php');
