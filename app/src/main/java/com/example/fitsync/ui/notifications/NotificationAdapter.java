package com.example.fitsync.ui.notifications;

import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.fitsync.R;
import com.example.fitsync.data.model.AppNotification;

import java.util.ArrayList;
import java.util.List;

/** Rows of the notification center. */
public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.Holder> {

    public interface OnItemClick {
        void onClick(AppNotification item);
    }

    private final List<AppNotification> items = new ArrayList<>();
    private final OnItemClick listener;

    public NotificationAdapter(OnItemClick listener) {
        this.listener = listener;
    }

    public void setItems(List<AppNotification> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_notification, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        AppNotification n = items.get(position);
        h.kind.setText(n.kindLabel());
        h.time.setText(timeText(h.itemView, n.getCreatedAt()));
        h.title.setText(n.getTitle() == null ? "" : n.getTitle());
        h.body.setText(n.getBody() == null ? "" : n.getBody());
        h.dot.setVisibility(n.isRead() ? View.INVISIBLE : View.VISIBLE);
        h.itemView.setAlpha(n.isRead() ? 0.72f : 1f);
        h.itemView.setOnClickListener(v -> listener.onClick(n));
    }

    /** "Just now", "5 min. ago", "Yesterday", "Oct 21" ... in the phone's language. */
    static String timeText(View v, long millis) {
        if (millis <= 0) return "";
        long now = System.currentTimeMillis();
        if (now - millis < DateUtils.MINUTE_IN_MILLIS) return v.getContext().getString(R.string.notif_just_now);
        if (now - millis < DateUtils.WEEK_IN_MILLIS) {
            return DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE).toString();
        }
        return DateUtils.formatDateTime(v.getContext(), millis,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView kind, time, title, body;
        final View dot;

        Holder(@NonNull View itemView) {
            super(itemView);
            kind = itemView.findViewById(R.id.kindText);
            time = itemView.findViewById(R.id.timeText);
            title = itemView.findViewById(R.id.titleText);
            body = itemView.findViewById(R.id.bodyText);
            dot = itemView.findViewById(R.id.unreadDot);
        }
    }
}
