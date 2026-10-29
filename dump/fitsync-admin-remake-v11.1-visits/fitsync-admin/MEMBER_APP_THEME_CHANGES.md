# Appearance: Member app theme (CMS for the Android app)

Appearance now has an **Admin site | Member app** switch at the top.

* **Member app** uses the same theme list and editor, with a phone preview. Only what the app can show is offered:
  page / card / accent / button / secondary / text colors, background (color, gradient, stripes, built-in picture or
  your own picture + darken), button shape and style. Sidebar, blur, seasonal ambience and sidebar animation stay website-only.
* **Review and apply > Publish to app** writes the Firestore document `settings/appTheme`. The app listens to it live:
  open apps re-skin immediately, closed apps pick it up on the next start. No app update is needed.
* The two sides are independent: applying to the app does not change the website and vice versa.
  The FitSync (original) theme turns the app back to its built-in look (`on = false`).
* Uploaded pictures are shrunk on the server (max 1280 px, JPEG under ~500 KB) because they travel inside the document.

## Files
CHANGED  appearance.php, includes/theme.php, assets/appearance.js, assets/appearance.css, firestore.rules
NEW      this note

## You must do once
1. Publish `firestore.rules` (new rule: `settings/appTheme` readable by everyone, write only by the website).
2. config.php must have `'database' => 'firestore'` (the app reads Firestore).
3. Rebuild the app from src_6 (AndroidManifest, layouts, styles and Java were updated, see the app notes).

## Stored data
settings/theme.appApplied  what the admin sees as "Live in the app"
settings/appTheme          what the app reads: on, v, name, page, card, btn, btnt, sec, acc, txt, bg, gal, img, dim, shape, fill
