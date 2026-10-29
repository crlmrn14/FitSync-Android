# Customer flows: walk-in remake, app receipts, cash / online payments

## Copy these files over the same paths in fitsync-admin (config.php is NOT touched)
  NEW      checkin.php, requests.php, includes/flows.php, FLOWS_CHANGES.md
  CHANGED  walkins.php, checkins.php, payments.php, includes/bootstrap.php, includes/layout.php,
           includes/walkin.php, includes/payments.php, firestore.rules, README.md
  DELETE   audit.php   (and the old nested fitsync-admin/fitsync-admin folder if it is still there)
  Then publish firestore.rules in the Firebase console (Firestore > Rules) so the app can create receipts.

## The four cases
1. Member WITH the app    : app creates an unpaid QR receipt -> staff scan it on Check-ins -> requests.php opens
                            -> cash or online -> membership renewed + member checked in automatically.
2. Member WITHOUT the app : staff register them (Members > Add) and take payment on Payments (cash / online,
                            "check the member in after paying" is ticked) -> checked in. Their member QR works every visit.
3. Non-member (app or not): Walk-ins > + New walk-in: name, phone, number of people, cash / online (ONE combined payment).
                            A window shows one QR per person. Each person scans their own QR with the PHONE CAMERA
                            (opens checkin.php, no app, no login) -> checked in, timer starts.
                            Staff can scan a printed ticket on Check-ins instead (works for people without a phone).
4. Groups                 : same as 3. One payment, one pass and one QR each, so every check-in is recorded per person.

Check-out: members choose in the app (or staff scan their QR). Walk-ins end when their time ends or staff press Stop.
Everyone still inside is checked out at closing time (the "hours" setting on Overview, e.g. 10:00 PM).

## Payments
Cash, or Online (GCash / Maya / Bank transfer / Card) with a REFERENCE NUMBER. There is no payment gateway: staff check that
the money arrived, then type the reference. A reference number can only be used once. Receipts show the method.
Voiding a walk-in payment cancels the passes that were not used yet.

## What you must set up
- config.php: add   'public_url' => 'https://your-address/fitsync-admin',   (optional line)
  Phones open this address from the QR. On a local PC use its Wi-Fi address (http://192.168.x.x/fitsync-admin) and set
  'force_https' => false while testing; for real use put the site on HTTPS. If it is not set, the QR uses the address staff
  are browsing, and the walk-in window warns when that is "localhost" (a phone cannot open localhost).
- Optional:  'walkin_max_group' => 10,

## Needs a change in the Android app (website side is ready)
When a member taps "Pay membership", the app must write ONE document and show its code as a QR:
  collection  requests          document id  FSR-XXXXXXXX   (FSR- + 8 characters A-Z / 0-9, random)
  fields      uid        = the signed-in user's uid (same as the users/{uid} document id)
              plan       = the plan name exactly as on the Rates page, e.g. "1 Month"   (or rateId = the rate id)
              status     = "pending"
              createdAt  = milliseconds since 1970
The price is NEVER taken from the app: the website uses the Rates page. When staff collect payment the website sets
status = "paid" (also paidAt, amount, paymentId, newExp, checkedIn), so the app can listen to that document and show "Paid".
Receipts older than 24 hours are refused. firestore.rules already allows the app to create and read its own receipts.

## Also fixed / changed
- payments.php (the page) and includes/payments.php were never loaded by the site. They are now, and Payments is in the menu.
- Renewing a membership wrote to members/{id}; it now writes users/{uid}: membershipType + membershipExp (what members() and the
  app read). Voiding restores them there too.
- The shared walk-in QR (FS-WALKIN) and backup QRs are gone from the walk-in page. An old printed FS-WALKIN QR still opens the desk.
- Walk-in statuses: ready (paid, not scanned) -> running -> paused -> done. Paid-but-never-scanned passes expire the next day.
