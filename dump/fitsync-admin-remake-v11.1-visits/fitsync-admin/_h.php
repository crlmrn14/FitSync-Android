<?php
function e($s){return htmlspecialchars((string)$s,ENT_QUOTES);} function csrf_field(){return '<input type="hidden" name="csrf" value="x">';}
function mask_email($m){[$u,$d]=explode('@',$m);return $u[0].str_repeat('*',max(3,strlen($u)-1)).'@'.$d;} function cfg($k){return 30;} function is_local(){return false;}
$pending = ($_GET['p'] ?? '1')==='1' ? ['email'=>'admin@gmail.com','sent'=>time(),'resends'=>0] : null;
$error = $_GET['err'] ?? ''; $info=''; $wait=20; $canResend=true;
?><!DOCTYPE html><html><head><meta charset="utf-8"><link rel="stylesheet" href="assets/style.css"><link rel="stylesheet" href="assets/mfa.css"></head><body>
<section class="login"><div class="hero"></div><div class="fw"><form><h1>Sign <em>in</em></h1><div class="pw-row"><label>Password</label><a class="forgot" href="#" data-open="fp1">Forgot password?</a></div><input id="password" type="password"><button class="btn w" id="login-btn">Log in</button></form></div></section>
<?php require 'includes/mfa_modal.php'; if($pending): ?><form method="post" id="otp-cancel" hidden></form><form id="otp-resend-form" hidden></form><?php endif; ?>
<script src="assets/mfa.js"></script></body></html>
