package com.example.fitsync.data.model;

import com.example.fitsync.util.Membership;

import java.util.ArrayList;
import java.util.List;

/**
 * Live gym occupancy as published by the admin website in Firestore: settings/occupancy.
 * The website RE-COUNTS this from the real check-in / check-out records (it is not an add-one /
 * subtract-one counter), and the app never writes it.
 *
 * Fields: members, memberCloseTs, walkinPaused, walkinEnds (list of unix seconds), cap, day, updatedAt.
 */
public class Occupancy {

    public enum Level { LOW, MODERATE, CROWDED }

    /** Capacity used only if the document has no valid "cap". */
    public static final int DEFAULT_CAPACITY = 40;
    /** Percent of capacity where the label changes: below LOW_BELOW = Low, from CROWDED_FROM up = Crowded. */
    public static final int LOW_BELOW = 50;
    public static final int CROWDED_FROM = 80;

    private final int members;
    private final long memberCloseTs;
    private final int walkinPaused;
    private final List<Long> walkinEnds;
    private final int capacity;
    private final String day;

    public Occupancy(int members, long memberCloseTs, int walkinPaused, List<Long> walkinEnds,
                     int capacity, String day) {
        this.members = Math.max(0, members);
        this.memberCloseTs = memberCloseTs;
        this.walkinPaused = Math.max(0, walkinPaused);
        this.walkinEnds = walkinEnds == null ? new ArrayList<>() : walkinEnds;
        this.capacity = capacity > 0 ? capacity : DEFAULT_CAPACITY;
        this.day = day == null ? "" : day;
    }

    public int getCapacity() { return capacity; }

    /**
     * People inside at nowSeconds, always between 0 and the capacity.
     * Time is applied here so the number stays right between website updates:
     *  - a document counted on an earlier day, or past today's closing sweep, no longer counts its members;
     *  - a running walk-in stops counting the moment its own end time passes.
     */
    public int insideAt(long nowSeconds) {
        boolean sameDay = day.equals(Membership.todayInGymTimezone());
        int total = 0;
        if (sameDay && !(memberCloseTs > 0 && nowSeconds >= memberCloseTs)) total += members;
        if (sameDay) total += walkinPaused;
        for (Long end : walkinEnds) {
            if (end != null && end > nowSeconds) total++;
        }
        return Math.max(0, Math.min(total, capacity));
    }

    /** Whole percent of capacity, 0..100. */
    public static int percentOf(int inside, int capacity) {
        if (capacity <= 0) return 0;
        return Math.max(0, Math.min(100, inside * 100 / capacity));
    }

    public static Level levelOf(int percent) {
        if (percent < LOW_BELOW) return Level.LOW;
        if (percent < CROWDED_FROM) return Level.MODERATE;
        return Level.CROWDED;
    }
}
