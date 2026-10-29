<?php
declare(strict_types=1);

/**
 * Tiny SMTP mailer (no Composer). Used only to email 2-step verification codes.
 * Configure the 'mail' block in config.php. For Gmail use smtp.gmail.com, port 587, secure 'tls'
 * and an App Password (Google Account > Security > 2-Step Verification > App passwords).
 */
function smtp_read($fp): array
{
    $code = 0; $text = '';
    while (($line = fgets($fp, 1024)) !== false) {
        $text .= $line;
        $code = (int)substr($line, 0, 3);
        if (isset($line[3]) && $line[3] === ' ') break;     // last line of the reply
    }
    return [$code, trim($text)];
}

function smtp_cmd($fp, string $cmd, array $expect): void
{
    fwrite($fp, $cmd . "\r\n");
    [$c, $t] = smtp_read($fp);
    if (!in_array($c, $expect, true)) throw new RuntimeException('SMTP error ' . $c . ' after ' . strtok($cmd, ' ') . ': ' . $t);
}

function mail_configured(): bool
{
    $m = (array)cfg('mail');
    return !empty($m['host']) && !empty($m['user']) && !empty($m['pass']);
}

function send_mail(string $to, string $subject, string $text, string $html): bool
{
    // Header-injection guard: one clean address, no line breaks anywhere in headers.
    if (!filter_var($to, FILTER_VALIDATE_EMAIL) || preg_match('/[\r\n]/', $to . $subject)) return false;
    $m = (array)cfg('mail');
    $fromAddr = (string)($m['from'] ?? $m['user'] ?? '');
    $fromName = preg_replace('/[\r\n"]/', '', (string)($m['from_name'] ?? 'FitSync Admin'));
    if (!filter_var($fromAddr, FILTER_VALIDATE_EMAIL)) $fromAddr = 'no-reply@localhost.localdomain';

    $bound = 'fs_' . bin2hex(random_bytes(8));
    $headers = [
        'Date: ' . date('r'),
        'From: ' . mb_encode_mimeheader($fromName, 'UTF-8') . ' <' . $fromAddr . '>',
        'To: <' . $to . '>',
        'Subject: ' . mb_encode_mimeheader($subject, 'UTF-8'),
        'Message-ID: <' . bin2hex(random_bytes(10)) . '@fitsync>',
        'MIME-Version: 1.0',
        'Content-Type: multipart/alternative; boundary="' . $bound . '"',
    ];
    $body = "--$bound\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
          . chunk_split(base64_encode($text))
          . "--$bound\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n"
          . chunk_split(base64_encode($html))
          . "--$bound--\r\n";

    try {
        if (!mail_configured()) {
            // No SMTP set up: fall back to PHP's mail() (works on a configured server, usually not on XAMPP).
            $extra = array_values(array_filter($headers, fn($h) => !preg_match('/^(To|Subject):/', $h)));   // mail() adds To/Subject itself
            return @mail($to, mb_encode_mimeheader($subject, 'UTF-8'), $body, implode("\r\n", $extra));
        }
        $host = (string)$m['host'];
        $port = (int)($m['port'] ?? 587);
        $secure = strtolower((string)($m['secure'] ?? 'tls'));
        $ctx = stream_context_create(['ssl' => ['verify_peer' => true, 'verify_peer_name' => true, 'peer_name' => $host]]);
        $fp = @stream_socket_client(($secure === 'ssl' ? 'ssl://' : 'tcp://') . $host . ':' . $port, $en, $es, 15, STREAM_CLIENT_CONNECT, $ctx);
        if (!$fp) throw new RuntimeException("SMTP connect failed: $es");
        stream_set_timeout($fp, 15);
        [$c] = smtp_read($fp);
        if ($c !== 220) throw new RuntimeException('SMTP greeting ' . $c);
        $me = 'fitsync.local';
        smtp_cmd($fp, "EHLO $me", [250]);
        if ($secure === 'tls') {
            smtp_cmd($fp, 'STARTTLS', [220]);
            if (!stream_socket_enable_crypto($fp, true, STREAM_CRYPTO_METHOD_TLS_CLIENT)) throw new RuntimeException('STARTTLS failed');
            smtp_cmd($fp, "EHLO $me", [250]);
        }
        smtp_cmd($fp, 'AUTH LOGIN', [334]);
        smtp_cmd($fp, base64_encode((string)$m['user']), [334]);
        smtp_cmd($fp, base64_encode((string)$m['pass']), [235]);
        smtp_cmd($fp, 'MAIL FROM:<' . $fromAddr . '>', [250]);
        smtp_cmd($fp, 'RCPT TO:<' . $to . '>', [250, 251]);
        smtp_cmd($fp, 'DATA', [354]);
        fwrite($fp, preg_replace('/^\./m', '..', implode("\r\n", $headers) . "\r\n\r\n" . $body) . "\r\n.\r\n");
        [$c, $t] = smtp_read($fp);
        if ($c !== 250) throw new RuntimeException('SMTP DATA rejected: ' . $t);
        smtp_cmd($fp, 'QUIT', [221]);
        fclose($fp);
        return true;
    } catch (Throwable $t) {
        error_log('[FitSync] mail failed: ' . $t->getMessage());
        return false;
    }
}

/* =====================================================================
 * 2-step verification helpers (email code + "trust this device")
 * ===================================================================== */
function twofa_enabled(): bool
{
    return (bool)(cfg('twofa_enabled') ?? true);
}

/** e***********@gmail.com */
function mask_email(string $email): string
{
    [$u, $d] = array_pad(explode('@', $email, 2), 2, '');
    return ($u === '' ? '' : $u[0]) . str_repeat('*', max(3, strlen($u) - 1)) . '@' . $d;
}

function trusted_cookie_name(): string
{
    return 'fitsync_td';
}

function is_trusted_device(string $email): bool
{
    $tok = (string)($_COOKIE[trusted_cookie_name()] ?? '');
    if (!preg_match('/^[a-f0-9]{64}$/', $tok)) return false;
    $r = db()->getReference('trusted/' . hash('sha256', $tok))->getValue();
    return is_array($r) && hash_equals(strtolower((string)($r['email'] ?? '')), strtolower($email)) && (int)($r['exp'] ?? 0) > time();
}

function trust_this_device(string $email): void
{
    $days = (int)(cfg('twofa_trust_days') ?: 30);
    $tok = bin2hex(random_bytes(32));
    $exp = time() + $days * 86400;
    db()->getReference('trusted/' . hash('sha256', $tok))->set(['email' => strtolower($email), 'exp' => $exp, 'at' => time(), 'ip' => client_ip()]);
    setcookie(trusted_cookie_name(), $tok, [
        'expires' => $exp, 'path' => '/', 'secure' => is_https(), 'httponly' => true, 'samesite' => 'Strict',
    ]);
}

/** Create a fresh 6-digit code in $_SESSION['pending'] and email it. Returns false if the email could not be sent. */
function twofa_issue(string $email): bool
{
    $code = str_pad((string)random_int(0, 999999), 6, '0', STR_PAD_LEFT);
    $p = &$_SESSION['pending'];
    $p['hash'] = hash_hmac('sha256', $code, (string)($p['salt'] ?? ''));
    $p['exp'] = time() + 600;
    $p['sent'] = time();
    $p['resends'] = ($p['resends'] ?? -1) + 1;
    $gym = (string)cfg('gym_name');
    $text = "Your $gym FitSync Admin verification code is $code.\n\nIt expires in 10 minutes. Never share this code with anyone - staff will never ask for it.\n\nIf you did not try to sign in, change your password.";
    $html = '<div style="font-family:Arial,sans-serif;background:#0A0A0A;padding:28px"><div style="max-width:420px;margin:auto;background:#171717;border-radius:16px;padding:28px;color:#fff;text-align:center">'
          . '<div style="font-size:13px;letter-spacing:2px;color:#9b9b9b;text-transform:uppercase">' . e($gym) . ' · FitSync Admin</div>'
          . '<h2 style="margin:10px 0 4px">2-Step Verification</h2><p style="color:#9b9b9b;margin:0 0 18px">Enter this code to finish signing in</p>'
          . '<div style="font-size:38px;font-weight:800;letter-spacing:10px;color:#0A0A0A;background:#FFE600;border-radius:12px;padding:14px 0">' . $code . '</div>'
          . '<p style="color:#9b9b9b;font-size:13px;margin-top:18px">Expires in 10 minutes. Never share this code with anyone.</p></div></div>';
    $ok = send_mail($email, "$code is your $gym verification code", $text, $html);
    if (!empty(cfg('twofa_dev_log')) && is_local()) error_log("[FitSync] DEV 2-step code for $email: $code");
    return $ok || (!empty(cfg('twofa_dev_log')) && is_local());
}
