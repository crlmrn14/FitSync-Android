<?php
/**
 * Login diagnostic. Run from the project folder:
 *     php scripts/test-login.php
 * Asks for an email and password, then tells you exactly why sign-in works or fails.
 * (The password is shown while you type, so run this only on your own computer.)
 */
if (PHP_SAPI !== 'cli') { http_response_code(403); exit; }
require __DIR__ . '/../includes/bootstrap.php';

echo "FitSync login test\n\n";
echo "Email: ";
$email = strtolower(trim((string)fgets(STDIN)));
echo "Password (visible): ";
$pass = rtrim((string)fgets(STDIN), "\r\n");
echo "\n";

// 1. Is the email allowed by config.php?
$role = role_for_email($email);
if ($role === null) {
    echo "[PROBLEM] \"$email\" is NOT listed in admin_emails in config.php.\n";
    echo "          Add it like this:  'admin_emails' => ['$email' => 'admin'],\n\n";
} else {
    echo "[ OK ] \"$email\" is listed in config.php (role: $role)\n";
}

// 2. Ask Firebase Authentication
$key = (string)cfg('web_api_key');
if ($key === '' || strpos($key, 'YOUR_') !== false) {
    echo "[PROBLEM] web_api_key in config.php is still the placeholder.\n";
    exit(1);
}
$ch = curl_init('https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=' . urlencode($key));
curl_setopt_array($ch, [
    CURLOPT_POST => true,
    CURLOPT_RETURNTRANSFER => true,
    CURLOPT_HTTPHEADER => ['Content-Type: application/json'],
    CURLOPT_POSTFIELDS => json_encode(['email' => $email, 'password' => $pass, 'returnSecureToken' => true]),
    CURLOPT_TIMEOUT => 15,
]);
$raw = curl_exec($ch);
$err = curl_error($ch);
curl_close($ch);

if ($raw === false) {
    echo "[PROBLEM] Could not reach Firebase: $err\n          Check your internet connection (school networks sometimes block it).\n";
    exit(1);
}
$res = json_decode((string)$raw, true);

if (!empty($res['idToken'])) {
    echo "[ OK ] Firebase accepted this email and password.\n";
    echo $role === null
        ? "\nFirebase is fine. The only thing left is to add the email to admin_emails (see above).\n"
        : "\nEverything is correct. Open login.php and sign in with these details.\n";
    exit(0);
}

$code = (string)($res['error']['message'] ?? 'UNKNOWN');
$explain = [
    'EMAIL_NOT_FOUND'        => "This email is not in Firebase. Go to Authentication > Users > Add user and create it.",
    'INVALID_PASSWORD'       => "The password is wrong for this email. In Authentication > Users you can reset it (menu on the user's row).",
    'INVALID_LOGIN_CREDENTIALS' => "Wrong email or password, or the user does not exist. Check Authentication > Users for this exact email, and reset the password there if unsure.",
    'USER_DISABLED'          => "This user is disabled in Firebase. Authentication > Users > open the row menu > Enable account.",
    'OPERATION_NOT_ALLOWED'  => "Email/Password sign-in is OFF. Authentication > Sign-in method > Email/Password > Enable > Save.",
    'PASSWORD_LOGIN_DISABLED'=> "Email/Password sign-in is OFF. Authentication > Sign-in method > Email/Password > Enable > Save.",
    'TOO_MANY_ATTEMPTS_TRY_LATER' => "Firebase temporarily blocked this account after too many tries. Wait about 15 minutes.",
    'API_KEY_INVALID'        => "The web_api_key is wrong. Copy the apiKey from Project settings > Your apps > Config.",
    'INVALID_API_KEY'        => "The web_api_key is wrong. Copy the apiKey from Project settings > Your apps > Config.",
];
$hit = null;
foreach ($explain as $k => $v) {
    if (strpos($code, $k) === 0 || stripos((string)($res['error']['message'] ?? ''), 'API key not valid') !== false && strpos($k, 'API_KEY') !== false) { $hit = $v; break; }
}
echo "[PROBLEM] Firebase says: $code\n";
echo "          " . ($hit ?? 'See the message above. If the key looks right, check Authentication is set up for this project.') . "\n";
exit(1);
