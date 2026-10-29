<?php
/**
 * One-time copy of your existing Realtime Database data into Cloud Firestore.
 * Run from the project folder (config.php must still have database_url set):
 *     php scripts/migrate-to-firestore.php
 * Safe to run again: documents are written under the same IDs, so they are overwritten, not duplicated.
 * The Realtime Database is only read, never changed.
 */
if (PHP_SAPI !== 'cli') { http_response_code(403); exit; }
require __DIR__ . '/../includes/bootstrap.php';

$sa = (string)cfg('service_account');
$url = (string)cfg('database_url');
if ($url === '' || strpos($url, 'YOUR-PROJECT') !== false) { exit("database_url in config.php is needed to read the old data.\n"); }

$old = new FbDatabase($sa, $url);
$new = new FsDatabase($sa, (string)(cfg('firestore_database') ?: '(default)'));

echo "Copying Realtime Database -> Cloud Firestore\n\n";
$total = 0;

foreach (['members', 'visits', 'checkins', 'notices', 'audit', 'rates', 'walkins', 'walkqr', 'payments'] as $coll) {
    $rows = $old->getReference($coll)->getValue();
    $n = 0;
    foreach (is_array($rows) ? $rows : [] as $id => $doc) {
        if (!is_array($doc)) continue;
        $new->putDoc($coll, (string)$id, $doc);
        $n++;
    }
    echo str_pad($coll, 14) . "$n document(s)\n";
    $total += $n;
}

$gym = $old->getReference('settings/gym')->getValue();
if (is_array($gym)) { $new->putDoc('settings', 'gym', $gym); echo str_pad('settings/gym', 14) . "1 document\n"; $total++; }

$inboxes = $old->getReference('notifications')->getValue();
$n = 0;
foreach (is_array($inboxes) ? $inboxes : [] as $mid => $items) {
    foreach (is_array($items) ? $items : [] as $key => $item) {
        if (!is_array($item)) continue;
        $new->putDoc('notifications/' . $mid . '/items', (string)$key, $item);
        $n++;
    }
}
echo str_pad('notifications', 14) . "$n document(s)\n";
$total += $n;

echo "\nDone: $total document(s) copied.\nNext: set 'database' => 'firestore' in config.php and run php scripts/check.php\n";
echo "(Login lock-out counters are not copied; they simply start fresh.)\n";
