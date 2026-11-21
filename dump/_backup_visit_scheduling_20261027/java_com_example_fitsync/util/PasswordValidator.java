package com.example.fitsync.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The password rules for creating an account (all of them must be met):
 *   1. At least 8 characters (max 64)
 *   2. At least one UPPERCASE letter
 *   3. At least one lowercase letter
 *   4. At least one number
 *   5. At least one special character (! @ # $ % ^ & * ...)
 *   6. No spaces
 * Extra checks (not in the checklist): must not contain the part of the email before the "@",
 * and must not be a very common password.
 *
 * To change a rule later, edit this one file.
 */
public final class PasswordValidator {

    private PasswordValidator() { }

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;

    /** One line of the checklist. */
    public static final class Rule {
        public final String label;   // shown in the checklist
        public final String error;   // shown under the field when this rule is not met
        public final boolean met;

        Rule(String label, String error, boolean met) {
            this.label = label;
            this.error = error;
            this.met = met;
        }
    }

    private static final Set<String> COMMON = new HashSet<>(Arrays.asList(
            "password1!", "password123!", "password@123", "p@ssw0rd", "p@ssword1", "passw0rd!",
            "qwerty123!", "qwerty@123", "welcome1!", "welcome@123", "admin123!", "admin@123",
            "iloveyou1!", "letmein123!", "abc12345!", "abcd1234!", "fitsync1!", "fitsync@123",
            "changeme1!", "12345678a!", "123456789a!"));

    /** The six checklist rules, each marked met / not met for this password. */
    public static List<Rule> rules(String password) {
        String pw = password == null ? "" : password;
        boolean upper = false, lower = false, digit = false, special = false, space = false;
        for (int i = 0; i < pw.length(); i++) {
            char c = pw.charAt(i);
            if (Character.isUpperCase(c)) upper = true;
            else if (Character.isLowerCase(c)) lower = true;
            else if (Character.isDigit(c)) digit = true;
            else if (Character.isWhitespace(c)) space = true;
            else if (!Character.isLetter(c)) special = true; // anything else = special character
        }

        List<Rule> rules = new ArrayList<>();
        rules.add(new Rule("At least " + MIN_LENGTH + " characters",
                "Password must have at least " + MIN_LENGTH + " characters", pw.length() >= MIN_LENGTH));
        rules.add(new Rule("An uppercase letter (A-Z)",
                "Password must have an uppercase letter", upper));
        rules.add(new Rule("A lowercase letter (a-z)",
                "Password must have a lowercase letter", lower));
        rules.add(new Rule("A number (0-9)",
                "Password must have a number", digit));
        rules.add(new Rule("A special character (! @ # $ % & *)",
                "Password must have a special character (! @ # $ % & *)", special));
        rules.add(new Rule("No spaces",
                "Password must not contain spaces", !space));
        return rules;
    }

    /**
     * Returns the first problem as a message, or null if the password is acceptable.
     * email is only used for the "must not contain your email name" check (can be null).
     */
    public static String firstProblem(String password, String email) {
        if (password == null || password.isEmpty()) return "Password is required";

        for (Rule rule : rules(password)) {
            if (!rule.met) return rule.error;
        }
        if (password.length() > MAX_LENGTH) {
            return "Password must be at most " + MAX_LENGTH + " characters";
        }

        if (email != null && email.contains("@")) {
            String name = email.substring(0, email.indexOf('@')).trim().toLowerCase(Locale.ROOT);
            if (name.length() >= 3 && password.toLowerCase(Locale.ROOT).contains(name)) {
                return "Password must not contain your email name";
            }
        }
        if (COMMON.contains(password.toLowerCase(Locale.ROOT))) {
            return "That password is too common. Choose a stronger one";
        }
        return null;
    }
}