<?php
/**
 * Optional hardening: download the two front-end libraries into assets/vendor/ so the
 * admin panel no longer loads scripts from a third-party CDN.   Run:  php scripts/install-vendor.php
 * (The app automatically prefers these local copies when they exist.)
 */
if (PHP_SAPI !== 'cli') { http_response_code(403); exit; }

$libs = [
    'qrcode.min.js'        => 'https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js',
    'html5-qrcode.min.js'  => 'https://unpkg.com/html5-qrcode@2.3.8/html5-qrcode.min.js',
];
$dir = __DIR__ . '/../assets/vendor';
if (!is_dir($dir) && !mkdir($dir, 0755, true)) { fwrite(STDERR, "Cannot create $dir\n"); exit(1); }

$ctx = stream_context_create(['ssl' => ['verify_peer' => true, 'verify_peer_name' => true], 'http' => ['timeout' => 30, 'follow_location' => 1]]);
foreach ($libs as $name => $url) {
    $data = @file_get_contents($url, false, $ctx);
    if ($data === false || strlen($data) < 1000) { fwrite(STDERR, "FAILED  $name (download it manually from $url)\n"); continue; }
    file_put_contents("$dir/$name", $data);
    echo "OK      $name  sha384-" . base64_encode(hash('sha384', $data, true)) . "\n";
}
echo "Done. Review the files, then you may remove the CDN hosts from script-src in includes/bootstrap.php.\n";
