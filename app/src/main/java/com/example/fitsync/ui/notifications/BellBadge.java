package com.example.fitsync.ui.notifications;

import android.view.View;
import android.widget.TextView;

import com.example.fitsync.R;
import com.example.fitsync.data.NotificationRepository;

/** Fills the unread count on the header bell (view_header.xml). */
public final class BellBadge {

    private BellBadge() { }

    public static void bind(View header, Integer count) {
        TextView badge = header.findViewById(R.id.notificationBadge);
        View bell = header.findViewById(R.id.notificationButton);
        if (badge == null) return;
        int n = count == null ? 0 : Math.max(0, count);
        if (n == 0) {
            badge.setVisibility(View.GONE);
        } else {
            badge.setText(n > NotificationRepository.BADGE_MAX
                    ? badge.getContext().getString(R.string.notif_badge_more) : String.valueOf(n));
            badge.setVisibility(View.VISIBLE);
        }
        if (bell != null) {
            bell.setContentDescription(n == 0
                    ? bell.getContext().getString(R.string.fs_notifications)
                    : bell.getContext().getString(R.string.notif_unread_desc, n));
        }
    }
}
