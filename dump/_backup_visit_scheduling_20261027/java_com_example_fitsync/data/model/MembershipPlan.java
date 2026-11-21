package com.example.fitsync.data.model;

import java.util.Locale;

/**
 * One membership plan = one document in the admin website's "rates" collection with cat == "Gym".
 * Fields (written by the admin Rates page): cat, name, days, mins, price, desc, ord.
 * The app only READS this; prices and durations are changed on the admin website.
 */
public class MembershipPlan {
    private final String id;      // Firestore document id (e.g. "r001")
    private final String name;    // e.g. "1 Month" - same value the admin stores in users/{uid}.membershipType
    private final int days;
    private final long price;     // whole pesos
    private final String description;
    private final long order;

    public MembershipPlan(String id, String name, int days, long price, String description, long order) {
        this.id = id;
        this.name = name;
        this.days = days;
        this.price = price;
        this.description = description;
        this.order = order;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public int getDays() { return days; }
    public long getPrice() { return price; }
    public String getDescription() { return description; }
    public long getOrder() { return order; }

    /** Same wording rule as rate_dur() on the admin website: whole months when days is a multiple of 30. */
    public String getDurationLabel() {
        if (days > 0 && days % 30 == 0) {
            int months = days / 30;
            return months + (months == 1 ? " month" : " months");
        }
        return days + (days == 1 ? " day" : " days");
    }

    /** "₱1,000" */
    public String getPriceLabel() {
        return String.format(Locale.US, "₱%,d", price);
    }
}
