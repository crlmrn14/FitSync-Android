# Appearance (site theme)

New admin-only page: **Appearance** (`appearance.php`, last item in the menu). It is the theme editor from
`FitSync Admin · Appearance.html`, working the same way: theme list, live preview, Background / Buttons / Colors /
Extras tabs, background image upload with automatic colors, readability warnings, review-and-apply dialog,
add / rename / delete custom themes, restore built-in themes.

What is new compared with the mock-up: it is saved and it applies to the real site.

* **Applying a theme** restyles every admin page for everyone (sidebar, page color/gradient/stripes/image, panels,
  accent, buttons shape/filled/outline, seasonal ambience, sidebar animation, New Year countdown). Other signed-in users
  see it within a minute.
* **Custom themes and removed built-ins** are remembered (Firestore/RTDB document `settings/theme`).
* **Background pictures** are stored as files in `assets/theme/` (re-encoded as JPEG; the folder must be writable by
  PHP). Unused pictures are deleted automatically.
* **The sign-in page follows the theme too** (`login.php`): its panel, accent, buttons, background and seasonal ambience.
* The default FitSync theme outputs no extra CSS, so the site looks exactly as before until a theme is applied.

Files
* `appearance.php`, `assets/appearance.js`, `assets/appearance.css` - the editor (CSS is scoped to `#ap`).
* `includes/theme.php` - validation, storage, and the CSS/markup used by every page.
* `assets/theme.css` - seasonal ambience; `assets/app.js` - New Year countdown.
* `includes/layout.php` - loads the live theme, adds the Appearance menu item (admins only).
