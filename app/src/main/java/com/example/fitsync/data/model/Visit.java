package com.example.fitsync.data.model;

import com.google.firebase.firestore.DocumentId;

/**
 * Matches one document in Firestore: visits/{uid}_{yyyy-MM-dd}_{HHmm}.
 * The document id is built from the user + slot, so the same user can never
 * hold two active visits at the same date and time.
 */
public class Visit {
    @DocumentId
    private String id;
    private String userId;       // Firebase Auth uid of the owner
    private String date;         // "yyyy-MM-dd"
    private String time;         // "HH:mm" (24-hour)
    private long scheduledAt;    // visit date + time in milliseconds
    private String status;       // "scheduled" or "cancelled"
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

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
