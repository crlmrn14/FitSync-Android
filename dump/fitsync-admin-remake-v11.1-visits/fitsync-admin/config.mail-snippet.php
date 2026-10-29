<?php
// PASTE this 'mail' block into your existing config.php (do not replace the whole file).
// 'pass' must be a Google App Password (2-Step Verification must be ON for the account):
// https://myaccount.google.com/apppasswords
'mail' => [
    'host'      => 'smtp.gmail.com',
    'port'      => 587,
    'secure'    => 'tls',
    'user'      => 'brightfitness69@gmail.com',
    'pass'      => 'PASTE_16_CHAR_APP_PASSWORD',
    'from'      => 'brightfitness69@gmail.com',
    'from_name' => 'FitSync Admin',
],
// Optional, localhost only: logs the 6-digit code to the PHP error log if email fails.
'twofa_dev_log' => true,
