<?php
declare(strict_types=1);
/**
 * Face check-in endpoint (any signed-in staff). The browser sends the 128-number template of the face
 * in front of the camera; the server decides who it is. JSON in, JSON out.
 *   act=auto      d   identify, and if it is a confident match check them IN right away (when face_auto is on)
 *   act=identify  d   identify only (the desk then confirms)
 *   act=confirm   id  check in a member the desk confirmed after "identify"
 * Face check-in never checks anyone OUT: standing in front of the camera must not undo a check-in.
 */
require __DIR__ . '/includes/bootstrap.php';
require_login();
header('Content-Type: application/json; charset=utf-8');

function fm_out(array $a, int $code = 200): void
{
    http_response_code($code);
    echo json_encode($a);
    exit;
}

if (!face_enabled()) fm_out(['ok' => false, 'match' => false, 'msg' => 'Face check-in is turned off.'], 403);
require_post();

$act = (string)($_POST['act'] ?? '');
$members = members();
$card = function (string $id) use ($members): array {
    $m = $members[$id] ?? [];
    return ['id' => $id, 'name' => trim((string)($m['fn'] ?? '') . ' ' . (string)($m['ln'] ?? '')), 'photo' => 'face_photo.php?id=' . urlencode($id)];
};

if ($act === 'confirm') {
    $id = strtoupper(trim((string)($_POST['id'] ?? '')));
    if (!valid_member_id($id) || !isset($members[$id])) fm_out(['ok' => false, 'match' => false, 'msg' => 'Member not found.'], 404);
    if (!face_enforce_consent($id)) fm_out(['ok' => true, 'match' => false, 'msg' => 'Face check-in is turned off for this member. Please scan the QR code.']);
    [$ok, $msg] = process_scan($id, true, 'face');
    fm_out(['ok' => true, 'match' => true, 'checkedIn' => $ok, 'msg' => $msg] + $card($id));
}

if ($act !== 'auto' && $act !== 'identify') fm_out(['ok' => false, 'match' => false, 'msg' => 'Unknown action.'], 400);
if ($act === 'auto' && !face_auto()) $act = 'identify';

$d = json_decode((string)($_POST['d'] ?? ''), true);
if (!face_vector_ok($d)) fm_out(['ok' => false, 'match' => false, 'msg' => 'Bad face data.'], 400);

[$id, $dist, $why] = face_identify(array_map('floatval', array_values($d)));
if ($id === '' || !isset($members[$id])) {
    fm_out(['ok' => true, 'match' => false, 'msg' => $why !== '' ? $why : 'Face not recognised.', 'dist' => round($dist, 3)]);
}

if (!face_enforce_consent($id)) {
    fm_out(['ok' => true, 'match' => false, 'msg' => 'Face check-in is turned off for this member. Please scan the QR code.']);
}

if ($act === 'identify') {
    fm_out(['ok' => true, 'match' => true, 'checkedIn' => false, 'pending' => true, 'dist' => round($dist, 3), 'msg' => 'Recognised.'] + $card($id));
}

[$ok, $msg] = process_scan($id, true, 'face');
audit('face.match', $id, 'distance ' . round($dist, 3) . ($ok ? ' · checked in' : ' · ' . mb_substr($msg, 0, 80)));
fm_out(['ok' => true, 'match' => true, 'checkedIn' => $ok, 'dist' => round($dist, 3), 'msg' => $msg] + $card($id));
