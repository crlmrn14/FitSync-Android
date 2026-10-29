package com.example.fitsync.ui.gym;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.GymInfo;
import com.example.fitsync.theme.AppSkin;
import com.example.fitsync.util.ImageLoader;

import java.util.List;

/**
 * Home: the gym in three full-width cards, like the membership plans carousel.
 *   1. Photo of the gym (name and address below the photo)
 *   2. Operating hours, contact number, available coaches
 *   3. Map overview + "Open in Google Maps" (tapping the card opens Google Maps)
 * Everything comes from settings/gymInfo; anything missing shows a labelled placeholder, never invented data.
 */
public class GymCarouselAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int PAGE_PHOTO = 0;
    public static final int PAGE_INFO = 1;
    public static final int PAGE_MAP = 2;
    private static final int PAGES = 3;

    private GymInfo info = new GymInfo();
    /** False until Firestore has answered: the map preview waits for real data. */
    private boolean loaded;

    public void setInfo(GymInfo gym, boolean fromFirestore) {
        info = gym == null ? new GymInfo() : gym;
        loaded = fromFirestore;
        notifyDataSetChanged();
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
        if (viewType == PAGE_PHOTO) {
            return new PhotoHolder(inflater.inflate(R.layout.item_gym_slide_photo, parent, false));
        } else if (viewType == PAGE_INFO) {
            return new InfoHolder(inflater.inflate(R.layout.item_gym_slide_info, parent, false));
        }
        return new MapHolder(inflater.inflate(R.layout.item_gym_slide_map, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof PhotoHolder) ((PhotoHolder) holder).bind(info);
        else if (holder instanceof InfoHolder) ((InfoHolder) holder).bind(info);
        else if (holder instanceof MapHolder) ((MapHolder) holder).bind(info, loaded);
    }

    /** The gym's name, or "Bright Fitness" until one is saved. */
    static String gymName(Context context, GymInfo info) {
        return info.name.isEmpty() ? context.getString(R.string.gym_card_title) : info.name;
    }

    // ------------------------------------------------------------------ 1. photo

    static final class PhotoHolder extends RecyclerView.ViewHolder {
        private final ImageView photo;
        private final View empty;
        private final TextView name, address;
        private String shownUrl;

        PhotoHolder(View v) {
            super(v);
            photo = v.findViewById(R.id.gymcPhoto);
            empty = v.findViewById(R.id.gymcPhotoEmpty);
            name = v.findViewById(R.id.gymcPhotoName);
            address = v.findViewById(R.id.gymcPhotoAddress);
        }

        void bind(GymInfo info) {
            Context c = itemView.getContext();
            name.setText(gymName(c, info));
            address.setText(info.address.isEmpty() ? c.getString(R.string.gym_address_missing) : info.address);
            List<String> photos = info.photos;
            String url = photos.isEmpty() ? null : photos.get(0);
            boolean has = url != null && !url.isEmpty();
            photo.setVisibility(has ? View.VISIBLE : View.GONE);
            empty.setVisibility(has ? View.GONE : View.VISIBLE);
            if (has && !url.equals(shownUrl)) {          // don't reload the same picture on every update
                shownUrl = url;
                photo.setImageDrawable(null);
                ImageLoader.load(photo, url);
            } else if (!has) {
                shownUrl = null;
                photo.setImageDrawable(null);
            }
        }
    }

    // ------------------------------------------------------------------ 2. hours, contact, coaches

    static final class InfoHolder extends RecyclerView.ViewHolder {
        private final TextView weekdays, weekend, phone, coaches;

        InfoHolder(View v) {
            super(v);
            weekdays = v.findViewById(R.id.gymcHoursWeekdays);
            weekend = v.findViewById(R.id.gymcHoursWeekend);
            phone = v.findViewById(R.id.gymcPhone);
            coaches = v.findViewById(R.id.gymcCoaches);
        }

        void bind(GymInfo info) {
            Context c = itemView.getContext();
            weekdays.setText(c.getString(R.string.gymc_hours_line, c.getString(R.string.gym_hours_weekdays),
                    info.hoursWeekdays.isEmpty() ? c.getString(R.string.gym_default_weekdays) : info.hoursWeekdays));
            weekend.setText(c.getString(R.string.gymc_hours_line, c.getString(R.string.gym_hours_weekend),
                    info.hoursWeekend.isEmpty() ? c.getString(R.string.gym_default_weekend) : info.hoursWeekend));

            boolean hasPhone = !info.phone.isEmpty();
            phone.setText(hasPhone ? info.phone : c.getString(R.string.gymc_no_contact));
            phone.setTextColor(AppSkin.color(c, hasPhone ? R.color.fs_yellow : R.color.fs_muted));
            phone.setClickable(hasPhone);
            phone.setFocusable(hasPhone);
            phone.setOnClickListener(hasPhone ? v -> GymMaps.dial(c, info.phone) : null);

            boolean hasCoaches = !info.coaches.isEmpty();
            coaches.setText(hasCoaches ? android.text.TextUtils.join("  \u00B7  ", info.coaches)
                    : c.getString(R.string.gymc_no_coaches));
            coaches.setTextColor(AppSkin.color(c, hasCoaches ? R.color.fs_text : R.color.fs_muted));
        }
    }

    // ------------------------------------------------------------------ 3. map

    static final class MapHolder extends RecyclerView.ViewHolder {
        private final WebView map;
        private final View empty;
        private final TextView address;
        private String loadedUrl;

        @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
        MapHolder(View v) {
            super(v);
            map = v.findViewById(R.id.gymcMapView);
            empty = v.findViewById(R.id.gymcMapEmpty);
            address = v.findViewById(R.id.gymcMapAddress);
            Context c = v.getContext();
            int accent = AppSkin.color(c, R.color.fs_yellow);
            ImageViewCompat.setImageTintList(v.findViewById(R.id.gymcMapPin),
                    android.content.res.ColorStateList.valueOf(AppSkin.color(c, R.color.fs_muted)));
            ImageViewCompat.setImageTintList(v.findViewById(R.id.gymcMapArrow),
                    android.content.res.ColorStateList.valueOf(accent));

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
            address.setTextColor(AppSkin.color(c, info.address.isEmpty() ? R.color.fs_muted : R.color.fs_text));

            View.OnClickListener open = GymMaps.canOpen(info)
                    ? v -> GymMaps.open(c, info, gymName(c, info)) : null;
            itemView.setOnClickListener(open);
            itemView.findViewById(R.id.gymcMapShield).setOnClickListener(open);
            itemView.findViewById(R.id.gymcMapShield).setClickable(open != null);

            String embed = loaded ? GymMaps.embedUrl(info) : null;
            map.setVisibility(embed != null ? View.VISIBLE : View.GONE);
            empty.setVisibility(embed != null ? View.GONE : View.VISIBLE);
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

        /** Cancels anything that would replace the preview (a full-page link, or intent:// / geo: links). */
        private static boolean block(boolean mainFrame, Uri uri) {
            if (mainFrame) return true;
            String scheme = uri == null ? null : uri.getScheme();
            return !("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme));
        }
    }
}
