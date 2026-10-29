# Appearance (theme) feature

Copy these files over the same paths in fitsync-admin (config.php is NOT touched):

  NEW      appearance.php, theme_bg.php, includes/theme.php, includes/uploads/.htaccess,
           assets/appearance.js
  CHANGED  includes/layout.php (3 small hooks), assets/style.css (new block added at the end), .gitignore

## Appearance (admin only) - sidebar: Appearance
- Background: Color / Gradient / Stripes / Picture. Upload a picture (JPG, PNG, WebP); it is resized in the
  browser, then re-saved by the server (GD) at max 1920 px. Darken and blur sliders. The page, card and
  accent colors are picked from the picture and can be changed by hand.
- Colors (6), button shape and style, and 4 quick looks (Bright Fitness, Halloween, Christmas, New Year).
- Nothing changes until "Apply theme". The new look then shows for everyone who signs in.
- "Remove saved picture" and "Restore original look" are at the bottom of the page.

## Where things are stored
- Firestore  settings/theme  (colors, picture file name, options). Server-only (the existing catch-all rule).
- includes/uploads/theme-bg-<hash>.jpg  the picture. Blocked from direct access; theme_bg.php serves it to signed-in users.
- The web server needs write access to includes/uploads.

## What stays the same
- While the theme is the original look, no extra CSS is sent: every page is identical to before
  (only the Appearance link is added to the admin sidebar).
- With a custom theme, only colors, background and button shape change. Red delete/void buttons, error toasts,
  yellow warning pills and the low-stock bars keep their meaning colors.
- The sign-in page and the Android app are not affected.
- Text that cannot be read (text color too close to page, cards or sidebar) is refused when applying.
