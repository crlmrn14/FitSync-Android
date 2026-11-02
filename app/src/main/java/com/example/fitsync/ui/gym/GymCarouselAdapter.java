package com.example.fitsync.ui.gym;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.GymInfo;
import com.example.fitsync.ui.home.HomeCarousel;
import com.example.fitsync.ui.home.HomeShapes;
import com.example.fitsync.util.ImageLoader;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Home: the gym in three cards (dashboard design), swiped like the plans carousel.
 *   1. Photo of the gym, open / closed chip, name and address
 *   2. Operating hours (today highlighted), contact number with CALL, available coaches
 *   3. Map overview + "Open in Google Maps" (tapping the card opens Google Maps)
 * Everything comes from settings/gymInfo; anything missing shows a labelled placeholder, never invented data.
 */
public class GymCarouselAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int PAGE_PHOTO = 0;
    public static final int PAGE_INFO = 1;
    public static final int PAGE_MAP = 2;
    private static final int PAGES = 3;
    private static final String PAYLOAD_CLOCK = "clock";

    private GymInfo info = new GymInfo();
    /** False until Firestore has answered: the map preview waits for real data. */
    private boolean loaded;

    public void setInfo(GymInfo gym, boolean fromFirestore) {
        info = gym == null ? new GymInfo() : gym;
        loaded = fromFirestore;
        notifyDataSetChanged();
    }

    /** Re-checks open / closed and today's row (called every 30 s from Home); the map is not reloaded. */
    public void refreshClock() {
        notifyItemRangeChanged(PAGE_PHOTO, 2, PAYLOAD_CLOCK);
    }

    @Override
    public int getItemCount() {
        return PAGES;
    }

    @Override
    public int getItemViewType(int position) {
        return position;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        View v;
        RecyclerView.ViewHolder h;
        if (viewType == PAGE_PHOTO) {
            v = inflater.inflate(R.layout.item_gym_slide_photo, parent, false);
            h = new PhotoHolder(v);
        } else if (viewType == PAGE_INFO) {
            v = inflater.inflate(R.layout.item_gym_slide_info, parent, false);
            h = new InfoHolder(v);
        } else {
            v = inflater.inflate(R.layout.item_gym_slide_map, parent, false);
            h = new MapHolder(v);
        }
        v.getLayoutParams().width = HomeCarousel.cardWidth(parent.getContext());
        HomeShapes.card(v, 24);
        return h;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof PhotoHolder) ((PhotoHolder) holder).bind(info);
        else if (holder instanceof InfoHolder) ((InfoHolder) holder).bind(info);
        else if (holder instanceof MapHolder) ((MapHolder) holder).bind(info, loaded);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_CLOCK) && payloads.size() == 1) {
            if (holder instanceof PhotoHolder) ((PhotoHolder) holder).bindStatus(info);
            else if (holder instanceof InfoHolder) ((InfoHolder) holder).bindStatus(info);
            return;
        }
        onBindViewHolder(holder, position);
    }

    /** The gym's name, or "Bright Fitness" until one is saved. */
    static String gymName(Context context, GymInfo info) {
        return info.name.isEmpty() ? context.getString(R.string.gym_card_title) : info.name;
    }

    static boolean openNow(GymInfo info) {
        return GymHours.isOpen(info.hoursWeekdays, info.hoursWeekend, Calendar.getInstance());
    }

    private static int token(Context c, int res) {
        return HomeShapes.token(c, res);
    }

    // ------------------------------------------------------------------ 1. photo

    static final class PhotoHolder extends RecyclerView.ViewHolder {
        private final ImageView photo;
        private final View empty, scrim, chip, dot;
        private final TextView chipText, name, address;
        private String shownUrl;

        PhotoHolder(View v) {
            super(v);
            Context c = v.getContext();
            photo = v.findViewById(R.id.gymcPhoto);
            empty = v.findViewById(R.id.gymcPhotoEmpty);
            scrim = v.findViewById(R.id.gymcPhotoScrim);
            chip = v.findViewById(R.id.gymcOpenChip);
            dot = v.findViewById(R.id.gymcOpenDot);
            chipText = v.findViewById(R.id.gymcOpenText);
            name = v.findViewById(R.id.gymcPhotoName);
            address = v.findViewById(R.id.gymcPhotoAddress);

            // Design scrim: darker at the very top, clear, then dark again behind the name and address
            int bg = token(c, R.color.fs_bg);
            GradientDrawable s = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{
                    HomeShapes.alpha(bg, 0.35f), HomeShapes.alpha(bg, 0f), HomeShapes.alpha(bg, 0.55f),
                    HomeShapes.alpha(bg, 0.94f)});
            scrim.setBackground(s);
            chip.setBackground(HomeShapes.round(c, HomeShapes.alpha(bg, 0.62f), 99, 1,
                    HomeShapes.alpha(token(c, R.color.fs_text), 0.14f)));
            ImageViewCompat.setImageTintList(v.findViewById(R.id.gymcPhotoPin),
                    ColorStateList.valueOf(token(c, R.color.fs_yellow)));
            address.setTextColor(HomeShapes.alpha(token(c, R.color.fs_text), 0.78f));
        }

        void bind(GymInfo info) {
            Context c = itemView.getContext();
            name.setText(gymName(c, info));
            name.post(() -> HomeShapes.fitWidth(name, 38, 26));   // a long gym name gets smaller, not cut
            address.setText(info.address.isEmpty() ? c.getString(R.string.gym_address_missing) : info.address);
            List<String> photos = info.photos;
            String url = photos.isEmpty() ? null : photos.get(0);
            boolean has = url != null && !url.isEmpty();
            photo.setVisibility(has ? View.VISIBLE : View.GONE);
            scrim.setVisibility(has ? View.VISIBLE : View.GONE);
            empty.setVisibility(has ? View.GONE : View.VISIBLE);
            if (has && !url.equals(shownUrl)) {          // don't reload the same picture on every update
                shownUrl = url;
                photo.setImageDrawable(null);
                ImageLoader.load(photo, url);
            } else if (!has) {
                shownUrl = null;
                photo.setImageDrawable(null);
            }
            bindStatus(info);
            itemView.setContentDescription(c.getString(R.string.gymc_photo_desc) + ". " + name.getText()
                    + ". " + chipText.getText());
        }

        void bindStatus(GymInfo info) {
            Context c = itemView.getContext();
            boolean open = openNow(info);
            dot.setBackground(HomeShapes.oval(token(c, open ? R.color.fs_ok : R.color.fs_red)));
            chipText.setText(GymHours.statusLine(c, info.hoursWeekdays, info.hoursWeekend, Calendar.getInstance()));
        }
    }

    // ------------------------------------------------------------------ 2. hours, contact, coaches

    static final class InfoHolder extends RecyclerView.ViewHolder {
        private final View chip, chipDot, rowWeekdays, rowWeekend, dotWeekdays, dotWeekend, phoneTile;
        private final TextView chipText, labelWeekdays, labelWeekend, weekdays, weekend, phone, call, coaches;
        private final LinearLayout faces;

        InfoHolder(View v) {
            super(v);
            Context c = v.getContext();
            chip = v.findViewById(R.id.gymcInfoChip);
            chipDot = v.findViewById(R.id.gymcInfoDot);
            chipText = v.findViewById(R.id.gymcInfoChipText);
            rowWeekdays = v.findViewById(R.id.gymcRowWeekdays);
            rowWeekend = v.findViewById(R.id.gymcRowWeekend);
            dotWeekdays = v.findViewById(R.id.gymcDotWeekdays);
            dotWeekend = v.findViewById(R.id.gymcDotWeekend);
            labelWeekdays = v.findViewById(R.id.gymcLabelWeekdays);
            labelWeekend = v.findViewById(R.id.gymcLabelWeekend);
            weekdays = v.findViewById(R.id.gymcHoursWeekdays);
            weekend = v.findViewById(R.id.gymcHoursWeekend);
            phoneTile = v.findViewById(R.id.gymcPhoneTile);
            phone = v.findViewById(R.id.gymcPhone);
            call = v.findViewById(R.id.gymcCallButton);
            coaches = v.findViewById(R.id.gymcCoaches);
            faces = v.findViewById(R.id.gymcCoachFaces);

            chip.setBackground(HomeShapes.round(c, token(c, R.color.fs_surface2), 99));
            phoneTile.setBackground(HomeShapes.round(c, token(c, R.color.fs_surface2), 12));
            ImageViewCompat.setImageTintList(v.findViewById(R.id.gymcPhoneIcon),
                    ColorStateList.valueOf(token(c, R.color.fs_yellow)));
            call.setBackground(HomeShapes.round(c, token(c, R.color.fs_yellow), 12));
            call.setTextColor(token(c, R.color.fs_ink));
            int yellow = token(c, R.color.fs_yellow);
            dotWeekdays.setBackground(HomeShapes.oval(yellow));
            dotWeekend.setBackground(HomeShapes.oval(yellow));
        }

        void bind(GymInfo info) {
            Context c = itemView.getContext();
            String notSet = c.getString(R.string.gymc_no_contact);
            weekdays.setText(info.hoursWeekdays.isEmpty() ? notSet : info.hoursWeekdays);
            weekend.setText(info.hoursWeekend.isEmpty() ? notSet : info.hoursWeekend);
            weekdays.setTextColor(token(c, info.hoursWeekdays.isEmpty() ? R.color.fs_muted : R.color.fs_text));
            weekend.setTextColor(token(c, info.hoursWeekend.isEmpty() ? R.color.fs_muted : R.color.fs_text));

            boolean hasPhone = !info.phone.isEmpty();
            phone.setText(hasPhone ? info.phone : notSet);
            phone.setTextColor(token(c, hasPhone ? R.color.fs_text : R.color.fs_muted));
            call.setVisibility(hasPhone ? View.VISIBLE : View.GONE);
            call.setOnClickListener(hasPhone ? v -> GymMaps.dial(c, info.phone) : null);
            call.setContentDescription(hasPhone ? c.getString(R.string.home_call_desc, info.phone) : null);

            boolean hasCoaches = !info.coaches.isEmpty();
            coaches.setText(hasCoaches ? TextUtils.join(" \u00B7 ", info.coaches)
                    : c.getString(R.string.gymc_no_coaches));
            coaches.setTextColor(token(c, hasCoaches ? R.color.fs_text : R.color.fs_muted));
            bindFaces(c, info.coaches);
            bindStatus(info);
        }

        /** Today's row is highlighted (surface2 + yellow dot); the chip says Open / Closed. */
        void bindStatus(GymInfo info) {
            Context c = itemView.getContext();
            boolean open = openNow(info);
            chipDot.setBackground(HomeShapes.oval(token(c, open ? R.color.fs_ok : R.color.fs_red)));
            chipText.setText(open ? R.string.home_chip_open : R.string.home_chip_closed);
            boolean weekendToday = GymHours.isWeekend(Calendar.getInstance());
            highlight(c, rowWeekdays, dotWeekdays, labelWeekdays, !weekendToday);
            highlight(c, rowWeekend, dotWeekend, labelWeekend, weekendToday);
        }

        private static void highlight(Context c, View row, View dot, TextView label, boolean today) {
            row.setBackground(today ? HomeShapes.round(c, token(c, R.color.fs_surface2), 10) : null);
            dot.setVisibility(today ? View.VISIBLE : View.GONE);
            label.setTextColor(token(c, today ? R.color.fs_text : R.color.fs_muted));
        }

        /** Up to two initials circles (yellow, red) and "+N" for the rest, overlapping like the design. */
        private void bindFaces(Context c, List<String> names) {
            faces.removeAllViews();
            faces.setVisibility(names.isEmpty() ? View.GONE : View.VISIBLE);
            if (names.isEmpty()) return;
            int shown = names.size() > 3 ? 2 : names.size();
            int extra = names.size() - shown;
            int[][] looks = {{R.color.fs_yellow, R.color.fs_ink}, {R.color.fs_red, R.color.white},
                    {R.color.fs_surface2, R.color.fs_text}};
            for (int i = 0; i < shown + (extra > 0 ? 1 : 0); i++) {
                boolean more = i >= shown;
                TextView av = new TextView(c);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(HomeShapes.px(c, 34), HomeShapes.px(c, 34));
                if (i > 0) lp.setMarginStart(-HomeShapes.px(c, 9));
                av.setLayoutParams(lp);
                av.setGravity(Gravity.CENTER);
                av.setIncludeFontPadding(false);
                av.setMaxLines(1);
                int[] look = more ? looks[2] : looks[i % 3];
                GradientDrawable bg = HomeShapes.oval(token(c, look[0]));
                bg.setStroke(HomeShapes.px(c, 2), token(c, R.color.fs_surface));
                av.setBackground(bg);
                av.setTextColor(token(c, look[1]));
                if (more) {
                    av.setText(c.getString(R.string.home_coaches_more, extra));
                    av.setTypeface(ResourcesCompat.getFont(c, R.font.chivomono_semibold));
                    av.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
                } else {
                    av.setText(initials(names.get(i)));
                    av.setTypeface(ResourcesCompat.getFont(c, R.font.bigshoulders_black));
                    av.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 17);
                    av.setLetterSpacing(0.02f);
                }
                av.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                faces.addView(av);
            }
        }

        /** "All Might" -> "AM", "Rendonabell" -> "RE". */
        static String initials(String name) {
            String[] parts = name.trim().split("\\s+");
            String a = parts.length > 0 && !parts[0].isEmpty() ? parts[0] : "?";
            String out;
            if (parts.length > 1 && !parts[parts.length - 1].isEmpty()) {
                out = a.substring(0, 1) + parts[parts.length - 1].substring(0, 1);
            } else {
                out = a.length() > 1 ? a.substring(0, 2) : a;
            }
            return out.toUpperCase(Locale.ROOT);
        }
    }

    // ------------------------------------------------------------------ 3. map

    static final class MapHolder extends RecyclerView.ViewHolder {
        private final WebView map;
        private final View empty, pulse;
        private final TextView address;
        private String loadedUrl;
        private AnimatorSet pulseAnim;

        @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
        MapHolder(View v) {
            super(v);
            map = v.findViewById(R.id.gymcMapView);
            empty = v.findViewById(R.id.gymcMapEmpty);
            pulse = v.findViewById(R.id.gymcMapPulse);
            address = v.findViewById(R.id.gymcMapAddress);
            Context c = v.getContext();
            v.findViewById(R.id.gymcMapGo).setBackground(HomeShapes.round(c, token(c, R.color.fs_yellow), 12));
            ImageViewCompat.setImageTintList(v.findViewById(R.id.gymcMapArrow),
                    ColorStateList.valueOf(token(c, R.color.fs_ink)));
            pulse.setBackground(HomeShapes.oval(HomeShapes.alpha(token(c, R.color.fs_yellow), 0.5f)));
            v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View view) { updatePulse(); }
                @Override public void onViewDetachedFromWindow(@NonNull View view) { stopPulse(); }
            });

            WebSettings s = map.getSettings();
            s.setJavaScriptEnabled(true);               // the embedded Google map needs it
            s.setDomStorageEnabled(true);
            s.setSupportMultipleWindows(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            map.setBackgroundColor(Color.TRANSPARENT);
            map.setVerticalScrollBarEnabled(false);
            map.setHorizontalScrollBarEnabled(false);
            map.setFocusable(false);
            map.setWebViewClient(new WebViewClient() {   // the preview never leaves the card by itself
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return block(request.isForMainFrame(), request.getUrl());
                }

                @SuppressWarnings("deprecation")
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, String url) {
                    return block(true, Uri.parse(url));
                }
            });
        }

        void bind(GymInfo info, boolean loaded) {
            Context c = itemView.getContext();
            address.setText(info.address.isEmpty() ? c.getString(R.string.gym_address_missing) : info.address);
            address.setTextColor(token(c, info.address.isEmpty() ? R.color.fs_muted : R.color.fs_text));

            View.OnClickListener open = GymMaps.canOpen(info)
                    ? v -> GymMaps.open(c, info, gymName(c, info)) : null;
            itemView.setOnClickListener(open);
            itemView.findViewById(R.id.gymcMapShield).setOnClickListener(open);
            itemView.findViewById(R.id.gymcMapShield).setClickable(open != null);

            String embed = loaded ? GymMaps.embedUrl(info) : null;
            map.setVisibility(embed != null ? View.VISIBLE : View.GONE);
            empty.setVisibility(embed != null ? View.GONE : View.VISIBLE);
            updatePulse();
            if (embed == null) {
                if (loadedUrl != null) {
                    map.loadUrl("about:blank");
                    loadedUrl = null;
                }
                return;
            }
            if (embed.equals(loadedUrl)) return;         // same place: keep the map that is already there
            loadedUrl = embed;
            String html = "<!DOCTYPE html><html><head>"
                    + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                    + "<style>html,body{margin:0;padding:0;height:100%;background:transparent;overflow:hidden}"
                    + "iframe{border:0;width:100%;height:100%;pointer-events:none}</style></head><body>"
                    + "<iframe src=\"" + embed.replace("&", "&amp;") + "\" allowfullscreen=\"false\""
                    + " referrerpolicy=\"no-referrer-when-downgrade\"></iframe>"
                    + "</body></html>";
            map.loadDataWithBaseURL("https://maps.google.com/", html, "text/html", "UTF-8", null);
        }

        /** The design's pulsing ring under the pin; only while the placeholder pin is on screen. */
        private void updatePulse() {
            boolean want = empty.getVisibility() == View.VISIBLE && itemView.isAttachedToWindow();
            if (!want) {
                stopPulse();
                return;
            }
            if (pulseAnim != null && pulseAnim.isRunning()) return;
            ObjectAnimator sx = ObjectAnimator.ofFloat(pulse, View.SCALE_X, 1f, 4.6f);
            ObjectAnimator sy = ObjectAnimator.ofFloat(pulse, View.SCALE_Y, 1f, 4.6f);
            ObjectAnimator al = ObjectAnimator.ofFloat(pulse, View.ALPHA, 1f, 0f);
            for (ObjectAnimator a : new ObjectAnimator[]{sx, sy, al}) {
                a.setRepeatCount(ValueAnimator.INFINITE);
                a.setRepeatMode(ValueAnimator.RESTART);
            }
            pulseAnim = new AnimatorSet();
            pulseAnim.playTogether(sx, sy, al);
            pulseAnim.setDuration(2200);
            pulseAnim.setInterpolator(new DecelerateInterpolator());
            pulseAnim.start();
        }

        private void stopPulse() {
            if (pulseAnim != null) {
                pulseAnim.cancel();
                pulseAnim = null;
            }
            pulse.setScaleX(1f);
            pulse.setScaleY(1f);
            pulse.setAlpha(1f);
        }

        /** Cancels anything that would replace the preview (a full-page link, or intent:// / geo: links). */
        private static boolean block(boolean mainFrame, Uri uri) {
            if (mainFrame) return true;
            String scheme = uri == null ? null : uri.getScheme();
            return !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme));
        }
    }
}
