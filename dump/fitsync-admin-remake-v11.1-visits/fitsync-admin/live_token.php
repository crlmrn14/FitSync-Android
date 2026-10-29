<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';   // enforces the staff login (redirects to login.php otherwise)
header('Content-Type: application/json');

$sa = json_decode((string)file_get_contents((string)cfg('service_account')), true);
if (!is_array($sa) || empty($sa['client_email']) || empty($sa['private_key'])) {
    http_response_code(500);
    echo json_encode(['error' => 'service account not readable']);
    exit;
}

$b64 = fn(string $s): string => rtrim(strtr(base64_encode($s), '+/', '-_'), '=');
$now = time();
$head  = $b64(json_encode(['alg' => 'RS256', 'typ' => 'JWT']));
$claim = $b64(json_encode([
    'iss' => $sa['client_email'],
    'sub' => $sa['client_email'],
    'aud' => 'https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit',
    'iat' => $now,
    'exp' => $now + 3600,
    'uid' => 'admin-site',
    'claims' => ['admin' => true],      // becomes request.auth.token.admin in firestore.rules
]));

$sig = '';
$key = openssl_pkey_get_private($sa['private_key']);
if ($key === false || !openssl_sign("$head.$claim", $sig, $key, OPENSSL_ALGO_SHA256)) {
    http_response_code(500);
    echo json_encode(['error' => 'could not sign token']);
    exit;
}
echo json_encode(['token' => "$head.$claim." . $b64($sig)]);