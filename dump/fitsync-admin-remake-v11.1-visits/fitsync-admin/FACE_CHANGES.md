# Face recognition check-in

Members who have a profile picture in the app can be checked in by the camera at the desk. A recognised face
is checked in instantly (or after one tap, see "Modes and settings").

Copy the files in this zip over the same paths in fitsync-admin. No Composer, no cloud service, and no
config.php edits are needed (every new setting is optional).

  NEW      facecheckin.php   camera page for the front desk (sidebar: Face check-in)
           faces.php         admin page: enrol / re-enrol / delete Face ID, record consent
           face_match.php    recognises a face and checks the member in (server side)
           face_enroll.php   saves / deletes a member's face template (admin only)
           face_photo.php    lets the browser read a member's profile picture through this site
           includes/faces.php, assets/face.js, assets/face-api.min.js, assets/models/*
  CHANGED  includes/bootstrap.php   process_scan() got a "check-in only" mode; faces.php is loaded
           includes/layout.php      sidebar item "Face check-in"
           checkins.php             "Face check-in" button
           assets/style.css         styles for the new pages

## Setup (5 minutes)
1. Copy the files. Open **Face check-in > Manage Face ID** (admin only).
2. For each member: press **Record consent** after they agree (or let the app save `faceConsent: true` on their profile).
3. Press **Enrol** on a row, or **Enrol all ready**. The browser reads the profile picture and the site stores 128 numbers.
4. At the desk open **Face check-in > Start camera**. Needs HTTPS or localhost (same as QR scanning).

## How it works
- The browser (face-api.js, models bundled in assets/models, MIT licence) turns a face into 128 numbers.
- Those numbers are sent to the server, which compares them with the enrolled ones. Templates never go to the browser.
- A match needs: distance <= 0.45, at least 0.06 better than the next closest member, and 3 clear frames in a row.
- The normal rules still apply: active account, valid plan, gym open, capacity. The reason is shown if refused.
- Face check-in only checks people IN. Check-out stays on the QR (otherwise standing at the camera would check you out).
- The check-in record gets `via: "face"`.

## Modes and settings (optional lines you can add to config.php; defaults shown)
    face_auto            true   instant check-in. false = the desk sees the member's photo and presses Check in
    face_threshold       0.45   lower = stricter. If real members are often "not recognised" try 0.50
    face_margin          0.06   how much better than the runner-up the match must be
    face_require_consent true   only enrol / recognise members whose consent is recorded
    face_photo_fields    [...]  field(s) of users/{uid} holding the profile picture
    face_photo_hosts     []     extra hosts the picture may be downloaded from

## Things you must check
1. **Profile picture field.** I could not see the app's code, so the site looks for the picture in
   photoUrl, photoURL, profilePhotoUrl, profilePictureUrl, profilePicture, profilePic, profileImage, profileImageUrl,
   avatarUrl, avatar, imageUrl, image, photo. If your app uses another name, set `face_photo_fields`.
   The value may be a download link (Firebase Storage links work), a data: URI, or base64.
2. **firestore.rules.** Members may only update firstName, lastName, region, province, city, barangay, updatedAt.
   If the app writes the picture field itself, add it to that list (and `faceConsent` if the app records consent).
3. **Consent and privacy.** A face template is biometric data: sensitive personal information under the Data Privacy
   Act (RA 10173). Get consent, say what it is used for, keep it to the gym. Withdrawing consent here deletes the template.
4. **Spoofing.** There is no liveness check: a clear photo of a member shown to the camera can be recognised.
   Keep the camera where staff can see it, or set `face_auto` to false so the desk compares the live face with the photo.
5. **Matching quality** depends on the picture: one clear, front-facing face. The page reports "No face found",
   "More than one face" or "too small" per member; those members keep using the QR.
6. The first time the camera page opens it loads ~7 MB of models (the browser caches them afterwards).
   Staff stay signed in while the page is open; the usual 30-minute idle / 8-hour limits still apply.
7. assets/models has its own .htaccess so Apache can serve the model .json files (the main one blocks .json).

## Tested
Real Chromium with a fake camera, under the site's Content-Security-Policy: the models load, a profile picture was
enrolled through faces.php, and the camera recognised the member and checked them in (instant and confirm modes).
Also checked: unknown faces, in-between (look-alike) probes, expired plans, repeat probes (no check-out, no duplicate),
consent withdrawal, staff vs admin permissions, bad CSRF, malformed templates and blocked picture hosts.
The tests ran against a local stand-in database, not your Firebase project, so try one real member first.
