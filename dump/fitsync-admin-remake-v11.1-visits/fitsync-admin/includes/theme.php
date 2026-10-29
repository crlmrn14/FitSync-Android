<?php
declare(strict_types=1);

/**
 * Appearance / site theme.
 *
 * The admin edits themes on appearance.php. The theme that is "applied" is stored in the database
 * (settings/theme) and is turned into CSS here, so every page of the admin site picks it up.
 *
 *   settings/theme
 *     applied   the live theme (what everyone who signs in sees)
 *     lib       the custom themes the admin created (key => theme)
 *     hidden    comma-separated keys of built-in themes the admin removed from the list
 *
 * Background pictures are saved as files in assets/theme/ (never inside the database document).
 * A picture is referenced as "u:<16 hex>.jpg"; a built-in picture as one of the GALLERY keys.
 *
 * The CSS here mirrors the live preview on the Appearance page, token for token.
 */

const THEME_BUILTIN_KEYS = ['fitsync', 'halloween', 'christmas', 'newyear'];

const THEME_GALLERY = [
    'mat'   => 'radial-gradient(#0000004d 1.2px,transparent 1.8px) 0 0/9px 9px,#2c2e32',
    'plate' => 'repeating-linear-gradient(45deg,#ffffff14 0 2px,transparent 2px 9px),repeating-linear-gradient(-45deg,#ffffff14 0 2px,transparent 2px 9px),#3b4148',
    'dusk'  => 'linear-gradient(#1b1030,#4a1d5e 60%,#c2483a)',
    'steel' => 'linear-gradient(160deg,#0e1a26,#1f3a52 60%,#5b7f9b)',
    'chalk' => 'radial-gradient(circle at 20% 30%,#ffffff26 0 4%,transparent 9%),radial-gradient(circle at 75% 60%,#ffffff1f 0 6%,transparent 12%),#202226',
];

function theme_base(): array
{
    return [
        'name' => 'FitSync', 'd' => 'The current brand look',
        'page' => '#121212', 'card' => '#1C1C1C', 'side' => '#0A0A0A',
        'btn' => '#FFE600', 'btnt' => '#0A0A0A', 'sec' => '#D8141B', 'acc' => '#FFE600', 'txt' => '#FFFFFF',
        'bg' => 'color', 'img' => '', 'fx' => 50, 'fy' => 50, 'dim' => 50, 'blur' => 0,
        'shape' => 10, 'fill' => 'filled', 'deco' => 'none', 'anim' => 'off',
    ];
}

/** Fields that decide whether two themes look the same (same list the editor uses). */
function theme_sig(array $t): string
{
    $s = '';
    foreach (['page', 'card', 'side', 'btn', 'btnt', 'sec', 'acc', 'txt', 'bg', 'img', 'fx', 'fy', 'dim', 'blur', 'shape', 'fill', 'deco', 'anim'] as $k) {
        $s .= strtolower((string)($t[$k] ?? '')) . '|';
    }
    return $s;
}

function theme_is_default(array $t): bool
{
    return theme_sig($t) === theme_sig(theme_base());
}

/** Clean a theme that came from the browser. Anything unknown or invalid falls back to the default look. */
function theme_sanitize($t, bool $allowData = false): array
{
    $b = theme_base();
    if (!is_array($t)) return $b;
    $o = $b;
    foreach (['page', 'card', 'side', 'btn', 'btnt', 'sec', 'acc', 'txt'] as $k) {
        $v = (string)($t[$k] ?? '');
        if (preg_match('/^#[0-9a-fA-F]{6}$/', $v) === 1) $o[$k] = strtoupper($v);
    }
    $enum = function (string $k, array $ok) use ($t, &$o): void {
        $v = (string)($t[$k] ?? '');
        if (in_array($v, $ok, true)) $o[$k] = $v;
    };
    $enum('bg', ['color', 'gradient', 'stripes', 'image']);
    $enum('fill', ['filled', 'outline']);
    $enum('deco', ['none', 'halloween', 'christmas', 'newyear']);
    $enum('anim', ['on', 'off']);
    $shape = (int)($t['shape'] ?? 10);
    $o['shape'] = in_array($shape, [4, 10, 99], true) ? $shape : 10;
    $o['fx'] = max(0, min(100, (int)($t['fx'] ?? 50)));
    $o['fy'] = max(0, min(100, (int)($t['fy'] ?? 50)));
    $o['dim'] = max(0, min(85, (int)($t['dim'] ?? 50)));
    $o['blur'] = max(0, min(12, (int)($t['blur'] ?? 0)));
    $o['name'] = clean_text((string)($t['name'] ?? $b['name']), 24) ?: 'Untitled';
    $o['d'] = clean_text((string)($t['d'] ?? ''), 40);
    $img = (string)($t['img'] ?? '');
    if ($img === '' || isset(THEME_GALLERY[$img]) || preg_match('/^u:[a-f0-9]{16}\.jpg$/', $img) === 1) {
        $o['img'] = $img;
    } elseif ($allowData && strpos($img, 'data:image/jpeg;base64,') === 0) {
        $o['img'] = $img;
    } else {
        $o['img'] = '';
    }
    if ($o['bg'] === 'image' && $o['img'] === '') $o['bg'] = 'color';
    if (!empty($t['c'])) $o['c'] = 1;
    return $o;
}

function theme_dir(): string
{
    return __DIR__ . '/../assets/theme';
}

/** Save an uploaded background (data URL made by the browser) as a file. Returns "u:<name>.jpg" or null. */
function theme_store_image(string $dataUrl): ?string
{
    $raw = base64_decode(substr($dataUrl, strlen('data:image/jpeg;base64,')), true);
    if ($raw === false || $raw === '' || strlen($raw) > 8 * 1024 * 1024) return null;
    $info = @getimagesizefromstring($raw);
    if (!$info || ($info[2] ?? 0) !== IMAGETYPE_JPEG) return null;
    if (function_exists('imagecreatefromstring') && function_exists('imagejpeg')) {   // re-encode: only pixels survive
        $im = @imagecreatefromstring($raw);
        if ($im === false) return null;
        ob_start();
        imagejpeg($im, null, 88);
        $raw = (string)ob_get_clean();
        imagedestroy($im);
    }
    $name = substr(sha1($raw), 0, 16) . '.jpg';
    $dir = theme_dir();
    if (!is_dir($dir) && !@mkdir($dir, 0755, true) && !is_dir($dir)) return null;
    if (!is_file($dir . '/.htaccess')) {
        @file_put_contents($dir . '/.htaccess', "Options -Indexes -ExecCGI\n<FilesMatch \"\\.(?i:php\\d?|phtml|phar)$\">\n  Require all denied\n</FilesMatch>\n");
    }
    if (!is_file($dir . '/' . $name) && @file_put_contents($dir . '/' . $name, $raw) === false) return null;
    return 'u:' . $name;
}

/** Turn a data-URL background into a stored file. False when the picture could not be saved. */
function theme_persist_image(array &$t): bool
{
    if (strpos((string)$t['img'], 'data:') === 0) {
        $u = theme_store_image($t['img']);
        if ($u === null) return false;
        $t['img'] = $u;
    }
    return true;
}

function theme_cleanup_files(array $keep): void
{
    $dir = theme_dir();
    if (!is_dir($dir)) return;
    foreach ((array)glob($dir . '/*.jpg') as $f) {
        if (!in_array('u:' . basename($f), $keep, true)) @unlink($f);
    }
}

/** Everything saved for the Appearance page. */
function theme_store(): array
{
    $d = db()->getReference('settings/theme')->getValue();
    $d = is_array($d) ? $d : [];
    $lib = [];
    foreach ((array)($d['lib'] ?? []) as $k => $t) {
        if (preg_match('/^c\d{6,16}$/', (string)$k) === 1) {
            $c = theme_sanitize($t);
            $c['c'] = 1;
            $lib[(string)$k] = $c;
        }
    }
    $hidden = array_values(array_filter(explode(',', (string)($d['hidden'] ?? '')), fn($k) => in_array($k, THEME_BUILTIN_KEYS, true)));
    return [
        'applied' => isset($d['applied']) ? theme_sanitize($d['applied']) : theme_base(),
        'app' => isset($d['appApplied']) ? theme_sanitize($d['appApplied']) : theme_base(),
        'lib' => $lib,
        'hidden' => $hidden,
    ];
}

/** The live theme for the pages. Cached for 60 s per session so it costs no extra database read on every click. */
function theme_live(): array
{
    $c = $_SESSION['theme'] ?? null;
    if (is_array($c) && time() - (int)($c['t'] ?? 0) < 60) return $c['v'];
    try {
        $v = theme_sanitize((db()->getReference('settings/theme/applied')->getValue()));
    } catch (Throwable $e) {
        $v = theme_base();
    }
    $_SESSION['theme'] = ['t' => time(), 'v' => $v];
    return $v;
}

/* ---------- colours (same maths as the editor) ---------- */
function theme_lum(string $h): float
{
    $c = [];
    foreach ([1, 3, 5] as $i) {
        $v = hexdec(substr($h, $i, 2)) / 255;
        $c[] = $v <= 0.03928 ? $v / 12.92 : pow(($v + 0.055) / 1.055, 2.4);
    }
    return 0.2126 * $c[0] + 0.7152 * $c[1] + 0.0722 * $c[2];
}

function theme_readable(string $h): string
{
    return theme_lum($h) > 0.4 ? '#0A0A0A' : '#FFFFFF';
}

function theme_bg_css(array $t): string
{
    if ($t['bg'] === 'gradient') {
        return 'linear-gradient(160deg,' . $t['page'] . ' 0%,color-mix(in srgb,' . $t['sec'] . ' 30%,' . $t['page'] . ') 100%)';
    }
    if ($t['bg'] === 'stripes') {
        return 'repeating-linear-gradient(-24deg,' . $t['page'] . ' 0 26px,color-mix(in srgb,' . $t['acc'] . ' 9%,' . $t['page'] . ') 26px 32px)';
    }
    return $t['page'];
}

function theme_img_css(array $t): string
{
    if (strpos($t['img'], 'u:') === 0) {
        $f = substr($t['img'], 2);
        return "url('assets/theme/" . $f . '?v=' . (int)@filemtime(theme_dir() . '/' . $f) . "') " . $t['fx'] . '% ' . $t['fy'] . '%/cover no-repeat';
    }
    return THEME_GALLERY[$t['img']] ?? '#000';
}

/** CSS for the whole admin site. Empty for the default look, so the stylesheet alone draws it exactly as before. */
function theme_css(array $t): string
{
    if (theme_is_default($t)) return '';
    $T = fn(string $k): string => $t[$k];
    $mix = fn(int $p, string $with): string => 'color-mix(in srgb,var(--fs-txt) ' . $p . '%,' . $with . ')';
    $img = $t['bg'] === 'image';
    $accT = theme_readable($t['acc']);
    $secT = theme_readable($t['sec']);
    $o = ':root{--fs-pg:' . $T('page') . ';--fs-card:' . $T('card') . ';--fs-side:' . $T('side') . ';--fs-btn:' . $T('btn')
        . ';--fs-btnt:' . $T('btnt') . ';--fs-sec:' . $T('sec') . ';--fs-sect:' . $secT . ';--fs-acc:' . $T('acc')
        . ';--fs-txt:' . $T('txt') . ';--fs-dim:' . $t['dim'] . '%;--fs-blur:' . $t['blur'] . 'px;--fs-r:' . $t['shape'] . 'px;'
        . '--ink:var(--fs-pg);--bg:var(--fs-side);--card:var(--fs-card);--txt:var(--fs-txt);--yel:var(--fs-acc);--red:var(--fs-sec);'
        . '--c2:' . $mix(10, 'var(--fs-card)') . ';--line:' . $mix(14, 'transparent') . ';--mut:' . $mix(62, 'transparent') . '}';
    $o .= 'body{background:' . ($img ? $T('page') : theme_bg_css($t)) . ';background-attachment:fixed}';
    $o .= '.app{position:relative;z-index:1}';
    if ($img) {
        $o .= '.fs-i{position:fixed;inset:-14px;z-index:0;pointer-events:none;background:' . theme_img_css($t) . ';filter:blur(var(--fs-blur))}';
        $o .= '.fs-x{position:fixed;inset:0;z-index:0;pointer-events:none;background:color-mix(in srgb,var(--fs-pg) var(--fs-dim),transparent)}';
    }
    // sidebar
    $o .= 'aside:before{background:var(--fs-btn)}aside:after{background:var(--fs-acc)}';
    $o .= 'aside .logo{position:relative;z-index:1}';
    $o .= 'nav a{color:' . $mix(62, 'transparent') . ';text-shadow:0 1px 3px var(--fs-side)}';
    $o .= 'nav a:hover{color:var(--fs-txt);background:' . $mix(8, 'transparent') . '}';
    $o .= 'nav a[aria-current="page"]{color:var(--fs-txt);background:' . $mix(13, 'transparent') . '}';
    // buttons
    $r = 'border-radius:var(--fs-r)';
    if ($t['fill'] === 'outline') {
        $o .= '.btn{background:transparent;color:var(--fs-btn);border:2px solid var(--fs-btn);' . $r . '}';
        $o .= '.btn.red{background:transparent;color:var(--fs-sec);border:2px solid var(--fs-sec)}';
    } else {
        $o .= '.btn{background:var(--fs-btn);color:var(--fs-btnt);' . $r . '}';
        $o .= '.btn.red{background:var(--fs-sec);color:var(--fs-sect)}';
    }
    $o .= '.btn.gh,.btn.ghost{background:none;color:var(--fs-txt);border:1.5px solid var(--line);' . $r . '}';
    // accent surfaces
    $o .= '.chip.on,.me i,.toast{background:var(--fs-acc);color:' . $accT . '}.chip.on{border-color:var(--fs-acc)}';
    $o .= '.toast.err{background:var(--fs-sec);color:var(--fs-sect)}';
    $o .= 'input,select,textarea{background:color-mix(in srgb,var(--fs-pg) 60%,#000)}';
    // sign-in page: the red panel follows the theme (secondary colour, or the sidebar colour when there is ambience)
    $o .= '.login{position:relative;z-index:1}';
    $o .= '.hero{color:var(--fs-sect);background:' . ($t['deco'] !== 'none' ? 'var(--fs-side)' : 'var(--fs-sec)') . '}';
    $o .= '.hero small{color:color-mix(in srgb,var(--fs-sect) 75%,transparent)}';
    $o .= '.hero:before{background:var(--fs-btn)}.hero:after{background:var(--fs-pg)}';
    $o .= '.hero .lg{background:var(--fs-pg)}.hero h2 span{color:var(--fs-pg)}';
    if ($t['deco'] !== 'none') {
        $o .= '.hero{color:var(--fs-txt)}.hero small{color:color-mix(in srgb,var(--fs-txt) 62%,transparent)}.hero h2 span{color:var(--fs-acc)}';
    }
    $o .= '.livecard{background:linear-gradient(135deg,var(--fs-card) 0 60%,color-mix(in srgb,var(--fs-sec) 22%,var(--fs-card)))}';
    return $o;
}

/* ---------- seasonal ambience (same markup as the editor preview) ---------- */
function theme_bits(int $n, string $cls, int $x0, int $xr, string $col): string
{
    $h = '';
    for ($i = 0; $i < $n; $i++) {
        $x = $x0 + (($i * 37) % $xr);
        $y = 5 + (($i * 53) % 80);
        $s = 2 + ($i % 3);
        $d = 7 + (($i * 5) % 6);
        $dl = -(($i * 3) % $d);
        $h .= '<i class="fs-' . $cls . '" style="--x:' . $x . '%;--y:' . $y . '%;--s:' . $s . 'px;--d:' . $d . 's;--dl:' . $dl . 's;--c:' . $col . '"></i>';
    }
    return $h;
}

function theme_burst(string $cls, string $style = ''): string
{
    return '<svg class="fs-fw' . ($cls !== '' ? ' ' . $cls : '') . '"' . ($style !== '' ? ' style="' . $style . '"' : '') . ' viewBox="-20 -20 40 40"><g stroke="currentColor" stroke-width="1" stroke-linecap="round"><path d="M0 -6V-16M0 6V16M-6 0H-16M6 0H16M-4.2 -4.2L-11 -11M4.2 -4.2L11 -11M-4.2 4.2L-11 11M4.2 4.2L11 11"/></g><circle r="1.2" fill="currentColor"/></svg>';
}

/** Goes inside the sidebar. */
function theme_side_deco(array $t): string
{
    $d = $t['deco'];
    if ($d === 'none') return '';
    $h = '<div class="fs-a" aria-hidden="true">';
    if ($d === 'halloween') {
        $h .= '<div class="fs-fog a"></div><div class="fs-fog b"></div>' . theme_bits(9, 'em', 6, 86, 'var(--fs-btn)');
    } elseif ($d === 'christmas') {
        $h .= '<div class="fs-sweep"></div><div class="fs-fog a" style="--fs-sec:var(--fs-acc);opacity:.5"></div>' . theme_bits(12, 'sn', 4, 88, '#fff');
    } elseif ($d === 'newyear') {
        $h .= '<div class="fs-sweep"></div>' . theme_burst('', 'left:8px;top:32%') . theme_burst('', 'right:6px;top:50%;width:42px')
            . theme_bits(8, 'em', 6, 86, 'var(--fs-acc)')
            . '<div class="fs-cdw"><small>Midnight in</small><b class="fs-cd"></b></div>';
    }
    return $h . '</div>';
}

/** Goes behind the page content. */
function theme_main_deco(array $t): string
{
    $d = $t['deco'];
    if ($d === 'none') return '';
    if ($d === 'halloween') {
        return '<div class="fs-d" aria-hidden="true"><div class="fs-moon"></div><div class="fs-glow"></div>' . theme_bits(8, 'em', 52, 44, 'var(--fs-btn)') . '</div>';
    }
    if ($d === 'christmas') {
        $c = ['#F2D9A0', '#D9B86C', '#E8A2A2', '#F6F2EA'];
        $h = '<div class="fs-d" aria-hidden="true"><div class="fs-wire"></div>';
        for ($i = 0; $i < 12; $i++) {
            $h .= '<i class="fs-bl" style="left:' . (4 + $i * 8.6) . '%;--c:' . $c[$i % 4] . '"></i>';
        }
        return $h . theme_bits(10, 'sn', 52, 44, '#fff') . '<div class="fs-glow"></div></div>';
    }
    return '<div class="fs-d" aria-hidden="true">' . theme_bits(12, 'em', 52, 44, 'var(--fs-acc)') . theme_burst('fs-f1') . theme_burst('fs-f2')
        . '<div class="fs-yr">' . ((int)date('Y') + 1) . '</div></div>';
}

/** Page-level layers (background picture + ambience). */
function theme_layers(array $t): string
{
    if (theme_is_default($t)) return '';
    $h = '';
    if ($t['bg'] === 'image') $h .= '<div class="fs-i" aria-hidden="true"></div><div class="fs-x" aria-hidden="true"></div>';
    return $h . theme_main_deco($t);
}

/** Extra classes for the sidebar: hides the stripes when there is seasonal ambience, switches its animation on. */
function theme_aside_class(array $t): string
{
    if (theme_is_default($t)) return '';
    return ($t['deco'] !== 'none' ? ' fs-dc' : '') . ($t['anim'] === 'on' ? ' fs-an' : '');
}


/* =====================================================================
 * Member app (Android) theme
 *
 * "Applying" a theme to the member app publishes ONE small document, Firestore settings/appTheme, that the app
 * listens to live (see AppSkin.java in the app). The admin's own copy of what is live is settings/theme/appApplied.
 * The app only uses: page, card, btn, btnt, sec, acc, txt, background (color / gradient / stripes / picture),
 * darken, button shape and button style. Sidebar, blur, ambience and animation are website-only.
 * ===================================================================== */

/** Fields that decide whether the app should keep its built-in look. */
function theme_app_sig(array $t): string
{
    $s = '';
    foreach (['page', 'card', 'btn', 'btnt', 'sec', 'acc', 'txt', 'bg', 'img', 'dim', 'shape', 'fill'] as $k) {
        $s .= strtolower((string)($t[$k] ?? '')) . '|';
    }
    return $s;
}

function theme_app_is_default(array $t): bool
{
    return theme_app_sig($t) === theme_app_sig(theme_base());
}

/** The saved background picture as a small JPEG data URL (Firestore documents are limited to 1 MiB). */
function theme_app_image(string $img): ?string
{
    if (preg_match('/^u:([a-f0-9]{16}\.jpg)$/', $img, $m) !== 1) return null;
    $file = theme_dir() . '/' . $m[1];
    $raw = is_file($file) ? @file_get_contents($file) : false;
    if ($raw === false || $raw === '') return null;
    if (function_exists('imagecreatefromstring') && function_exists('imagejpeg')) {
        $im = @imagecreatefromstring($raw);
        if ($im !== false) {
            $w = imagesx($im);
            $h = imagesy($im);
            $k = min(1.0, 1280 / max($w, $h));
            if ($k < 1.0) {
                $n = imagescale($im, max(1, (int)round($w * $k)), max(1, (int)round($h * $k)));
                if ($n !== false) {
                    imagedestroy($im);
                    $im = $n;
                }
            }
            foreach ([80, 70, 60, 50, 40] as $q) {
                ob_start();
                imagejpeg($im, null, $q);
                $out = (string)ob_get_clean();
                if (strlen($out) <= 520000) break;
            }
            imagedestroy($im);
            if (strlen($out) > 520000) return null;
            return 'data:image/jpeg;base64,' . base64_encode($out);
        }
    }
    return strlen($raw) <= 520000 ? 'data:image/jpeg;base64,' . base64_encode($raw) : null;
}

/** The document the app reads. Returns null when the picture could not be prepared. */
function theme_app_doc(array $t): ?array
{
    $v = time();
    if (theme_app_is_default($t)) return ['on' => false, 'v' => $v, 'name' => $t['name']];
    $doc = [
        'on' => true, 'v' => $v, 'name' => $t['name'],
        'page' => $t['page'], 'card' => $t['card'], 'btn' => $t['btn'], 'btnt' => $t['btnt'],
        'sec' => $t['sec'], 'acc' => $t['acc'], 'txt' => $t['txt'],
        'bg' => $t['bg'], 'gal' => '', 'img' => '', 'dim' => (int)$t['dim'], 'shape' => (int)$t['shape'], 'fill' => $t['fill'],
    ];
    if ($t['bg'] === 'image') {
        if (isset(THEME_GALLERY[$t['img']])) {
            $doc['gal'] = $t['img'];
        } else {
            $data = theme_app_image($t['img']);
            if ($data === null) return null;
            $doc['img'] = $data;
        }
    }
    return $doc;
}

/** Publish to the app. Returns an error message, or null when published. */
function theme_app_publish(array $t): ?string
{
    if (db_backend() !== 'firestore') return 'The member app reads Cloud Firestore. Set \'database\' => \'firestore\' in config.php first.';
    $doc = theme_app_doc($t);
    if ($doc === null) return 'The background picture is too large for the app. Try a simpler picture.';
    db()->getReference('settings/appTheme')->set($doc);
    return null;
}
