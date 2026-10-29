<?php
declare(strict_types=1);

/**
 * Minimal Firebase Realtime Database client - no Composer, no external libraries.
 * Needs only PHP's curl and openssl extensions.
 *
 * It signs a Google OAuth2 token request with the service-account private key,
 * then talks to the Realtime Database REST API. The small API below mirrors the
 * calls the rest of the app uses:
 *
 *   $db->getReference('members/FS-2026-501')->getValue();
 *   ->set($v)  ->update([...])  ->push($v)  ->remove()  ->getChild('x')
 *   ->orderByKey()->limitToLast(300)->getValue()
 */
final class FbDatabase
{
    private array $sa;
    private string $baseUrl;
    private ?string $token = null;
    private int $tokenExp = 0;
    private $ch = null;

    public function __construct(string $serviceAccountFile, string $databaseUrl)
    {
        if (!is_file($serviceAccountFile) || !is_readable($serviceAccountFile)) {
            throw new RuntimeException('Firebase service account file not found: ' . basename($serviceAccountFile));
        }
        $sa = json_decode((string)file_get_contents($serviceAccountFile), true);
        if (!is_array($sa) || empty($sa['client_email']) || empty($sa['private_key'])) {
            throw new RuntimeException('Service account JSON is invalid (needs client_email and private_key).');
        }
        if (!extension_loaded('curl') || !extension_loaded('openssl')) {
            throw new RuntimeException('PHP extensions "curl" and "openssl" must be enabled.');
        }
        $url = rtrim(trim($databaseUrl), '/');
        // Real Firebase databases must use https. (http is allowed only for a local test server.)
        if (!preg_match('#^https://[a-z0-9.\-]+$#i', $url) && !preg_match('#^http://(localhost|127\.0\.0\.1)(:\d+)?$#i', $url)) {
            throw new RuntimeException('database_url in config.php is not a valid Realtime Database URL.');
        }
        $this->sa = $sa;
        $this->baseUrl = $url;
    }

    public function getReference(string $path = ''): FbRef
    {
        return new FbRef($this, trim($path, '/'));
    }

    /* ---------- OAuth2 access token from the service account ---------- */
    private static function b64u(string $s): string
    {
        return rtrim(strtr(base64_encode($s), '+/', '-_'), '=');
    }

    private function cacheFile(): string
    {
        return rtrim(sys_get_temp_dir(), '/\\') . DIRECTORY_SEPARATOR . 'fitsync_tok_' . substr(hash('sha256', $this->sa['client_email'] . $this->baseUrl), 0, 24) . '.json';
    }

    private function accessToken(): string
    {
        if ($this->token !== null && time() < $this->tokenExp - 60) return $this->token;

        $f = $this->cacheFile();
        if (is_file($f)) {
            $c = json_decode((string)@file_get_contents($f), true);
            if (is_array($c) && ($c['exp'] ?? 0) > time() + 120 && !empty($c['tok'])) {
                $this->token = $c['tok'];
                $this->tokenExp = (int)$c['exp'];
                return $this->token;
            }
        }

        $now = time();
        $tokenUri = $this->sa['token_uri'] ?? 'https://oauth2.googleapis.com/token';
        $head = self::b64u(json_encode(['alg' => 'RS256', 'typ' => 'JWT']));
        $claim = self::b64u(json_encode([
            'iss' => $this->sa['client_email'],
            'scope' => 'https://www.googleapis.com/auth/firebase.database https://www.googleapis.com/auth/userinfo.email',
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

        // Cache the short-lived token (owner-only file) so each page doesn't re-authorize.
        $tmp = $f . '.' . bin2hex(random_bytes(4));
        if (@file_put_contents($tmp, json_encode(['tok' => $this->token, 'exp' => $this->tokenExp])) !== false) {
            @chmod($tmp, 0600);
            @rename($tmp, $f);
        }
        return $this->token;
    }

    /* ---------- REST call ---------- */
    /** @return mixed decoded JSON (null when the node is empty) */
    public function request(string $method, string $path, array $query = [], $body = null, bool $retried = false)
    {
        $segments = $path === '' ? [] : array_map('rawurlencode', explode('/', $path));
        $url = $this->baseUrl . '/' . implode('/', $segments) . '.json';
        $query['access_token'] = $this->accessToken();
        $url .= '?' . http_build_query($query, '', '&', PHP_QUERY_RFC3986);

        if ($this->ch === null) $this->ch = curl_init();
        $ch = $this->ch;
        curl_reset($ch);   // clean options each call; the connection is still reused
        $opts = [
            CURLOPT_URL => $url,
            CURLOPT_CUSTOMREQUEST => $method,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_TIMEOUT => 20,
            CURLOPT_CONNECTTIMEOUT => 10,
            CURLOPT_SSL_VERIFYPEER => true,
            CURLOPT_SSL_VERIFYHOST => 2,
            CURLOPT_FOLLOWLOCATION => false,
            CURLOPT_HTTPHEADER => ['Content-Type: application/json', 'Accept: application/json'],
        ];
        if ($body !== null) {
            $opts[CURLOPT_POSTFIELDS] = json_encode($body, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
        }
        curl_setopt_array($ch, $opts);
        $raw = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        if ($raw === false) {
            throw new RuntimeException('Could not reach Firebase: ' . curl_error($ch));
        }
        if (($code === 401 || $code === 403) && !$retried) {
            // cached token was rejected (expired/revoked): drop it, fetch a fresh one, retry once
            @unlink($this->cacheFile());
            $this->token = null;
            return $this->request($method, $path, $query, $body, true);
        }
        if ($code < 200 || $code >= 300) {
            $res = json_decode((string)$raw, true);
            $msg = is_array($res) && isset($res['error']) ? (string)$res['error'] : 'HTTP ' . $code;
            throw new RuntimeException('Firebase database error on "' . $path . '": ' . $msg);
        }
        return json_decode((string)$raw, true);
    }
}

final class FbRef
{
    private FbDatabase $db;
    private string $path;
    private array $q = [];

    public function __construct(FbDatabase $db, string $path)
    {
        $this->db = $db;
        $this->path = $path;
    }

    public function getChild(string $child): FbRef
    {
        return new FbRef($this->db, trim($this->path . '/' . trim($child, '/'), '/'));
    }

    public function orderByKey(): FbRef
    {
        $c = clone $this;
        $c->q['orderBy'] = '"$key"';
        return $c;
    }

    public function limitToLast(int $n): FbRef
    {
        $c = clone $this;
        $c->q['limitToLast'] = (string)max(1, $n);
        return $c;
    }

    public function getValue()
    {
        $v = $this->db->request('GET', $this->path, $this->q);
        // Firebase returns filtered objects unordered; push IDs sort chronologically, so sort by key.
        if (is_array($v) && isset($this->q['orderBy'])) ksort($v, SORT_STRING);
        return $v;
    }

    public function set($value): FbRef
    {
        // PUT null would be rejected; treat as removal
        if ($value === null) return $this->remove();
        $this->db->request('PUT', $this->path, [], $value);
        return $this;
    }

    public function update(array $values): FbRef
    {
        $this->db->request('PATCH', $this->path, [], $values);
        return $this;
    }

    public function push($value = null): FbRef
    {
        $res = $this->db->request('POST', $this->path, [], $value ?? new stdClass());
        return new FbRef($this->db, trim($this->path . '/' . ($res['name'] ?? ''), '/'));
    }

    public function remove(): FbRef
    {
        $this->db->request('DELETE', $this->path);
        return $this;
    }

    public function getKey(): string
    {
        $p = explode('/', $this->path);
        return (string)end($p);
    }
}
