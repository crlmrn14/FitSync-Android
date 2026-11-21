package com.example.fitsync.data.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Gym details shown on the Gym Details screen. Stored in Firestore at settings/gymInfo so it can be
 * edited later without an app update. Every field is optional; empty means "not set yet".
 */
public class GymInfo {
    public String name = "";
    public String address = "";
    public String phone = "";
    public String hoursWeekdays = "";
    public String hoursWeekend = "";
    public Double latitude;       // null when not set (never guessed)
    public Double longitude;
    public List<String> photos = new ArrayList<>();      // https image URLs
    public List<String> equipment = new ArrayList<>();
    public List<String> amenities = new ArrayList<>();
    public List<String> coaches = new ArrayList<>();

    public boolean hasCoordinates() {
        return latitude != null && longitude != null;
    }
}
