<?php
/**
 * Optional: loads sample data into your database (Firestore or Realtime Database, whichever config.php selects).
 * Run from the project folder:   php seed.php
 */
declare(strict_types=1);
if (PHP_SAPI !== 'cli') { http_response_code(403); exit('Run this from the command line.'); }
require __DIR__ . '/includes/bootstrap.php';

$FN = ['Eugene','Mika','Paolo','Bea','Jarell','Cathy','Renz','Aly','Dino','Trish','Marco','Lian'];
$LN = ['Macasaet','Santos','Reyes','Cruz','Dizon','Lim','Garcia','Tan','Bautista','Ramos','Villar','Ocampo'];
$TYPES = plan_names();   // the Gym rates (created on first use)
walkqr_all();             // creates the main walk-in QR
$CITIES = ['Makati','Taguig','Pasig','Mandaluyong'];

db()->getReference('settings/gym')->set(['open' => true, 'cap' => 40, 'hours' => '10:00 PM']);

$ids = [];
foreach ($FN as $i => $f) {
    $id = 'FS-' . date('Y') . '-' . (501 + $i);
    $ids[] = $id;
    db()->getReference('members/' . $id)->set([
        'fn' => $f, 'ln' => $LN[$i],
        'email' => strtolower($f . '.' . $LN[$i]) . '@email.com',
        'phone' => '+63 917 ' . (100 + $i * 37) . ' ' . (4000 + $i * 211),
        'bd' => '2002-03-' . (10 + $i),
        'type' => $TYPES[$i % count($TYPES)],
        'exp' => date('Y-m-d', strtotime('+' . (($i * 3) - 2) . ' days')),   // some expiring / expired
        'region' => 'NCR', 'city' => $CITIES[$i % 4], 'brgy' => 'Guadalupe Nuevo',
        'inside' => false, 'created' => date('c'),
    ]);
    notify_member($id, 'Welcome to FitSync', 'Your account has been successfully created.');
}
$slots = cfg('slots');
foreach ([0, 1, 2, 3] as $i) {
    db()->getReference('visits')->push([
        'mid' => $ids[$i], 'date' => date('Y-m-d', strtotime('+' . $i . ' days')),
        'slot' => $slots[4], 'st' => 'Scheduled', 'created' => time(),
    ]);
}
echo "Seeded " . count($ids) . " members and 4 visits.\n";
