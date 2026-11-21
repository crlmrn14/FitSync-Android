package com.example.fitsync.ui.profile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.IdRes;
import androidx.core.widget.ImageViewCompat;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.HomeShapes;

/**
 * Looks of the Profile details screen. Everything that has a colour or a border is built here (not in the
 * layout) so it follows the admin theme through AppSkin, like the Home dashboard and the Plans tab.
 */
final class ProfileUi {

    static final int TAB_PERSONAL = 0;
    static final int TAB_ADDRESS = 1;
    static final int TAB_FACE = 2;

    private ProfileUi() { }

    private static int token(Activity a, @ColorRes int res) {
        return HomeShapes.token(a, res);
    }

    private static <T extends View> T v(Activity a, @IdRes int id) {
        return a.findViewById(id);
    }

    /** Backgrounds and tints that do not change while the screen is open. Call once. */
    static void style(Activity a) {
        int surface = token(a, R.color.fs_surface);
        int surface2 = token(a, R.color.fs_surface2);
        int line = token(a, R.color.fs_line);
        int yellow = token(a, R.color.fs_yellow);
        int muted = token(a, R.color.fs_muted);
        int text = token(a, R.color.fs_text);

        // Title: "PROFILE" in the text colour, "DETAILS" in yellow
        TextView title = v(a, R.id.titleText);
        SpannableStringBuilder t = new SpannableStringBuilder(a.getString(R.string.pd_title_a));
        t.append(' ');
        int from = t.length();
        t.append(a.getString(R.string.pd_title_b));
        t.setSpan(new ForegroundColorSpan(yellow), from, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(t);

        // Back button
        View back = v(a, R.id.backButton);
        back.setBackground(HomeShapes.round(a, surface, 14, 1, line));
        ImageViewCompat.setImageTintList((ImageView) back, ColorStateList.valueOf(text));

        // Avatar
        View frame = v(a, R.id.avatarFrame);
        frame.setBackground(HomeShapes.round(a, surface, 24, 1.5f, yellow));
        ImageView photo = v(a, R.id.identityPhoto);
        photo.setBackground(HomeShapes.round(a, surface, 24));
        photo.setClipToOutline(true);
        ImageViewCompat.setImageTintList(v(a, R.id.identityPlaceholder), ColorStateList.valueOf(muted));

        // Member ID chip
        v(a, R.id.memberIdChip).setBackground(HomeShapes.round(a, surface2, 99));
        ImageViewCompat.setImageTintList(v(a, R.id.memberIdCopyIcon), ColorStateList.valueOf(muted));
        ((TextView) v(a, R.id.memberIdInput)).setTextColor(text);

        // Cards
        card(a, R.id.nameCard, false);
        card(a, R.id.addressCard, false);
        card(a, R.id.accountCard, false);
        card(a, R.id.faceCard, false);
        card(a, R.id.consentCard, false);

        // Pills
        View locked = v(a, R.id.lockedPill);
        locked.setBackground(HomeShapes.round(a, surface2, 99));
        ImageViewCompat.setImageTintList(v(a, R.id.lockedIcon), ColorStateList.valueOf(muted));
        ((TextView) v(a, R.id.lockedText)).setTextColor(muted);
        unsaved(a, R.id.nameUnsavedPill);
        unsaved(a, R.id.addressUnsavedPill);

        // Photo box: dashed rounded frame, the picture is clipped to the same shape
        GradientDrawable box = HomeShapes.round(a, surface2, 28, 1.5f, line);
        box.setStroke(Math.max(1, HomeShapes.px(a, 1.5f)), line, HomeShapes.px(a, 6), HomeShapes.px(a, 5));
        v(a, R.id.photoBox).setBackground(box);
        ImageView picture = v(a, R.id.profilePhotoView);
        picture.setBackground(HomeShapes.round(a, surface2, 28));
        picture.setClipToOutline(true);
        ImageViewCompat.setImageTintList(v(a, R.id.photoPlaceholder), ColorStateList.valueOf(muted));
    }

    private static void card(Activity a, @IdRes int id, boolean editing) {
        int yellow = token(a, R.color.fs_yellow);
        int line = token(a, R.color.fs_line);
        v(a, id).setBackground(HomeShapes.round(a, token(a, R.color.fs_surface), 22,
                editing ? 1.5f : 1, editing ? yellow : line));
    }

    private static void unsaved(Activity a, @IdRes int id) {
        int yellow = token(a, R.color.fs_yellow);
        TextView pill = v(a, id);
        pill.setBackground(HomeShapes.round(a, HomeShapes.alpha(yellow, 0.16f), 99));
        pill.setTextColor(yellow);
    }

    /** Selected tab: yellow text and a 3dp yellow bar; the others are muted with no bar. */
    static void tabs(Activity a, int selected) {
        int yellow = token(a, R.color.fs_yellow);
        int muted = token(a, R.color.fs_muted);
        int[] texts = {R.id.tabPersonalText, R.id.tabAddressText, R.id.tabFaceText};
        int[] bars = {R.id.tabPersonalBar, R.id.tabAddressBar, R.id.tabFaceBar};
        int[] tabs = {R.id.tabPersonal, R.id.tabAddress, R.id.tabFace};
        int[] panels = {R.id.panelPersonal, R.id.panelAddress, R.id.panelFace};
        for (int i = 0; i < 3; i++) {
            boolean on = i == selected;
            ((TextView) v(a, texts[i])).setTextColor(on ? yellow : muted);
            View bar = v(a, bars[i]);
            bar.setBackground(on ? HomeShapes.round(a, yellow, 2) : null);
            v(a, tabs[i]).setSelected(on);
            v(a, panels[i]).setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    /** Yellow border, "EDITING ..." title and the Unsaved pill on the block being edited. */
    static void editing(Activity a, boolean name, boolean address) {
        int yellow = token(a, R.color.fs_yellow);
        int muted = token(a, R.color.fs_muted);
        card(a, R.id.nameCard, name);
        card(a, R.id.addressCard, address);

        TextView nameLabel = v(a, R.id.nameCardLabel);
        nameLabel.setText(name ? R.string.pdx_editing_name : R.string.pdx_name);
        nameLabel.setTextColor(name ? yellow : muted);
        TextView addressLabel = v(a, R.id.addressCardLabel);
        addressLabel.setText(address ? R.string.pdx_editing_address : R.string.pdx_home_address);
        addressLabel.setTextColor(address ? yellow : muted);
    }

    /** "Photo added" (green) or "No photo yet" (grey). */
    static void photoPill(Activity a, boolean added) {
        TextView pill = v(a, R.id.photoStatusPill);
        pill.setText(added ? R.string.pdx_photo_added : R.string.pdx_photo_none);
        if (added) {
            int ok = token(a, R.color.fs_ok);
            pill.setBackground(HomeShapes.round(a, token(a, R.color.fs_ok_soft), 99));
            pill.setTextColor(ok);
        } else {
            pill.setBackground(HomeShapes.round(a, token(a, R.color.fs_surface2), 99));
            pill.setTextColor(token(a, R.color.fs_muted));
        }
    }

    /** Big name next to the avatar: first name in the text colour, last name in yellow. */
    static void identity(Activity a, String first, String last) {
        int yellow = token(a, R.color.fs_yellow);
        String f = first == null ? "" : first.trim();
        String l = last == null ? "" : last.trim();
        SpannableStringBuilder s = new SpannableStringBuilder(f);
        if (!l.isEmpty()) {
            if (s.length() > 0) s.append(' ');
            int from = s.length();
            s.append(l);
            s.setSpan(new ForegroundColorSpan(yellow), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (s.length() == 0) s.append('-');
        ((TextView) v(a, R.id.identityName)).setText(s);
    }
}
