<?php
/**
 * Setup check. Run from the project folder:   php scripts/check.php
 * Tells you exactly what is missing or wrong before you open the website.
 */
if (PHP_SAPI !== 'cli') { http_response_code(403); exit; }
require __DIR__ . '/../includes/bootstrap.php';

$bad = 0;
$ok = function (string $m) { echo "  [ OK ]  $m\n"; };
$no = function (string $m) use (&$bad) { $bad++; echo "  [FAIL]  $m\n"; };

echo "FitSync setup check\n\n";

version_compare(PHP_VERSION, '8.0.0', '>=') ? $ok('PHP ' . PHP_VERSION) : $no('PHP 8.0 or newer is required (you have ' . PHP_VERSION . ')');
foreach (['curl', 'openssl', 'mbstring', 'json'] as $x) {
    extension_loaded($x) ? $ok("extension $x") : $no("extension $x is disabled - remove the ';' before extension=$x in php.ini and restart Apache");
}

$sa = (string)cfg('service_account');
if (!is_file($sa)) {
    $no("service account file not found: $sa");
} else {
    $j = json_decode((string)file_get_contents($sa), true);
    if (is_array($j) && !empty($j['private_key']) && !empty($j['client_email'])) $ok('service account file (' . $j['client_email'] . ')');
    else $no('service account file is not a valid Firebase key JSON');
}

if (db_backend() === 'firestore') {
    $ok('database = Cloud Firestore' . (cfg('firestore_database') ? ' (' . cfg('firestore_database') . ')' : ' ((default) database)'));
} else {
    $url = (string)cfg('database_url');
    (strpos($url, 'YOUR-PROJECT') === false && preg_match('#^(https://|http://(localhost|127\.0\.0\.1))#', $url)) ? $ok('database_url set (Realtime Database)') : $no('database_url in config.php is still the placeholder');
}
$key = (string)cfg('web_api_key');
(strpos($key, 'YOUR_') === false && $key !== '') ? $ok('web_api_key set') : $no('web_api_key in config.php is still the placeholder');
require_once __DIR__ . '/../includes/mailer.php';
if (twofa_enabled()) {
    mail_configured() ? $ok('2-step verification on; SMTP mail configured') : $no("2-step verification is ON but 'mail' in config.php has no user/pass - codes cannot be emailed (fill it in, or set 'twofa_enabled' => false)");
} else { echo "  [ -- ]  2-step verification is OFF\n"; }
$emails = (array)cfg('admin_emails');
$emails ? $ok(count($emails) . ' staff account(s) listed in admin_emails') : $no('admin_emails in config.php is empty');

if ($bad === 0) {
    try {
        $t = microtime(true);
        db()->getReference('settings/gym')->getValue();
        $ok('connected to ' . (db_backend() === 'firestore' ? 'Cloud Firestore' : 'Firebase Realtime Database') . ' (' . round((microtime(true) - $t) * 1000) . ' ms)');
        $probe = 'selftest/probe';
        db()->getReference($probe)->set(['t' => time()]);
        $v = db()->getReference($probe)->getValue();
        db()->getReference($probe)->remove();
        (is_array($v) && isset($v['t'])) ? $ok('read / write / delete works') : $no('write test did not read back');
        foreach (['checkins' => 100, 'audit' => 200, 'notices' => 50] as $coll => $n) {
            db()->getReference($coll)->orderByKey()->limitToLast($n)->getValue();
            if (db_backend() === 'firestore' && db()->queryError() !== null) {
                $no("latest-$n query on '$coll' failed: " . db()->queryError());
                break;
            }
            $ok("latest-entries query on '$coll'");
        }
    } catch (Throwable $t) {
        $no('Firebase connection: ' . $t->getMessage());
    }
}

echo $bad ? "\n$bad problem(s) found. Fix them and run this again.\n" : "\nAll good. Open login.php in your browser.\n";
exit($bad ? 1 : 0);
