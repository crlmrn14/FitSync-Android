<?php
/**
 * Sends ONE test email using the 'mail' block in config.php and prints the real error.
 * Put this file in the project's scripts/ folder, then run:
 *   C:\xampp\php\php.exe scripts\test-mail.php
 */
declare(strict_types=1);
if (PHP_SAPI !== 'cli') { http_response_code(403); exit('Run this from the command line.'); }

require __DIR__ . '/../includes/bootstrap.php';
require_once __DIR__ . '/../includes/mailer.php';

ini_set('log_errors', '1');
ini_set('error_log', '');          // print "[FitSync] mail failed: ..." here instead of a log file

$m = (array)cfg('mail');
echo "openssl:  " . (extension_loaded('openssl') ? 'loaded' : 'NOT loaded (enable it in php.ini)') . "\n";
echo "host:     " . ($m['host'] ?? '(empty)') . ':' . ($m['port'] ?? '') . ' (' . ($m['secure'] ?? '') . ")\n";
echo "user:     " . ($m['user'] ?? '(empty)') . "\n";
echo "pass:     " . (!empty($m['pass']) ? strlen((string)$m['pass']) . ' characters (Gmail app passwords are 16, no spaces)' : '(empty)') . "\n\n";

echo "Send the test email to: ";
$to = trim((string)fgets(STDIN));

$ok = send_mail($to, 'FitSync test email', 'If you can read this, sending works.', '<p>If you can read this, sending works.</p>');
echo $ok
    ? "\nSENT. Check the inbox (and spam) of $to\n"
    : "\nFAILED. The reason is the [FitSync] mail failed line above.\n";