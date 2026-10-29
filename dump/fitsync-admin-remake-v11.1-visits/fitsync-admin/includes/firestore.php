<?php
declare(strict_types=1);

/**
 * Minimal Cloud Firestore client - no Composer, no external libraries.
 * Needs only PHP's curl and openssl extensions.
 *
 * It exposes the SAME small API as the Realtime Database client in firebase.php, so the
 * rest of the app does not change:
 *
 *   $db->getReference('members/FS-2026-501')->getValue();
 *   ->set($v)  ->update([...])  ->push($v)  ->remove()  ->getChild('x')
 *   ->orderByKey()->limitToLast(300)->getValue()
 *
 * How the old "paths" map onto Firestore:
 *   members                 -> collection
 *   members/FS-2026-501     -> document
 *   members/FS-2026-501/exp -> one field inside that document
 *   settings/gym/open       -> the "open" field of the document settings/gym
 *   notifications/FS-...    -> the sub-collection notifications/FS-.../items
 *
 * push() creates documents whose IDs sort by time (like Realtime Database push IDs),
 * so "latest N" queries keep working.
 */
final class FsDatabase
{
    private array $sa;
    private string $project;
    private string $root;
    private string $endpoint;
    private ?string $token = null;
    private int $tokenExp = 0;
    private $ch = null;
    private ?string $queryError = null;

    public function __construct(string $serviceAccountFile, string $databaseId = '(default)', string $endpoint = 'https://firestore.googleapis.com')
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
        $endpoint = rtrim(trim($endpoint), '/');
        if (!preg_match('#^https://[a-z0-9.\-]+$#i', $endpoint) && !preg_match('#^http://(localhost|127\.0\.0\.1)(:\d+)?$#i', $endpoint)) {
            throw new RuntimeException('Invalid Firestore endpoint.');
        }
        if (!preg_match('#^(\(default\)|[a-z][a-z0-9\-]{2,62})$#', $databaseId)) {
            throw new RuntimeException('firestore_database in config.php is not a valid database ID (use "(default)" unless you created a named database).');
        }
        $this->sa = $sa;
        $this->project = (string)$sa['project_id'];
        $this->endpoint = $endpoint;
        $this->root = $endpoint . '/v1/projects/' . rawurlencode($this->project) . '/databases/' . $databaseId . '/documents';
    }

    /** Message of the last query that had to fall back to a plain read (null if none). */
    public function queryError(): ?string
    {
        return $this->queryError;
    }

    public function getReference(string $path = ''): FsRef
    {
        return new FsRef($this, trim($path, '/'));
    }

    /* ---------- OAuth2 access token from the service account ---------- */
    private static function b64u(string $s): string
    {
        return rtrim(strtr(base64_encode($s), '+/', '-_'), '=');
    }

    private function cacheFile(): string
    {
        return rtrim(sys_get_temp_dir(), '/\\') . DIRECTORY_SEPARATOR . 'fitsync_fs_tok_' . substr(hash('sha256', $this->sa['client_email'] . '|' . $this->project . '|' . $this->endpoint), 0, 24) . '.json';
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
            'scope' => 'https://www.googleapis.com/auth/datastore',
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

    /* ---------- REST call ---------- */
    /**
     * @param int[] $okCodes extra HTTP codes that are not errors (the call then returns null)
     * @return mixed decoded JSON
     */
    private function call(string $method, string $url, $body = null, array $okCodes = [], bool $retried = false)
    {
        if ($this->ch === null) $this->ch = curl_init();
        $ch = $this->ch;
        curl_reset($ch);
        $opts = [
            CURLOPT_URL => $url,
            CURLOPT_CUSTOMREQUEST => $method,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_TIMEOUT => 20,
            CURLOPT_CONNECTTIMEOUT => 10,
            CURLOPT_SSL_VERIFYPEER => true,
            CURLOPT_SSL_VERIFYHOST => 2,
            CURLOPT_FOLLOWLOCATION => false,
            CURLOPT_HTTPHEADER => [
                'Authorization: Bearer ' . $this->accessToken(),
                'Content-Type: application/json',
                'Accept: application/json',
            ],
        ];
        if ($body !== null) {
            $json = json_encode($body, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
            if ($json === false) throw new RuntimeException('Could not encode data for Firestore.');
            $opts[CURLOPT_POSTFIELDS] = $json;
        }
        curl_setopt_array($ch, $opts);
        $raw = curl_exec($ch);
        $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        if ($raw === false) {
            throw new RuntimeException('Could not reach Firebase: ' . curl_error($ch));
        }
        if (($code === 401 || $code === 403) && !$retried) {
            @unlink($this->cacheFile());
            $this->token = null;
            return $this->call($method, $url, $body, $okCodes, true);
        }
        $res = json_decode((string)$raw, true);
        if (in_array($code, $okCodes, true)) return null;
        if ($code < 200 || $code >= 300) {
            // Errors come back as {"error":{...}}, but query calls wrap them in a list: [{"error":{...}}]
            $err = null;
            if (is_array($res)) {
                if (isset($res['error']) && is_array($res['error'])) $err = $res['error'];
                elseif (isset($res[0]['error']) && is_array($res[0]['error'])) $err = $res[0]['error'];
            }
            $msg = $err !== null && isset($err['message']) ? (string)$err['message'] : 'HTTP ' . $code . ': ' . substr(trim((string)$raw), 0, 400);
            $status = $err !== null ? (string)($err['status'] ?? '') : '';
            $hint = '';
            if ($status === 'PERMISSION_DENIED' || stripos($msg, 'has not been used') !== false || stripos($msg, 'is disabled') !== false) {
                $hint = ' (Is Cloud Firestore created for this project? Firebase console > Build > Firestore Database > Create database. '
                    . 'The service account also needs access; the default firebase-adminsdk account has it.)';
            } elseif ($status === 'FAILED_PRECONDITION' || stripos($msg, 'index') !== false) {
                $hint = ' (This query needs an index. Open the link in the message to create it, or ask for help.)';
            } elseif ($code === 404 || $status === 'NOT_FOUND') {
                $hint = ' (The Firestore database was not found. Create it in Firebase console > Build > Firestore Database, '
                    . 'or check firestore_database in config.php.)';
            }
            throw new RuntimeException('Firestore error: ' . $msg . $hint);
        }
        return $res;
    }

    /* ---------- path handling ---------- */
    private static function enc(string $path): string
    {
        return implode('/', array_map('rawurlencode', explode('/', $path)));
    }

    private static function fieldPath(array $segs): string
    {
        $o = [];
        foreach ($segs as $s) {
            $o[] = preg_match('/^[A-Za-z_][A-Za-z0-9_]*$/', $s) ? $s : '`' . str_replace(['\\', '`'], ['\\\\', '\\`'], $s) . '`';
        }
        return implode('.', $o);
    }

    /** @return array{kind:string, coll:string, doc:string, field:?array} */
    private function resolve(string $path): array
    {
        $s = $path === '' ? [] : explode('/', $path);
        if (!$s) throw new RuntimeException('A Firestore path is required.');
        foreach ($s as $x) {
            if ($x === '' || $x === '.' || $x === '..' || (strlen($x) > 4 && substr($x, 0, 2) === '__' && substr($x, -2) === '__')) {
                throw new RuntimeException('Invalid Firestore path: ' . $path);
            }
        }
        // a member's inbox is a sub-collection
        if ($s[0] === 'notifications' && count($s) === 2) $s[] = 'items';
        $n = count($s);
        $generic = ($s[0] === 'notifications');   // strict collection/doc/collection/doc alternation

        if ($generic) {
            if ($n % 2 === 1) return ['kind' => 'collection', 'coll' => implode('/', $s), 'doc' => '', 'field' => null];
            return ['kind' => 'doc', 'coll' => implode('/', array_slice($s, 0, $n - 1)), 'doc' => implode('/', $s), 'field' => null];
        }
        if ($n === 1) return ['kind' => 'collection', 'coll' => $s[0], 'doc' => '', 'field' => null];
        $doc = $s[0] . '/' . $s[1];
        if ($n === 2) return ['kind' => 'doc', 'coll' => $s[0], 'doc' => $doc, 'field' => null];
        return ['kind' => 'field', 'coll' => $s[0], 'doc' => $doc, 'field' => array_slice($s, 2)];
    }

    /* ---------- value conversion (PHP <-> Firestore typed JSON) ---------- */
    private static function encValue($v): array
    {
        if ($v === null) return ['nullValue' => null];
        if (is_bool($v)) return ['booleanValue' => $v];
        if (is_int($v)) return ['integerValue' => (string)$v];
        if (is_float($v)) return ['doubleValue' => $v];
        if (is_string($v)) return ['stringValue' => $v];
        if ($v instanceof stdClass) $v = (array)$v;
        if (is_array($v)) {
            if ($v === []) return ['mapValue' => ['fields' => new stdClass()]];
            if (array_is_list($v)) return ['arrayValue' => ['values' => array_map([self::class, 'encValue'], $v)]];
            return ['mapValue' => ['fields' => self::encFields($v)]];
        }
        return ['stringValue' => (string)$v];
    }

    /** @return array|stdClass */
    private static function encFields(array $a)
    {
        if (!$a) return new stdClass();
        $o = [];
        foreach ($a as $k => $v) $o[(string)$k] = self::encValue($v);
        return $o;
    }

    private static function decValue(array $v)
    {
        if (array_key_exists('stringValue', $v)) return (string)$v['stringValue'];
        if (array_key_exists('integerValue', $v)) return (int)$v['integerValue'];
        if (array_key_exists('doubleValue', $v)) return is_string($v['doubleValue']) ? (float)$v['doubleValue'] : $v['doubleValue'];
        if (array_key_exists('booleanValue', $v)) return (bool)$v['booleanValue'];
        if (array_key_exists('nullValue', $v)) return null;
        if (array_key_exists('timestampValue', $v)) return (string)$v['timestampValue'];
        if (array_key_exists('mapValue', $v)) return self::decFields($v['mapValue']['fields'] ?? []);
        if (array_key_exists('arrayValue', $v)) return array_map([self::class, 'decValue'], $v['arrayValue']['values'] ?? []);
        if (array_key_exists('referenceValue', $v)) return (string)$v['referenceValue'];
        if (array_key_exists('geoPointValue', $v)) return $v['geoPointValue'];
        return null;
    }

    private static function decFields(array $f): array
    {
        $o = [];
        foreach ($f as $k => $v) $o[$k] = is_array($v) ? self::decValue($v) : null;
        return $o;
    }

    private static function lastSegment(string $name): string
    {
        $p = strrpos($name, '/');
        return $p === false ? $name : substr($name, $p + 1);
    }

    /* ---------- operations used by FsRef ---------- */
    private static int $lastId = 0;

    /** Time-sortable document ID (fixed width, so lexical order = creation order). */
    private static function newId(): string
    {
        $t = (int)(microtime(true) * 1000000);
        if ($t <= self::$lastId) $t = self::$lastId + 1;
        self::$lastId = $t;
        return sprintf('%016x', $t) . bin2hex(random_bytes(4));
    }

    private function listCollection(string $coll, ?int $limitLast): array
    {
        $out = [];
        if ($limitLast !== null) {
            // Newest N: document IDs are time-sortable, so read the collection and keep the last N.
            // (A server-side "order by id, descending, limit N" query is faster for huge collections,
            // but plain reads are the most dependable and fine for a gym front desk.)
            $all = $this->listCollection($coll, null);
            krsort($all, SORT_STRING);
            return array_slice($all, 0, $limitLast, true);
        }
        $token = '';
        do {
            $url = $this->root . '/' . self::enc($coll) . '?pageSize=300' . ($token !== '' ? '&pageToken=' . rawurlencode($token) : '');
            $res = $this->call('GET', $url, null, [404]);
            foreach ((array)($res['documents'] ?? []) as $d) {
                $out[self::lastSegment((string)$d['name'])] = self::decFields($d['fields'] ?? []);
            }
            $token = (string)($res['nextPageToken'] ?? '');
        } while ($token !== '');
        return $out;
    }

    private function getDoc(string $doc): ?array
    {
        $res = $this->call('GET', $this->root . '/' . self::enc($doc), null, [404]);
        return is_array($res) ? self::decFields($res['fields'] ?? []) : null;
    }

    private function patch(string $doc, array $fields, ?array $maskPaths): void
    {
        $url = $this->root . '/' . self::enc($doc);
        if ($maskPaths !== null) {
            $q = [];
            foreach ($maskPaths as $p) $q[] = 'updateMask.fieldPaths=' . rawurlencode($p);
            if ($q) $url .= '?' . implode('&', $q);
        }
        $this->call('PATCH', $url, ['fields' => $fields ?: new stdClass()]);
    }

    public function get(string $path, ?int $limitLast = null, bool $byKey = false)
    {
        $r = $this->resolve($path);
        if ($r['kind'] === 'collection') {
            $rows = $this->listCollection($r['coll'], $limitLast);
            if ($limitLast !== null || $byKey) ksort($rows, SORT_STRING);
            return $rows ?: null;
        }
        $d = $this->getDoc($r['doc']);
        if ($d === null || $r['kind'] === 'doc') return $d;
        $cur = $d;
        foreach ($r['field'] as $seg) {
            if (!is_array($cur) || !array_key_exists($seg, $cur)) return null;
            $cur = $cur[$seg];
        }
        return $cur;
    }

    public function set(string $path, $value): void
    {
        $r = $this->resolve($path);
        if ($value === null) { $this->remove($path); return; }
        if ($r['kind'] === 'collection') throw new RuntimeException('Cannot overwrite a whole collection: ' . $path);
        if ($r['kind'] === 'doc') {
            if (!is_array($value)) throw new RuntimeException('A document must be set to an array: ' . $path);
            $this->patch($r['doc'], self::encFields($value), null);   // no mask = replace the document
            return;
        }
        // one field: wrap the value in the nesting that leads to it, mask only that field
        $segs = $r['field'];
        $node = self::encValue($value);
        for ($i = count($segs) - 1; $i >= 1; $i--) {
            $node = ['mapValue' => ['fields' => [$segs[$i] => $node]]];
        }
        $this->patch($r['doc'], [$segs[0] => $node], [self::fieldPath($segs)]);
    }

    public function update(string $path, array $values): void
    {
        $r = $this->resolve($path);
        if ($r['kind'] !== 'doc') throw new RuntimeException('update() needs a document path: ' . $path);
        if (!$values) return;
        $mask = [];
        foreach (array_keys($values) as $k) $mask[] = self::fieldPath([(string)$k]);
        $this->patch($r['doc'], self::encFields($values), $mask);
    }

    /** @return string path of the new child */
    public function push(string $path, $value): string
    {
        $r = $this->resolve($path);
        if ($r['kind'] !== 'collection') throw new RuntimeException('push() needs a collection path: ' . $path);
        if (!is_array($value)) $value = ['value' => $value];
        $id = self::newId();
        $this->call('POST', $this->root . '/' . self::enc($r['coll']) . '?documentId=' . rawurlencode($id), ['fields' => self::encFields($value)]);
        return $r['coll'] . '/' . $id;
    }

    public function remove(string $path): void
    {
        $r = $this->resolve($path);
        if ($r['kind'] === 'doc') {
            $this->call('DELETE', $this->root . '/' . self::enc($r['doc']), null, [404]);
        } elseif ($r['kind'] === 'collection') {
            foreach (array_keys($this->listCollection($r['coll'], null)) as $id) {
                $this->call('DELETE', $this->root . '/' . self::enc($r['coll'] . '/' . $id), null, [404]);
            }
        } else {
            $this->patch($r['doc'], [], [self::fieldPath($r['field'])]);   // mask without a value = delete that field
        }
    }

    /* ---------- visit slots: one-field query + transactions ---------- */

    /** Documents of a collection whose field equals a value (one equality filter needs no index). */
    public function queryEqual(string $coll, string $field, $value): array
    {
        $body = ['structuredQuery' => [
            'from' => [['collectionId' => $coll]],
            'where' => ['fieldFilter' => [
                'field' => ['fieldPath' => self::fieldPath([$field])],
                'op' => 'EQUAL',
                'value' => self::encValue($value),
            ]],
        ]];
        $res = $this->call('POST', $this->root . ':runQuery', $body);
        $out = [];
        foreach ((array)$res as $row) {
            if (is_array($row) && isset($row['document']['name'])) {
                $out[self::lastSegment((string)$row['document']['name'])] = self::decFields($row['document']['fields'] ?? []);
            }
        }
        return $out;
    }

    /**
     * Documents whose field lies between $lo and $hi (both inclusive). A range on ONE field is served by
     * Firestore's automatic single-field index, so no composite index is needed. Used by the visit reports
     * to read only the days in a period (visits.date) and only the check-ins in a period (checkins.in).
     */
    public function queryRange(string $coll, string $field, $lo, $hi): array
    {
        $path = ['fieldPath' => self::fieldPath([$field])];
        return $this->runWhere($coll, ['compositeFilter' => ['op' => 'AND', 'filters' => [
            ['fieldFilter' => ['field' => $path, 'op' => 'GREATER_THAN_OR_EQUAL', 'value' => self::encValue($lo)]],
            ['fieldFilter' => ['field' => $path, 'op' => 'LESS_THAN_OR_EQUAL', 'value' => self::encValue($hi)]],
        ]]]);
    }

    /** Documents whose field equals one of $values (Firestore allows up to 30 values per IN filter). */
    public function queryIn(string $coll, string $field, array $values): array
    {
        $values = array_values(array_unique($values));
        $out = [];
        foreach (array_chunk($values, 30) as $chunk) {
            $out += $this->runWhere($coll, ['fieldFilter' => [
                'field' => ['fieldPath' => self::fieldPath([$field])],
                'op' => 'IN',
                'value' => ['arrayValue' => ['values' => array_map([self::class, 'encValue'], $chunk)]],
            ]]);
        }
        return $out;
    }

    /** One structured query with a where clause; [docId => fields]. */
    private function runWhere(string $coll, array $where): array
    {
        $body = ['structuredQuery' => ['from' => [['collectionId' => $coll]], 'where' => $where]];
        $res = $this->call('POST', $this->root . ':runQuery', $body);
        $out = [];
        foreach ((array)$res as $row) {
            if (is_array($row) && isset($row['document']['name'])) {
                $out[self::lastSegment((string)$row['document']['name'])] = self::decFields($row['document']['fields'] ?? []);
            }
        }
        return $out;
    }

    /**
     * Read-then-write in ONE Firestore transaction, retried when someone else (e.g. the Android app)
     * changed the same documents first. Used so the desk and the app can never both take the last place in a slot.
     *
     * $fn receives $read(string $docPath): ?array and returns
     *   ['result' => mixed, 'writes' => [['path' => 'visits/x', 'fields' => [...], 'mask' => ['a','b']?], ...]]
     * A write without 'mask' replaces the whole document; with 'mask' only those top-level fields change.
     * Returns 'result'.
     */
    public function transact(callable $fn, int $attempts = 5)
    {
        for ($try = 1; $try <= $attempts; $try++) {
            $begin = $this->call('POST', $this->root . ':beginTransaction', ['options' => ['readWrite' => new stdClass()]]);
            $tx = (string)($begin['transaction'] ?? '');
            if ($tx === '') throw new RuntimeException('Firestore did not start a transaction.');

            $read = function (string $path) use ($tx): ?array {
                $r = $this->resolve($path);
                if ($r['kind'] !== 'doc') throw new RuntimeException('A transaction read needs a document path: ' . $path);
                $res = $this->call('GET', $this->root . '/' . self::enc($r['doc']) . '?transaction=' . rawurlencode($tx), null, [404]);
                return is_array($res) ? self::decFields($res['fields'] ?? []) : null;
            };
            $out = (array)$fn($read);

            $writes = [];
            foreach ((array)($out['writes'] ?? []) as $w) {
                $r = $this->resolve((string)$w['path']);
                if ($r['kind'] !== 'doc') throw new RuntimeException('A transaction write needs a document path: ' . $w['path']);
                $one = ['update' => ['name' => $this->docName($r['doc']), 'fields' => self::encFields((array)$w['fields'])]];
                if (isset($w['mask'])) {
                    $one['updateMask'] = ['fieldPaths' => array_map(fn($k) => self::fieldPath([(string)$k]), (array)$w['mask'])];
                }
                $writes[] = $one;
            }
            if (!$writes) {
                $this->call('POST', $this->root . ':rollback', ['transaction' => $tx]);
                return $out['result'] ?? null;
            }
            // 409 = ABORTED: another writer touched the same documents. Start over with fresh reads.
            $done = $this->call('POST', $this->root . ':commit', ['writes' => $writes, 'transaction' => $tx], [409]);
            if ($done !== null) return $out['result'] ?? null;
        }
        throw new RuntimeException('That slot is busy right now. Please try again.');
    }

    /** "visits/abc" -> "projects/p/databases/(default)/documents/visits/abc" (resource name used in commits). */
    private function docName(string $doc): string
    {
        return substr($this->root, strpos($this->root, '/v1/') + 4) . '/' . $doc;
    }

    /** Used by the migration script: write a whole document under a known ID. */
    public function putDoc(string $collection, string $id, array $data): void
    {
        $this->patch($collection . '/' . $id, self::encFields($data), null);
    }
}

final class FsRef
{
    private FsDatabase $db;
    private string $path;
    private bool $byKey = false;
    private ?int $limit = null;

    public function __construct(FsDatabase $db, string $path)
    {
        $this->db = $db;
        $this->path = $path;
    }

    public function getChild(string $child): FsRef
    {
        return new FsRef($this->db, trim($this->path . '/' . trim($child, '/'), '/'));
    }

    public function orderByKey(): FsRef
    {
        $c = clone $this;
        $c->byKey = true;
        return $c;
    }

    public function limitToLast(int $n): FsRef
    {
        $c = clone $this;
        $c->limit = max(1, $n);
        return $c;
    }

    public function getValue()
    {
        return $this->db->get($this->path, $this->limit, $this->byKey);
    }

    public function set($value): FsRef
    {
        $this->db->set($this->path, $value);
        return $this;
    }

    public function update(array $values): FsRef
    {
        $this->db->update($this->path, $values);
        return $this;
    }

    public function push($value = null): FsRef
    {
        return new FsRef($this->db, $this->db->push($this->path, $value ?? []));
    }

    public function remove(): FsRef
    {
        $this->db->remove($this->path);
        return $this;
    }

    public function getKey(): string
    {
        $p = explode('/', $this->path);
        return (string)end($p);
    }
}
