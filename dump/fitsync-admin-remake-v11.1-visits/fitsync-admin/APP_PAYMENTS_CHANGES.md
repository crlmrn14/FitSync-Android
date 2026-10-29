# App payments (Batch 2): confirm membership payments made in the app

Copy these files over the same paths in fitsync-admin (config.php is NOT touched):

  NEW      apppayments.php, api_confirm.php, APP_PAYMENTS_CHANGES.md
  CHANGED  includes/flows.php, includes/payments.php, includes/layout.php, payments.php

## What the app writes (already done by the app)
requests/{FSR-XXXXXXXX}: uid, plan, rateId, status="pending", createdAt (ms), source="app", mock=true, method="Online",
channel="GCash"|"Maya", ref="MOCK-GC-...", amountShown (display only). Also users/{uid}.membershipRequestStatus="pending" and
membershipRequestPlan. Old QR receipts (no method) are untouched and still go through requests.php.

## What you must set up
- config.php: 'auto_confirm_mock' must be false on the live site (automatic confirm is off when the line is missing).
  The phone writes the request itself, so "mock" cannot be trusted for real money. Only a local DEMO copy on its own demo
  Firebase project may turn it on: it also needs 'auto_confirm_mock_project' => '<that project's project_id>'.
  The live Firestore rules refuse a request with mock = true from a member account.
- api_confirm.php must be reachable by the phone over HTTPS (with 'force_https' on, a plain http call is redirected and a POST is lost).

## 1. App payments page (apppayments.php, menu: "App payments")
- Lists only source=app + method=Online requests, newest first. Chips: Pending (default), Paid, Rejected, All (with counts).
- Columns: code + time, member (name + ID), plan, amount (from Rates), channel + ref + TEST pill, status, actions.
- Pending rows: Confirm (styled data-ask prompt) and Reject (pop-up with a required reason, like Void on Payments).
- A pending row shows a red warning (the row is never hidden) when the member is missing or inactive, the plan is not a Gym rate,
  or amountShown differs from the current Rates price.
- members(), gym_rates() and the requests list are read once per page, not per row.
- Staff and admins can both confirm / reject (same as requests.php). POST + require_post() + csrf_field(), valid_pass_code(),
  everything printed with e().

## 2. app_payment_confirm($code)  (includes/flows.php)
Runs inside with_scan_lock() and loads the request again inside the lock. In order:
1. app payment (source app + method Online) and still pending
2. member exists and is active, rate is a Gym rate (channel must be one of pay_channels(), ref must not be empty)
3. amount = Rates price (never amountShown)
4. newExp = later of (current exp, today) + rate days  (same rule as requests.php; an expired member counts from today)
5. refuse if a PAID payment already has the same ref (case-insensitive)
6. payment_record(): method Online, channel, ref, rate, member, prev_exp, new_exp, prev_type, mock, req (the FSR code)
7. request: status=paid, paidAt (ms), amount, paymentId, newExp, checkedIn=false
8. member_plan_set(), then membershipRequestStatus + membershipRequestPlan removed from the user (field-path remove(), else set null)
9. notify_member("Payment received"), audit('apppay.confirm', ...). The member is NOT checked in. No 24-hour expiry for app payments.
Returns ['ok', 'message', 'http', 'newExp', 'payId', 'partial'].

## 3. app_payment_reject($code, $reason)
Pending app payments only: status=cancelled, cancelledAt (ms), cancelReason; the same two user fields removed; member notified;
audit('apppay.reject'). No payment row. The reason is required.

## 4. Payments page
- The Amount column now shows the method under the amount: "Cash" or "Online · GCash", plus a TEST pill when mock = 1.
- Receipt: "Test payment: no real money" for mock payments. Totals still count them. Void works as before.
- payments/{id} has two new optional keys: mock (1/0) and req (request code, or ''). payments_all() normalises both
  (old rows read as mock 0, req ''). payment_record() stores them; old callers need no change.
- payment_record() now writes "by" with actor_label(): the staff name, or "app-auto" when there is no session.
  audit() in bootstrap.php is an empty stub (the audit log was removed), so it was not changed; the actor is put in the audit detail text.

## 5. api_confirm.php (called by the phone right after the mock payment)
POST JSON {"code": "FSR-XXXXXXXX", "idToken": "<Firebase ID token>"}  ->  JSON {"ok", "message", "newExp": "yyyy-MM-dd"} only.
- No admin session and no CSRF token: it loads includes/bootstrap.php only (login is enforced by layout.php, which is not loaded).
  Any session bootstrap opens is dropped, no cookie is sent, and a staff cookie is never used.
- The token is checked with Identity Toolkit accounts:lookup (cURL, cfg('web_api_key')); the returned localId is the caller.
- Continues only if ALL are true: cfg('auto_confirm_mock') === true, cfg('auto_confirm_mock_project') equals the project_id of the service account JSON, request exists + pending + source app + mock true,
  request.uid === localId, created within the last 10 minutes (and not more than 2 minutes in the future).
  Real (mock = false) payments are never auto-confirmed.
- Then calls app_payment_confirm(). A repeat call for a request that is already paid answers 200 "already confirmed" with the same newExp.
- Status codes: 200 ok, 400 bad input, 401 bad/expired token, 403 wrong account / not a test payment / auto-confirm off / disabled account,
  404 not found, 405 not POST, 409 cancelled or not payable (e.g. reference already used), 413 too big, 422 too old or member/plan problem,
  500 server error (generic text), 502 Google could not be reached. Every refusal is logged with error_log (never the token).
- Staff Confirm / Reject on apppayments.php stay as the fallback.

## Checked (in a test copy with an in-memory database and a stub token server)
Confirm once = one payment, also when the API and staff confirm at the same moment (10 parallel calls: 1 payment).
Wrong uid, non-mock, too-old and cancelled requests are refused. An expired member counts from today. Reject clears the two pending fields.
Old QR receipts still open on requests.php and are refused by the app-payment code. Void on a mock payment restores the membership.
