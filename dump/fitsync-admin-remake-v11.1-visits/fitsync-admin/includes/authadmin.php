<?php
declare(strict_types=1);

/**
 * Firebase Authentication admin client - lists, reads, updates and deletes the accounts
 * that people create in the Android app. No Composer / SDK needed (curl + openssl only).
 *
 * It uses the SAME service-account file as the rest of the site (config.php 'service_account'),
 * so it always talks to the same Firebase project as the app (fitsync-0067).
 *
 * Requirements in Google Cloud / Firebase for that project:
 *   - "Identity Toolkit API" is enabled (it is by default when Authentication is on)
 *   - the service account has the "Firebase Authentication Admin" (or Firebase Admin SDK Administrator) role
 */
final class FbAuthAdmin
{
    private array $sa;
    private string $project;
    private ?string $token = null;
    private int $tokenExp = 0;

    public function __construct(string $serviceAccountFile)
    {
        if (!is_file($serviceAccountFile) || !is_readable($serviceAccountFile)) {
            throw new RuntimeException('Firebase service account file not found: ' . basename($serviceAccountFile));
        }
        $sa = json_decode((string)file_get_contents($serviceAccountFile), true);
        if (!is_array($sa) || empty($sa['client_email']) || empty($sa['private_key']) || empty($sa['project_id'])) {
            throw new RuntimeException('Service account JSON is invalid (needs project_id, client_email and private_key).');
        }
        if (!extension_loaded('curl') || !extension_loaded('openssl')) {
            throw new RuntimeException('PHP extensions "curl" and "openssl" must be enabled.');
        }
        $this->sa = $sa;
        $this->project = (string)$sa['project_id'];
    }

    /* ---------- OAuth2 access token from the service account ---------- */
    private static function b64u(string $s): string
    {
        return rtrim(strtr(base64_encode($s), '+/', '-_'), '=');
    }

    private function cacheFile(): string
    {
        return rtrim(sys_get_temp_dir(), '/\\') . DIRECTORY_SEPARATOR . 'fitsync_auth_tok_'
            . substr(hash('sha256', $this->sa['client_email'] . '|' . $this->project), 0, 24) . '.json';
    }

    private function accessToken(bool $fresh = false): string
    {
        if (!$fresh && $this->token !== null && time() < $this->tokenExp - 60) return $this->token;

        $f = $this->cacheFile();
        if (!$fresh && is_file($f)) {
            $c = json_decode((string)@file_get_contents($f), true);
            if (is_array($c) && ($c['exp'] ?? 0) > time() + 120 && !empty($c['tok'])) {
                $this->token = (string)$c['tok'];
                $this->tokenExp = (int)$c['exp'];
                return $this->token;
            }
        }

        $now = time();
        $tokenUri = $this->sa['token_uri'] ?? 'https://oauth2.googleapis.com/token';
        $head = self::b64u(json_encode(['alg' => 'RS256', 'typ' => 'JWT']));
        $claim = self::b64u(json_encode([
            'iss' => $this->sa['client_email'],
            'scope' => 'https://www.googleapis.com/auth/identitytoolkit https://www.googleapis.com/auth/cloud-platform',
            'aud' => $tokenUri,
            'iat' => $now,
            'exp' => $now + 3600,
        ]));
        $sig = '';
        $key = openssl_pkey_get_private($this->sa['private_key']);
        if ($key === false || !openssl_sign("$head.$claim", $sig, $key, OPENSSL_ALGO_SHA256)) {
            throw new RuntimeException('Could not sign the Firebase token. Check the private_key in the service account JSON.');
        }
        $jwt = "$head.$claim." . self::b64u($sig);

        $ch = curl_init($tokenUri);
        curl_setopt_array($ch, [
            CURLOPT_POST => true,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_POSTFIELDS => http_build_query(['grant_type' => 'urn:ietf:params:oauth:grant-type:jwt-bearer', 'assertion' => $jwt]),
            CURLOPT_TIMEOUT => 15,
            CURLOPT_SSL_VERIFYPEER => true,
            CURLOPT_SSL_VERIFYHOST => 2,
        ]);
        $body = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $err = curl_error($ch);
        curl_close($ch);

        $res = json_decode((string)$body, true);
        if ($code !== 200 || empty($res['access_token'])) {
            $why = $err ?: (is_array($res) ? ($res['error_description'] ?? $res['error'] ?? 'unknown') : 'no response');
            throw new RuntimeException('Firebase authorization failed (' . $code . '): ' . $why
                . '. Check your service account file, and that this computer\'s clock and time zone are correct.');
        }
        $this->token = (string)$res['access_token'];
        $this->tokenExp = $now + (int)($res['expires_in'] ?? 3600);

        $tmp = $f . '.' . bin2hex(random_bytes(4));
        if (@file_put_contents($tmp, json_encode(['tok' => $this->token, 'exp' => $this->tokenExp])) !== false) {
            @chmod($tmp, 0600);
            @rename($tmp, $f);
        }
        return $this->token;
    }

    /* ---------- REST call to the Identity Toolkit admin API ---------- */
    private function call(string $method, string $path, array $query = [], ?array $body = null, bool $retried = false): array
    {
        $url = 'https://identitytoolkit.googleapis.com/v1/projects/' . rawurlencode($this->project) . $path;
        if ($query) $url .= '?' . http_build_query($query);

        $ch = curl_init($url);
        $opts = [
            CURLOPT_CUSTOMREQUEST => $method,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_TIMEOUT => 20,
            CURLOPT_SSL_VERIFYPEER => true,
            CURLOPT_SSL_VERIFYHOST => 2,
            CURLOPT_HTTPHEADER => ['Authorization: Bearer ' . $this->accessToken($retried), 'Content-Type: application/json'],
        ];
        if ($body !== null) $opts[CURLOPT_POSTFIELDS] = json_encode($body === [] ? new stdClass() : $body);
        curl_setopt_array($ch, $opts);
        $raw = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        $err = curl_error($ch);
        curl_close($ch);

        if ($raw === false) {
            throw new RuntimeException('Could not reach Firebase: ' . $err);
        }
        if ($code === 401 && !$retried) {          // cached token went stale: get a fresh one and retry once
            @unlink($this->cacheFile());
            $this->token = null;
            return $this->call($method, $path, $query, $body, true);
        }
        $res = json_decode((string)$raw, true);
        if ($code >= 400) {
            throw new RuntimeException(self::explain(is_array($res) ? $res : [], $code));
        }
        return is_array($res) ? $res : [];
    }

    private static function explain(array $res, int $code): string
    {
        $msg = (string)($res['error']['message'] ?? '');
        $key = strtoupper(trim(explode(':', $msg)[0]));
        switch ($key) {
            case 'EMAIL_EXISTS':        return 'That email is already used by another account.';
            case 'INVALID_EMAIL':       return 'That email address is not valid.';
            case 'WEAK_PASSWORD':       return 'The password is too weak. Use at least 6 characters.';
            case 'USER_NOT_FOUND':      return 'That account no longer exists.';
            case 'INVALID_LOCAL_ID':    return 'That account ID is not valid.';
        }
        if ($code === 403 || $code === 401 || stripos($msg, 'PERMISSION') !== false || stripos($msg, 'SERVICE_DISABLED') !== false) {
            return 'Firebase refused the request (' . $code . '). In Google Cloud Console for the app\'s project, make sure the '
                . '"Identity Toolkit API" is enabled and that the service account has the "Firebase Authentication Admin" role.';
        }
        return 'Firebase error (' . $code . ')' . ($msg !== '' ? ': ' . $msg : '.');
    }

    /** Raw Firebase user -> small array this site uses. */
    private static function shape(array $u): array
    {
        $prov = [];
        foreach ((array)($u['providerUserInfo'] ?? []) as $p) {
            if (!empty($p['providerId'])) $prov[] = (string)$p['providerId'];
        }
        return [
            'uid'      => (string)($u['localId'] ?? ''),
            'email'    => (string)($u['email'] ?? ''),
            'name'     => (string)($u['displayName'] ?? ''),
            'verified' => !empty($u['emailVerified']),
            'disabled' => !empty($u['disabled']),
            'created'  => !empty($u['createdAt']) ? intdiv((int)$u['createdAt'], 1000) : 0,
            'last'     => !empty($u['lastLoginAt']) ? intdiv((int)$u['lastLoginAt'], 1000) : 0,
            'providers' => $prov,
        ];
    }

    /** Every account in the project (newest pages first-come; capped so a huge project can't hang the page). */
    public function listUsers(int $cap = 3000): array
    {
        $out = [];
        $token = '';
        do {
            $q = ['maxResults' => 500];
            if ($token !== '') $q['nextPageToken'] = $token;
            $res = $this->call('GET', '/accounts:batchGet', $q);
            foreach ((array)($res['users'] ?? []) as $u) {
                if (is_array($u) && !empty($u['localId'])) $out[] = self::shape($u);
            }
            $token = (string)($res['nextPageToken'] ?? '');
        } while ($token !== '' && count($out) < $cap);
        return $out;
    }

    public function getUser(string $uid): ?array
    {
        $res = $this->call('POST', '/accounts:lookup', [], ['localId' => [$uid]]);
        $u = $res['users'][0] ?? null;
        return is_array($u) ? self::shape($u) : null;
    }

    public function getUserByEmail(string $email): ?array
    {
        $res = $this->call('POST', '/accounts:lookup', [], ['email' => [strtolower($email)]]);
        $u = $res['users'][0] ?? null;
        return is_array($u) ? self::shape($u) : null;
    }

    /** $fields: any of email, password, displayName, emailVerified (bool), disableUser (bool). */
    public function updateUser(string $uid, array $fields): void
    {
        $this->call('POST', '/accounts:update', [], ['localId' => $uid] + $fields);
    }

    public function deleteUser(string $uid): void
    {
        $this->call('POST', '/accounts:delete', [], ['localId' => $uid]);
    }
}

/** UIDs created by Firebase are short letters/digits; this blocks anything odd before it reaches Firebase. */
function valid_uid(string $uid): bool
{
    return (bool)preg_match('/^[A-Za-z0-9_\-:.]{1,128}$/', $uid);
}

function auth_admin(): FbAuthAdmin
{
    static $a = null;
    if ($a === null) $a = new FbAuthAdmin((string)cfg('service_account'));
    return $a;
}
