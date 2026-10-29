package com.example.fitsync.util;

import android.graphics.Color;
import com.example.fitsync.theme.AppSkin;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.android.material.textfield.TextInputLayout;

/** Small helpers for forms: red asterisks, and error messages shown under the field. */
public final class FormUtils {

    private FormUtils() { }

    public static final int RED = Color.parseColor("#E8322B");

    // Keys the ViewModels use to say WHICH field has a problem
    public static final String FIRST_NAME = "firstName";
    public static final String LAST_NAME = "lastName";
    public static final String EMAIL = "email";
    public static final String PASSWORD = "password";
    public static final String CONFIRM_PASSWORD = "confirmPassword";
    public static final String PHONE = "phone";
    public static final String BIRTHDATE = "birthdate";
    public static final String GENDER = "gender";
    public static final String REGION = "region";
    public static final String PROVINCE = "province";
    public static final String CITY = "city";
    public static final String BARANGAY = "barangay";

    /**
     * Finds every TextView tagged "required" and turns its last "*" red.
     * (In the layout: android:tag="required" android:text="First name *")
     */
    public static void colorAsterisks(View root) {
        if (root instanceof TextView && "required".equals(root.getTag())) {
            TextView textView = (TextView) root;
            String text = textView.getText().toString();
            int star = text.lastIndexOf('*');
            if (star >= 0) {
                SpannableString spannable = new SpannableString(text);
                spannable.setSpan(new ForegroundColorSpan(AppSkin.map(RED)), star, star + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                textView.setText(spannable);
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                colorAsterisks(group.getChildAt(i));
            }
        }
    }

    /** Removes the red error as soon as the user starts fixing the field. */
    public static void clearErrorOnChange(TextInputLayout layout, TextView input) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                layout.setError(null);
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    /** Shows (or, with null, hides) the red message under a field. */
    public static void setError(TextInputLayout layout, String message) {
        layout.setError(message);
    }

    /** Shows a red message in a banner TextView, or hides the banner when message is null. */
    public static void showBanner(TextView banner, String message) {
        if (message == null || message.isEmpty()) {
            banner.setVisibility(View.GONE);
        } else {
            banner.setText(message);
            banner.setVisibility(View.VISIBLE);
        }
    }
}