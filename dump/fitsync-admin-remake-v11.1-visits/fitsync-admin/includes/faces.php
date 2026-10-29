<?php
declare(strict_types=1);

/* =====================================================================
 * Face recognition check-in (data layer)
 *
 * HOW IT WORKS
 *  - The member's profile picture from the app is turned into a 128-number "face template" by the
 *    browser (face-api.js, models in assets/models). Only those 128 numbers are stored, never a photo copy.
 *  - At the desk, the camera page computes the same 128 numbers for the face in front of it and sends
 *    them here. THIS file compares them with the stored templates and decides who it is.
 *    Templates never leave the server: the browser only learns "matched: Ana Cruz".
 *  - A match checks the member IN straight away (process_scan with check-in only).
 *
 * STORAGE  Firestore  faces/{memberId}
 *    consent     true when staff recorded the member's OK for face check-in
 *    consent_at, consent_by
 *    d           [128 numbers]   the face template (absent until enrolled)
 *    src         hash of the profile picture it was made from (detects a changed picture)
 *    at, by      when / who enrolled
 * ===================================================================== */

/** Euclidean distance at or below which two faces count as the same person (face-api: 0.6 is the usual limit). */
function face_threshold(): float
{
    $v = cfg('face_threshold');
    return is_numeric($v) ? max(0.2, min(0.7, (float)$v)) : 0.45;
}

/** The best match must beat the runner-up by at least this much (stops look-alikes being mixed up). */
function face_margin(): float
{
    $v = cfg('face_margin');
    return is_numeric($v) ? max(0.0, min(0.3, (float)$v)) : 0.06;
}

function face_enabled(): bool
{
    return cfg('face_enabled') !== false;
}

/** true = check in the moment a face is recognised; false = the desk must press Confirm. */
function face_auto(): bool
{
    return cfg('face_auto') !== false;
}

function face_need_consent(): bool
{
    return cfg('face_require_consent') !== false;
}

/** User-document fields that may hold the profile picture (the Android app's field name is not known to this site). */
function face_photo_fields(): array
{
    $f = cfg('face_photo_fields');
    if (is_array($f) && $f) return array_values(array_map('strval', $f));
    return ['photoUrl', 'photoURL', 'profilePhotoUrl', 'profilePictureUrl', 'profilePicture', 'profilePic',
            'profileImage', 'profileImageUrl', 'avatarUrl', 'avatar', 'imageUrl', 'image', 'photo'];
}

/** Hosts a profile picture may be downloaded from (the server fetches it, so this is an allow-list, never "any URL"). */
function face_photo_hosts(): array
{
    $extra = cfg('face_photo_hosts');
    return array_merge(['firebasestorage.googleapis.com', 'storage.googleapis.com', 'firebasestorage.app'],
        is_array($extra) ? array_map('strtolower', array_map('strval', $extra)) : []);
}

function face_host_allowed(string $host): bool
{
    $host = strtolower($host);
    foreach (face_photo_hosts() as $h) {
        if ($host === $h || str_ends_with($host, '.' . $h)) return true;
    }
    return $host === 'googleusercontent.com' || str_ends_with($host, '.googleusercontent.com');
}

/** The profile-picture value in an app user document (URL, data: URI or base64), or ''. */
function face_photo_from_user(array $u): string
{
    foreach (face_photo_fields() as $k) {
        if (!empty($u[$k]) && is_string($u[$k])) return trim($u[$k]);
    }
    return '';
}

/** The raw profile-picture value for one member, or ''. */
function face_photo_value(string $mid): string
{
    $m = members()[$mid] ?? null;
    if ($m === null) return '';
    $u = db()->getReference('users/' . $m['doc'])->getValue();
    return is_array($u) ? face_photo_from_user($u) : '';
}

/** Short fingerprint of a picture value, so a changed profile picture can be noticed. */
function face_photo_hash(string $value): string
{
    return $value === '' ? '' : substr(hash('sha256', preg_replace('/[?&]token=[^&]*/', '', $value) ?? $value), 0, 16);
}

/**
 * Picture bytes + mime type for a member, or [null, reason].
 * Accepts a data: URI, plain base64, or an https download URL on an allowed host.
 */
function face_photo_load(string $value): array
{
    if ($value === '') return [null, 'No profile picture'];
    $bytes = null;
    if (preg_match('#^data:image/[a-z+.\-]+;base64,(.+)$#is', $value, $x) === 1) {
        $bytes = base64_decode($x[1], true);
    } elseif (preg_match('#^https://#i', $value) === 1) {
        $p = parse_url($value);
        $host = strtolower((string)($p['host'] ?? ''));
        if ($host === '' || !face_host_allowed($host) || isset($p['user']) || isset($p['port'])) {
            return [null, 'Picture host not allowed (' . $host . '). Add it to face_photo_hosts in config.php'];
        }
        if (!extension_loaded('curl')) return [null, 'PHP curl is not enabled'];
        $ch = curl_init($value);
        $got = '';
        curl_setopt_array($ch, [
            CURLOPT_RETURNTRANSFER => false, CURLOPT_FOLLOWLOCATION => false, CURLOPT_TIMEOUT => 15,
            CURLOPT_CONNECTTIMEOUT => 8, CURLOPT_PROTOCOLS => CURLPROTO_HTTPS,
            CURLOPT_WRITEFUNCTION => function ($ch, $chunk) use (&$got) {
                $got .= $chunk;
                return strlen($got) > 6 * 1024 * 1024 ? -1 : strlen($chunk);   // 6 MB cap
            },
        ]);
        curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
        curl_close($ch);
        if ($code !== 200 || $got === '') return [null, 'Picture could not be downloaded (HTTP ' . $code . ')'];
        $bytes = $got;
    } elseif (preg_match('#^[A-Za-z0-9+/=\s]{200,}$#', $value) === 1) {
        $bytes = base64_decode($value, true);
    } else {
        return [null, 'Picture value is not a link or image data'];
    }
    if (!is_string($bytes) || $bytes === '' || strlen($bytes) > 6 * 1024 * 1024) return [null, 'Picture is empty or too large'];
    $info = @getimagesizefromstring($bytes);
    $mime = is_array($info) ? (string)($info['mime'] ?? '') : '';
    if (!in_array($mime, ['image/jpeg', 'image/png', 'image/webp'], true)) return [null, 'Picture is not a JPEG, PNG or WebP image'];
    return [['bytes' => $bytes, 'mime' => $mime], ''];
}

/* ---------------- templates (stored in faces/{memberId}) ---------------- */

function faces_cache_file(): string
{
    return rtrim(sys_get_temp_dir(), '/\\') . DIRECTORY_SEPARATOR . 'fitsync_faces_' . substr(hash('sha256', (string)cfg('service_account')), 0, 16) . '.json';
}

function faces_cache_clear(): void
{
    @unlink(faces_cache_file());
}

/** Every face document: memberId => row. */
function faces_all(): array
{
    $out = [];
    foreach (fetch('faces') as $id => $f) {
        if (is_array($f) && valid_member_id((string)$id)) $out[(string)$id] = $f;
    }
    return $out;
}

/** Valid templates only, memberId => [128 floats]. Cached for a short time so each camera frame does not hit the database. */
function face_templates(): array
{
    $file = faces_cache_file();
    if (is_file($file) && time() - (int)@filemtime($file) < 120) {
        $c = json_decode((string)@file_get_contents($file), true);
        if (is_array($c)) return $c;
    }
    $out = [];
    $users = fetch('users');
    $docOf = [];
    foreach (members() as $mid => $m) $docOf[(string)$mid] = $m['doc'];
    foreach (faces_all() as $id => $f) {
        $d = $f['d'] ?? null;
        $u = isset($docOf[(string)$id], $users[$docOf[(string)$id]]) && is_array($users[$docOf[(string)$id]]) ? $users[$docOf[(string)$id]] : [];
        if (is_array($d) && count($d) === 128 && face_vector_ok($d) && (!face_need_consent() || face_has_consent((string)$id, $f, $u))) {
            $out[$id] = array_map('floatval', array_values($d));
        }
    }
    $tmp = $file . '.' . bin2hex(random_bytes(4));
    if (@file_put_contents($tmp, json_encode($out), LOCK_EX) !== false) {
        @chmod($tmp, 0600);
        @rename($tmp, $file);
    }
    return $out;
}

function face_vector_ok($d): bool
{
    if (!is_array($d) || count($d) !== 128) return false;
    $sum = 0.0;
    foreach ($d as $x) {
        if ((!is_int($x) && !is_float($x)) || !is_finite((float)$x) || abs((float)$x) > 2) return false;
        $sum += (float)$x * (float)$x;
    }
    return $sum > 0.01;     // an all-zero vector is not a face
}

/** The member's own "Allow face check-in" switch in the app: true / false, or null if they never touched it. */
function face_app_consent(?array $userDoc): ?bool
{
    if (!is_array($userDoc) || !array_key_exists('faceConsent', $userDoc) || $userDoc['faceConsent'] === null) return null;
    return (bool)$userDoc['faceConsent'];
}

/**
 * Consent. The member's own switch in the app WINS once it exists (on = yes, off = no, even if staff
 * recorded consent earlier). Until the member touches the switch, consent staff recorded here counts.
 */
function face_has_consent(string $mid, ?array $faceDoc = null, ?array $userDoc = null): bool
{
    if ($userDoc === null) {
        $m = members()[$mid] ?? null;
        $userDoc = $m ? db()->getReference('users/' . $m['doc'])->getValue() : null;
    }
    $app = face_app_consent(is_array($userDoc) ? $userDoc : null);
    if ($app !== null) return $app;
    return is_array($faceDoc) && !empty($faceDoc['consent']);
}

/**
 * Live consent check for one member (reads the current values, not the 2-minute template cache).
 * If the member switched face check-in OFF in the app, their stored face template is deleted right away.
 * Returns true when the member may be checked in by face.
 */
function face_enforce_consent(string $mid): bool
{
    if (!face_need_consent()) return true;
    $faceDoc = db()->getReference('faces/' . $mid)->getValue();
    $faceDoc = is_array($faceDoc) ? $faceDoc : [];
    $m = members()[$mid] ?? null;
    $userDoc = $m ? db()->getReference('users/' . $m['doc'])->getValue() : null;
    $userDoc = is_array($userDoc) ? $userDoc : [];
    if (face_has_consent($mid, $faceDoc, $userDoc)) return true;
    if (face_app_consent($userDoc) === false && !empty($faceDoc['d'])) {
        db()->getReference('faces/' . $mid)->getChild('d')->remove();
        faces_cache_clear();
        audit('face.consent.app_off', $mid, 'member turned face check-in off in the app; template deleted');
    }
    return false;
}

/** Closest and second-closest member for a probe template. */
function face_best_match(array $probe, array $templates): array
{
    $best = ['id' => '', 'd' => 9.0];
    $second = 9.0;
    foreach ($templates as $id => $t) {
        $s = 0.0;
        for ($i = 0; $i < 128; $i++) {
            $x = $probe[$i] - $t[$i];
            $s += $x * $x;
        }
        $dist = sqrt($s);
        if ($dist < $best['d']) {
            $second = $best['d'];
            $best = ['id' => (string)$id, 'd' => $dist];
        } elseif ($dist < $second) {
            $second = $dist;
        }
    }
    return [$best['id'], $best['d'], $second];
}

/** Decide whether a probe is a confident match. Returns [memberId or '', distance, reason]. */
function face_identify(array $probe): array
{
    $t = face_templates();
    if (!$t) return ['', 0.0, 'No faces are enrolled yet.'];
    [$id, $d, $second] = face_best_match($probe, $t);
    if ($id === '' || $d > face_threshold()) return ['', $d, 'Face not recognised.'];
    if (count($t) > 1 && ($second - $d) < face_margin()) return ['', $d, 'Not sure which member this is. Please scan the QR code.'];
    return [$id, $d, ''];
}

/** Enrollment state of a member for the Face ID page. */
function face_state(?array $faceDoc, string $photoValue): string
{
    if ($photoValue === '') return 'nophoto';
    if (!is_array($faceDoc) || !face_vector_ok($faceDoc['d'] ?? null)) return 'none';
    return ((string)($faceDoc['src'] ?? '') === face_photo_hash($photoValue)) ? 'ok' : 'stale';
}
