<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';
require_admin();   // the look of the site is an administrator setting

function ap_json(array $d, int $code = 200): void
{
    http_response_code($code);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode($d);
    exit;
}

/* ---------------- save (theme list + optionally apply) ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $in = json_decode((string)($_POST['data'] ?? ''), true);
    if (!is_array($in)) ap_json(['ok' => 0, 'msg' => 'Could not read the theme.'], 400);

    $lib = [];
    foreach ((array)($in['lib'] ?? []) as $k => $t) {
        if (preg_match('/^c\d{6,16}$/', (string)$k) !== 1) continue;
        $c = theme_sanitize($t, true);
        $c['c'] = 1;
        if (!theme_persist_image($c)) ap_json(['ok' => 0, 'msg' => 'The background image could not be saved. Check that the assets/theme folder is writable.'], 500);
        $lib[(string)$k] = $c;
    }
    $hidden = array_values(array_intersect(THEME_BUILTIN_KEYS, array_map('strval', (array)($in['hidden'] ?? []))));

    $cur = theme_store();
    $applied = $cur['applied'];
    $appApplied = $cur['app'];
    $target = (($in['target'] ?? 'site') === 'app') ? 'app' : 'site';
    $didApply = false;
    if (!empty($in['apply'])) {
        $new = theme_sanitize($in['applied'] ?? null, true);
        if (!theme_persist_image($new)) ap_json(['ok' => 0, 'msg' => 'The background image could not be saved. Check that the assets/theme folder is writable.'], 500);
        if ($target === 'app') {
            $err = theme_app_publish($new);          // publish first: only remember it as live when the app can see it
            if ($err !== null) ap_json(['ok' => 0, 'msg' => $err], 500);
            $appApplied = $new;
        } else {
            $applied = $new;
        }
        $didApply = true;
    }

    db()->getReference('settings/theme')->set([
        'applied' => $applied,
        'appApplied' => $appApplied,
        'lib' => $lib,
        'hidden' => implode(',', $hidden),
        'by' => (string)$_SESSION['admin'],
        'at' => time(),
    ]);

    $keep = [$applied['img'], $appApplied['img']];
    foreach ($lib as $c) $keep[] = $c['img'];
    theme_cleanup_files($keep);
    unset($_SESSION['theme']);   // this admin sees the change on the next click; others within a minute
    if ($didApply) audit($target === 'app' ? 'theme.apply.app' : 'theme.apply', ($target === 'app' ? $appApplied : $applied)['name']);
    ap_json(['ok' => 1, 'applied' => $target === 'app' ? $appApplied : $applied, 'lib' => $lib, 'msg' => $didApply ? 'Theme applied' : 'Saved']);
}

$boot = theme_store();
$boot['csrf'] = csrf();
$boot['year'] = (int)date('Y');

$GLOBALS['HEAD_EXTRA'] =
    '<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Archivo:wdth,wght@75..125,400..800&display=swap">' . "\n"
    . '<link rel="stylesheet" href="assets/appearance.css?v=' . (int)@filemtime(__DIR__ . '/assets/appearance.css') . '">';

page_start('Appearance', 'appearance');
?>
<div id="ap" data-boot="<?= e(json_encode($boot)) ?>">
<div class="ap-top">
  <div><h1>Theme</h1><div class="crumb" id="ap-crumb">Admin site / Appearance</div></div>
  <div class="seg ap-tgt" id="ap-target" role="group" aria-label="What to style"><button type="button" class="on" data-t="site">Admin site</button><button type="button" data-t="app">Member app</button></div>
  <div class="ap-sp"></div>
  <span class="live" id="ap-live-chip"></span>
  <span class="un" id="ap-un-chip" hidden>Not applied yet</span>
  <button class="bt ap-g" id="ap-revert" type="button">Discard changes</button>
  <button class="bt" id="ap-review" type="button">Review and apply</button>
</div>
<div class="wrap">
  <div class="lw"><div class="lst" id="ap-rack" role="group" aria-label="Themes"></div><button class="add" id="ap-add" type="button">Add custom theme</button><button class="lnk" id="ap-restore" type="button" hidden>Restore built-in themes</button></div>
  <div class="mid"><div class="cap" id="ap-cap">Preview · Overview page</div><div class="stage" id="ap-live"></div></div>
  <div class="ins">
    <div class="ap-warn" id="ap-warn"></div>
    <div class="tabs" id="ap-tabs" role="tablist">
      <button class="tab on" role="tab" type="button" data-p="bg">Background</button>
      <button class="tab" role="tab" type="button" data-p="bt">Buttons</button>
      <button class="tab" role="tab" type="button" data-p="co">Colors</button>
      <button class="tab" role="tab" type="button" data-p="ex">Extras</button>
    </div>
    <div class="pane on" id="ap-p-bg">
      <label class="drop" id="ap-drop"><b>Add a background image</b>Drop it here or browse. It fills the page and the colors follow it.<input type="file" id="ap-file" accept="image/*"></label>
      <div class="pal" id="ap-pal"></div>
      <div class="note" id="ap-fnote"></div>
      <button class="lnk" id="ap-rematch" type="button" disabled>Match colors to the image again</button>
      <div class="gal" id="ap-gal"></div>
    </div>
    <div class="pane" id="ap-p-bt"></div>
    <div class="pane" id="ap-p-co"></div>
    <div class="pane" id="ap-p-ex"></div>
  </div>
</div>

<dialog id="ap-dlg">
  <h2>Apply this theme?</h2>
  <p class="note" id="ap-dnote">Everyone who signs in to the admin site will see the new theme.</p>
  <div class="cmp"><div><p>Current</p><div class="stage" id="ap-cur"></div></div><div><p>New</p><div class="stage" id="ap-nw"></div></div></div>
  <div class="chg" id="ap-chg"></div>
  <div style="display:flex;gap:10px;justify-content:flex-end;margin-top:14px">
    <button class="bt ap-g" id="ap-keep" type="button">Keep editing</button>
    <button class="bt" id="ap-apply" type="button">Apply theme</button>
  </div>
</dialog>
<dialog id="ap-ddlg" style="width:min(440px,92vw)">
  <h2>Delete this theme?</h2>
  <p class="note" id="ap-dmsg"></p>
  <div style="display:flex;gap:10px;justify-content:flex-end;margin-top:14px">
    <button class="bt ap-g" id="ap-dno" type="button">Cancel</button>
    <button class="bt" id="ap-dyes" type="button">Delete theme</button>
  </div>
</dialog>
<div class="ap-toast" id="ap-toast" role="status"></div>
</div>
<script src="assets/appearance.js?v=<?= (int)@filemtime(__DIR__ . '/assets/appearance.js') ?>"></script>
<?php page_end();
