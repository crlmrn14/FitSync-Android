<?php
declare(strict_types=1);
require __DIR__ . '/includes/layout.php';

function json_out(int $ok, string $msg, int $code = 200): void
{
    http_response_code($code);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode(['ok' => $ok, 'msg' => $msg]);
    exit;
}

/* ---------------- actions ---------------- */
if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    require_post();
    $act = (string)pick($_POST, 'action', '');
    $id = trim((string)pick($_POST, 'id', ''));
    $rates = rates_all();
    $inline = ($act === 'ud' || $act === 'up' || $act === 'ux') ? 1 : 0;   // saved from the board without reloading

    if (is_admin() === false) {
        if ($inline === 1) {
            json_out(0, 'Only an administrator can change rates.', 403);
        }
        require_admin();
    }

    /* ---- change the duration of a rate ---- */
    if ($act === 'ud') {
        if (preg_match('/^[A-Za-z0-9_\-]{1,40}$/', $id) !== 1 || isset($rates[$id]) === false) {
            json_out(0, 'Rate not found.', 404);
        }
        $r = $rates[$id];
        $n = (float)pick($_POST, 'n', 1);
        if ($n < 0.5) {
            $n = 1.0;
        }
        $u = (string)pick($_POST, 'u', '');
        $oldName = $r['name'];
        if ($r['cat'] === 'Walk-in') {
            if ($u !== 'Hours' && $u !== 'Minutes') {
                json_out(0, 'Choose Hours or Minutes.', 400);
            }
            $mins = (int)round($u === 'Hours' ? $n * 60 : $n);
            if ($mins < 1) {
                $mins = 1;
            }
            if ($mins > 1440) {
                json_out(0, 'A walk-in session can be at most 24 hours.', 400);
            }
            db()->getReference('rates/' . $id)->update(['mins' => $mins]);
        } else {
            if ($u !== 'Days' && $u !== 'Months') {
                json_out(0, 'Choose Days or Months.', 400);
            }
            $days = (int)round($u === 'Months' ? $n * 30 : $n);
            if ($days < 1) {
                $days = 1;
            }
            if ($days > 3650) {
                json_out(0, 'The longest rate is 3650 days.', 400);
            }
            $r['days'] = $days;
            $newName = rate_auto_name($r);
            if ($r['cat'] === 'Gym') {
                foreach ($rates as $other) {
                    if ($other['id'] !== $id && $other['cat'] === 'Gym' && $other['name'] === $newName) {
                        json_out(0, 'A gym rate of ' . $newName . ' already exists.', 400);
                    }
                }
            }
            db()->getReference('rates/' . $id)->update(['days' => $days, 'name' => $newName]);
            if ($r['cat'] === 'Gym' && $newName !== $oldName) {
                // members on this plan follow the rename
                foreach (members() as $m) {
                    if ((string)pick($m, 'type', '') === $oldName) {
                        db()->getReference('users/' . $m['doc'])->update(['membershipType' => $newName]);
                    }
                }
            }
        }
        audit('rate.duration', $id, $oldName);
        json_out(1, 'Rate updated');
    }

    /* ---- change the price ---- */
    if ($act === 'up') {
        if (preg_match('/^[A-Za-z0-9_\-]{1,40}$/', $id) !== 1 || isset($rates[$id]) === false) {
            json_out(0, 'Rate not found.', 404);
        }
        $price = (int)round((float)pick($_POST, 'v', 0));
        if ($price < 0) {
            $price = 0;
        }
        if ($price > 1000000) {
            json_out(0, 'That price is too high.', 400);
        }
        db()->getReference('rates/' . $id)->update(['price' => $price]);
        audit('rate.price', $id, $rates[$id]['name'] . ' → ' . peso($price));
        json_out(1, 'Price updated');
    }

    /* ---- change the description ---- */
    if ($act === 'ux') {
        if (preg_match('/^[A-Za-z0-9_\-]{1,40}$/', $id) !== 1 || isset($rates[$id]) === false) {
            json_out(0, 'Rate not found.', 404);
        }
        db()->getReference('rates/' . $id)->update(['desc' => clean_text((string)pick($_POST, 'v', ''), 60)]);
        audit('rate.desc', $id, $rates[$id]['name']);
        json_out(1, 'Description updated');
    }

    /* ---- add a rate ---- */
    if ($act === 'add') {
        $cat = (string)pick($_POST, 'cat', '');
        if ($cat !== 'Gym' && $cat !== 'Coach' && $cat !== 'Locker') {
            flash('Choose where to add the rate.', 'err');
            redirect('rates.php?edit=1');
        }
        $r = ['cat' => $cat, 'days' => 30, 'mins' => 180];
        if ($cat === 'Gym') {
            // every gym rate is a membership plan, so its name (the duration) must be unique
            $taken = [];
            foreach (gym_rates() as $g) {
                $taken[$g['name']] = 1;
            }
            while (isset($taken[rate_auto_name($r)]) === true && $r['days'] < 3650) {
                $r['days']++;
            }
        }
        $r['name'] = rate_auto_name($r);
        $r['desc'] = rate_default_desc($r);
        $r['price'] = 0;
        $r['ord'] = time();
        db()->getReference('rates')->push($r);
        audit('rate.add', $cat, $r['name']);
        flash('Rate added — set its duration and price');
        redirect('rates.php?edit=1');
    }

    /* ---- remove a rate ---- */
    if ($act === 'del') {
        if (preg_match('/^[A-Za-z0-9_\-]{1,40}$/', $id) !== 1 || isset($rates[$id]) === false) {
            flash('Rate not found.', 'err');
            redirect('rates.php?edit=1');
        }
        $r = $rates[$id];
        if ($r['cat'] === 'Walk-in') {
            $walkRates = 0;
            foreach ($rates as $x) {
                if ($x['cat'] === 'Walk-in') {
                    $walkRates++;
                }
            }
            if ($walkRates < 2) {
                flash('Keep at least one walk-in rate', 'err');
                redirect('rates.php?edit=1');
            }
        }
        db()->getReference('rates/' . $id)->remove();
        audit('rate.remove', $r['cat'], $r['name']);
        flash('Removed the ' . $r['name'] . ' rate');
        redirect('rates.php?edit=1');
    }
    redirect('rates.php');
}

/* ---------------- page ---------------- */
$edit = 0;
if ((string)pick($_GET, 'edit', '') === '1' && is_admin() === true) {
    $edit = 1;
}
$rates = rates_all();

$sections = [
    ['GYM RATES', ['Gym', 'Walk-in'], 'Gym'],
    ['PERSONAL COACH', ['Coach'], 'Coach'],
    ['LOCKERS', ['Locker'], 'Locker'],
];

$rateRow = function (array $r, string $c) use ($edit): string {
    $d = rate_dur($r);
    $id = e($r['id']);
    $h = '<div class="rate ' . $c . '"><div class="rl">';
    if ($edit === 1) {
        $units = ($r['cat'] === 'Walk-in') ? ['Hours', 'Minutes'] : ['Days', 'Months'];
        $h .= '<input id="n_' . $id . '" data-rate="' . $id . '" data-f="d" type="number" min="0.5" step="0.5" value="' . e((string)$d[0]) . '" aria-label="Duration">'
            . '<select id="u_' . $id . '" data-rate="' . $id . '" data-f="d" aria-label="Unit">';
        foreach ($units as $u) {
            $sel = (strpos(strtoupper($u), substr($d[1], 0, 3)) === 0) ? ' selected' : '';
            $h .= '<option' . $sel . '>' . $u . '</option>';
        }
        $h .= '</select>';
    } else {
        $h .= '<b>' . e((string)$d[0]) . '</b><small>' . e($d[1]) . '</small>';
    }
    $h .= '</div><div class="rr">';
    if ($edit === 1) {
        $h .= '<div class="rp"><span>₱</span><input type="number" min="0" max="1000000" data-rate="' . $id . '" data-f="p" value="' . (int)$r['price'] . '" aria-label="Price"></div>'
            . '<input class="rdi" maxlength="60" data-rate="' . $id . '" data-f="x" value="' . e($r['desc']) . '" aria-label="Description">'
            . '<form method="post" class="inline" data-ask="Remove the ' . e($r['name']) . ' rate?">' . csrf_field()
            . '<input type="hidden" name="action" value="del"><input type="hidden" name="id" value="' . $id . '">'
            . '<button class="x" aria-label="Remove">✕</button></form>';
    } else {
        $h .= '<div class="rp">' . peso($r['price']) . '</div><div class="rd">• ' . e($r['desc']) . '</div>';
    }
    return $h . '</div></div>';
};

page_start('Rates', 'rates');
?>
<div class="top"><div><h1>Rates</h1>
  <p class="sub">Same layout as your gym's rate board.<?= is_admin() ? ' Press Edit to change prices and durations.' : ' Only an administrator can change rates.' ?></p></div>
  <?php if (is_admin()): ?>
    <?php if ($edit === 1): ?><a class="btn" href="rates.php">✓ Done editing</a>
    <?php else: ?><a class="btn gh" href="rates.php?edit=1">✎ Edit rates</a><?php endif; ?>
  <?php endif; ?>
</div>

<div class="board" id="board" data-csrf="<?= e(csrf()) ?>">
  <div class="bh"><h2>Greatness<br>Revolution<br>Rates</h2>
    <div class="bl"><img class="lg" src="assets/logo.png" alt="" style="width:74px;height:74px"><b><?= e(strtoupper((string)cfg('gym_name'))) ?></b></div></div>
  <?php foreach ($sections as $si => $sc):
      $rows = [];
      foreach ($rates as $r) {
          if (in_array($r['cat'], $sc[1], true) === true) {
              $rows[] = $r;
          }
      } ?>
    <h3 class="bs"><?= e($sc[0]) ?></h3>
    <div class="rb">
      <?php if (count($rows) === 0): ?><div class="rate k"><div class="rd" style="padding:16px">No rates yet.</div></div><?php endif; ?>
      <?php foreach ($rows as $i => $r):
          $odd = ($i % 2 === 1);
          $red = ($si === 0) ? $odd : ($odd === false);
          echo $rateRow($r, $red ? 'r' : 'k');
      endforeach; ?>
    </div>
    <?php if ($edit === 1): ?>
    <div style="text-align:center;margin-top:10px"><form method="post" class="inline"><?= csrf_field() ?><input type="hidden" name="action" value="add"><input type="hidden" name="cat" value="<?= e($sc[2]) ?>"><button class="btn sm">+ Add <?= e(strtolower($sc[2])) ?> rate</button></form></div>
    <?php endif; ?>
  <?php endforeach; ?>
</div>
<p class="m" style="margin-top:14px;text-align:center">Changes apply to new members and walk-ins right away.</p>

<?php if ($edit === 1): ?>
<script nonce="<?= e(nonce()) ?>">
(function () {
  var board = document.getElementById('board');
  var csrf = board.getAttribute('data-csrf');
  var send = function (fields) {
    var fd = new FormData();
    fd.append('csrf', csrf);
    Object.keys(fields).forEach(function (k) { fd.append(k, fields[k]); });
    fetch('rates.php', { method: 'POST', body: fd, credentials: 'same-origin' })
      .then(function (res) { return res.json(); })
      .then(function (j) {
        if (j.ok === 1) { window.fsSay(j.msg, 0); return; }
        window.fsSay(j.msg, 1);
        setTimeout(function () { location.reload(); }, 1600);   // show the saved values again
      })
      .catch(function () { window.fsSay('Could not save. Check your connection and try again.', 1); });
  };
  board.addEventListener('change', function (e) {
    var el = e.target, id = el.getAttribute('data-rate'), f = el.getAttribute('data-f');
    if (id === null) { return; }
    if (f === 'd') {
      send({ action: 'ud', id: id, n: document.getElementById('n_' + id).value, u: document.getElementById('u_' + id).value });
    } else if (f === 'p') {
      send({ action: 'up', id: id, v: el.value });
    } else if (f === 'x') {
      send({ action: 'ux', id: id, v: el.value });
    }
  });
})();
</script>
<?php endif; ?>
<?php page_end();
