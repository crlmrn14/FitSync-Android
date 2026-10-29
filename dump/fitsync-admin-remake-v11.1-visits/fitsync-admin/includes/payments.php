<?php
declare(strict_types=1);

/* =====================================================================
 * Payments (recorded at the front desk: Cash, or Online = GCash / Maya / bank transfer / card with a reference number)
 *   payments/{pushId}  no (PAY-000001), item, cat, rate_id, amount, tendered, change, method (Cash | Online), channel, ref,
 *                      mid (member id or ''), wid (walk-in id or group id or ''), wids (all walk-in ids), grp, payer, status (paid | void),
 *                      note, at, by, prev_exp, new_exp, prev_type (membership renewal undo data),
 *                      void_at, void_by, void_reason,
 *                      mock (1 = test payment from the app, no real money; 0 otherwise), req (app request code FSR-..., or '')
 * The amount always comes from the Rates page, never from what the staff member types.
 * ===================================================================== */

/** All payments keyed by id, newest first. */
function payments_all(): array
{
    $rows = fetch('payments');
    $out = [];
    foreach ($rows as $id => $p) {
        if (is_array($p) === false) {
            continue;
        }
        $p['id'] = (string)$id;
        $p['no'] = (string)pick($p, 'no', '');
        $p['item'] = (string)pick($p, 'item', '');
        $p['cat'] = (string)pick($p, 'cat', '');
        $p['amount'] = (int)pick($p, 'amount', 0);
        $p['tendered'] = (int)pick($p, 'tendered', 0);
        $p['change'] = (int)pick($p, 'change', 0);
        $p['mid'] = (string)pick($p, 'mid', '');
        $p['wid'] = (string)pick($p, 'wid', '');
        $p['method'] = (string)pick($p, 'method', 'Cash');
        $p['channel'] = (string)pick($p, 'channel', '');
        $p['ref'] = (string)pick($p, 'ref', '');
        $p['payer'] = (string)pick($p, 'payer', '');
        $p['status'] = (string)pick($p, 'status', 'paid');
        $p['note'] = (string)pick($p, 'note', '');
        $p['at'] = (int)pick($p, 'at', 0);
        $p['by'] = (string)pick($p, 'by', '');
        $p['mock'] = empty($p['mock']) ? 0 : 1;
        $p['req'] = (string)pick($p, 'req', '');
        $out[(string)$id] = $p;
    }
    krsort($out, SORT_STRING);
    return $out;
}

function valid_payment_id(string $id): int
{
    return preg_match('/^[A-Za-z0-9_\-]{1,40}$/', $id) === 1 ? 1 : 0;
}

function payment_next_no(array $all): string
{
    $max = 0;
    foreach ($all as $p) {
        if (preg_match('/^PAY-(\d+)$/', (string)$p['no'], $x) === 1 && (int)$x[1] > $max) {
            $max = (int)$x[1];
        }
    }
    return 'PAY-' . str_pad((string)($max + 1), 6, '0', STR_PAD_LEFT);
}

/**
 * Save a payment. $d keys: item, cat, rate_id, amount, tendered, mid, wid, payer, method (Cash | Online),
 * channel, ref, prev_exp, new_exp, prev_type, mock, req (optional ones may be left out). Returns the new payment id.
 * "by" is the signed-in staff member, or "app-auto" when api_confirm.php records it (no session).
 */
function payment_record(array $d): string
{
    $no = payment_next_no(payments_all());
    $amount = (int)$d['amount'];
    $online = ((string)pick($d, 'method', 'Cash') === 'Online');
    $tendered = $online ? $amount : (int)$d['tendered'];
    $ref = db()->getReference('payments')->push([
        'no' => $no,
        'item' => (string)$d['item'],
        'cat' => (string)$d['cat'],
        'rate_id' => (string)pick($d, 'rate_id', ''),
        'amount' => $amount,
        'tendered' => $tendered,
        'change' => $tendered - $amount,
        'method' => $online ? 'Online' : 'Cash',
        'channel' => $online ? (string)pick($d, 'channel', '') : '',
        'ref' => $online ? (string)pick($d, 'ref', '') : '',
        'mid' => (string)pick($d, 'mid', ''),
        'wid' => (string)pick($d, 'wid', ''),
        'wids' => (string)pick($d, 'wids', ''),
        'grp' => (string)pick($d, 'grp', ''),
        'payer' => (string)pick($d, 'payer', ''),
        'status' => 'paid',
        'note' => '',
        'at' => time(),
        'by' => actor_label(),
        'prev_exp' => (string)pick($d, 'prev_exp', ''),
        'new_exp' => (string)pick($d, 'new_exp', ''),
        'prev_type' => (string)pick($d, 'prev_type', ''),
        'void_at' => 0,
        'void_by' => '',
        'void_reason' => '',
        'mock' => empty($d['mock']) ? 0 : 1,
        'req' => (string)pick($d, 'req', ''),
    ]);
    audit('payment.create', $no, (string)$d['item'] . ' · ' . peso($amount));
    return $ref->getKey();
}

/** Printable receipt body (shown inside a pop-up). */
function payment_receipt_html(array $p): string
{
    $h = '<div class="rcpt">';
    $h .= '<div class="rc-t">' . e(cfg('gym_name')) . '</div>';
    $h .= '<div class="rc-s">Payment receipt</div>';
    if ($p['status'] === 'void') {
        $h .= '<div class="rc-void">VOID</div>';
    }
    $h .= '<div class="rc-r"><span>Receipt no.</span><b>' . e($p['no']) . '</b></div>';
    $h .= '<div class="rc-r"><span>Date</span><b>' . e(date('M j, Y g:i A', $p['at'])) . '</b></div>';
    $h .= '<div class="rc-r"><span>Received from</span><b>' . e($p['payer']) . '</b></div>';
    if ($p['mid'] !== '') {
        $h .= '<div class="rc-r"><span>Member ID</span><b>' . e($p['mid']) . '</b></div>';
    }
    if ($p['wid'] !== '') {
        $h .= '<div class="rc-r"><span>' . (strpos($p['wid'], 'GRP-') === 0 ? 'Group' : 'Walk-in ID') . '</span><b>' . e($p['wid']) . '</b></div>';
    }
    $h .= '<hr><div class="rc-r"><span>' . e($p['cat']) . ' · ' . e($p['item']) . '</span><b>' . peso($p['amount']) . '</b></div><hr>';
    if ($p['method'] === 'Online') {
        $h .= '<div class="rc-r"><span>Paid online' . ($p['channel'] !== '' ? ' (' . e($p['channel']) . ')' : '') . '</span><b>' . peso($p['amount']) . '</b></div>';
        $h .= '<div class="rc-r"><span>Reference no.</span><b>' . e($p['ref']) . '</b></div>';
        if ($p['mock'] === 1) {
            $h .= '<div class="rc-n">Test payment: no real money</div>';
        }
    } else {
        $h .= '<div class="rc-r"><span>Cash received</span><b>' . peso($p['tendered']) . '</b></div>';
        $h .= '<div class="rc-r"><span>Change</span><b>' . peso($p['change']) . '</b></div>';
    }
    $h .= '<div class="rc-r"><span>Received by</span><b>' . e($p['by']) . '</b></div>';
    if ($p['note'] !== '') {
        $h .= '<div class="rc-n">' . e($p['note']) . '</div>';
    }
    $h .= '<div class="rc-n">Thank you!</div></div>';
    return $h;
}
