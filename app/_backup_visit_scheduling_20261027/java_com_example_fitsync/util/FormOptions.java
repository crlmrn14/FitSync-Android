package com.example.fitsync.util;

/** Fixed dropdown choices used by the registration and profile forms. */
public class FormOptions {

    public static final String[] GENDERS = {
            "Male", "Female", "Other", "Prefer not to say"
    };

    /**
     * The Philippine regions. Province, City and Barangay are typed in by the user
     * (a full cascading list needs the big PSGC address dataset - can be added later).
     * To add or rename a region, just edit this list.
     */
    public static final String[] REGIONS = {
            "NCR - National Capital Region",
            "CAR - Cordillera Administrative Region",
            "Region I - Ilocos Region",
            "Region II - Cagayan Valley",
            "Region III - Central Luzon",
            "Region IV-A - CALABARZON",
            "MIMAROPA Region",
            "Region V - Bicol Region",
            "Region VI - Western Visayas",
            "Region VII - Central Visayas",
            "Region VIII - Eastern Visayas",
            "Region IX - Zamboanga Peninsula",
            "Region X - Northern Mindanao",
            "Region XI - Davao Region",
            "Region XII - SOCCSKSARGEN",
            "Region XIII - Caraga",
            "BARMM - Bangsamoro Autonomous Region"
    };
}