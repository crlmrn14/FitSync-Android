package com.example.fitsync.data.model;

import com.google.firebase.firestore.DocumentId;

/**
 * Matches one document in Firestore: visits/{uid}_{yyyy-MM-dd}_{HH}.
 * The document id is built from the user + the hourly slot, so the same user can never
 * hold two active visits in the same hour (visits made before slots existed use _{HHmm}).
 * "time" keeps the exact minute the member chose; the slot is the hour it falls in.
 */
public class Visit {
    @DocumentId
    private String id;
    private String userId;       // Firebase Auth uid of the owner
    private String date;         // "yyyy-MM-dd"
    private String time;         // "HH:mm" (24-hour)
    private long scheduledAt;    // visit date + time in milliseconds
    private String slotKey;      // "yyyy-MM-dd_HH" = id of slots/{slotKey}; null on visits made before slots
    private Integer slotHour;    // 0..23, the hour slot this visit is counted in; null before slots
    private String status;       // "scheduled", "cancelled" or "checked_in"
    private long createdAt;      // milliseconds
    private long updatedAt;      // milliseconds, set on cancel

    public Visit() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public String getTime() { return time; }
    public void setTime(String time) { this.time = time; }

    public long getScheduledAt() { return scheduledAt; }
    public void setScheduledAt(long scheduledAt) { this.scheduledAt = scheduledAt; }

    public String getSlotKey() { return slotKey; }
    public void setSlotKey(String slotKey) { this.slotKey = slotKey; }

    public Integer getSlotHour() { return slotHour; }
    public void setSlotHour(Integer slotHour) { this.slotHour = slotHour; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
