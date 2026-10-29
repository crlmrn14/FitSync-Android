<?php
declare(strict_types=1);
/**
 * Face ID management (admin only). JSON in, JSON out.
 *   act=enroll   id, d (128-number template made in the browser from the profile picture), h (picture hash the browser saw)
 *   act=consent  id, on (1/0)     record / withdraw the member's OK for face check-in
 *   act=remove   id               delete the stored face template
 */
require __DIR__ . '/includes/bootstrap.php';
require_login();
header('Content-Type: application/json; charset=utf-8');

function fe_out(bool $ok, string $msg, array $extra = [], int $code = 200): void
{
    http_response_code($code);
    echo json_encode(['ok' => $ok, 'msg' => $msg] + $extra);
    exit;
}

if (!is_admin()) fe_out(false, 'Only an administrator can manage Face ID.', [], 403);
if (!face_enabled()) fe_out(false, 'Face check-in is turned off in config.php.', [], 403);
require_post();

$act = (string)($_POST['act'] ?? '');
$id = strtoupper(trim((string)($_POST['id'] ?? '')));
if (!valid_member_id($id) || !isset(members()[$id])) fe_out(false, 'Member not found.', [], 404);
$name = trim((string)(members()[$id]['fn'] ?? '') . ' ' . (string)(members()[$id]['ln'] ?? ''));
$ref = db()->getReference('faces/' . $id);
$doc = $ref->getValue();
$doc = is_array($doc) ? $doc : [];

if ($act === 'consent') {
    $on = ($_POST['on'] ?? '') === '1';
    if ($on) {
        $uDoc = db()->getReference('users/' . members()[$id]['doc'])->getValue();
        if (face_app_consent(is_array($uDoc) ? $uDoc : null) === false) {
            fe_out(false, 'This member turned face check-in off in the app. They must switch it on there.', [], 409);
        }
    }
    if ($on) {
        $ref->update(['consent' => true, 'consent_at' => time(), 'consent_by' => (string)$_SESSION['admin']]);
    } else {
        $ref->update(['consent' => false, 'consent_at' => time(), 'consent_by' => (string)$_SESSION['admin']]);
        if (!empty($doc['d'])) $ref->getChild('d')->remove();   // withdrawing consent also deletes the template
    }
    faces_cache_clear();
    audit($on ? 'face.consent' : 'face.consent.withdraw', $id, $name);
    fe_out(true, $on ? 'Consent recorded' : 'Consent withdrawn and face data deleted');
}

if ($act === 'remove') {
    $ref->remove();
    faces_cache_clear();
    audit('face.remove', $id, $name);
    fe_out(true, 'Face data deleted');
}

if ($act === 'enroll') {
    if (face_need_consent() && !face_has_consent($id, $doc)) {
        fe_out(false, 'Record the member\'s consent first.', [], 400);
    }
    $d = json_decode((string)($_POST['d'] ?? ''), true);
    if (!face_vector_ok($d)) fe_out(false, 'The face template is not valid.', [], 400);
    $photo = face_photo_value($id);
    if ($photo === '') fe_out(false, 'This member has no profile picture.', [], 400);
    $hash = face_photo_hash($photo);
    if (!hash_equals($hash, (string)($_POST['h'] ?? ''))) {
        fe_out(false, 'The profile picture changed while enrolling. Reload and try again.', [], 409);
    }
    $row = ['d' => array_map('floatval', array_values($d)), 'src' => $hash, 'at' => time(), 'by' => (string)$_SESSION['admin'], 'ver' => 1];
    if (!isset($doc['consent']) && !face_need_consent()) $row['consent'] = true;
    $ref->update($row);
    faces_cache_clear();
    audit('face.enroll', $id, $name);
    fe_out(true, $name . ' enrolled');
}

fe_out(false, 'Unknown action.', [], 400);
