package com.example.fitsync.ui.profile;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.fitsync.R;

/**
 * Terms and Conditions / Privacy Policy (Profile > About Bright Fitness / FitSync).
 * One screen for both: open it with LegalActivity.newIntent(context, TYPE_TERMS or TYPE_PRIVACY).
 * The text lives in res/values/fs_strings_legal.xml (titles + bodies arrays).
 */
public class LegalActivity extends AppCompatActivity {

    public static final String EXTRA_TYPE = "legal_type";
    public static final String TYPE_TERMS = "terms";
    public static final String TYPE_PRIVACY = "privacy";

    public static Intent newIntent(Context context, String type) {
        return new Intent(context, LegalActivity.class).putExtra(EXTRA_TYPE, type);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_legal);

        boolean privacy = TYPE_PRIVACY.equals(getIntent().getStringExtra(EXTRA_TYPE));

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        ((TextView) findViewById(R.id.titleText)).setText(
                privacy ? R.string.legal_privacy_title : R.string.legal_terms_title);
        ((TextView) findViewById(R.id.introText)).setText(
                privacy ? R.string.legal_privacy_intro : R.string.legal_terms_intro);

        String[] titles = getResources().getStringArray(
                privacy ? R.array.legal_privacy_titles : R.array.legal_terms_titles);
        String[] bodies = getResources().getStringArray(
                privacy ? R.array.legal_privacy_bodies : R.array.legal_terms_bodies);

        LinearLayout container = findViewById(R.id.clauseContainer);
        LayoutInflater inflater = LayoutInflater.from(this);
        int count = Math.min(titles.length, bodies.length);
        for (int i = 0; i < count; i++) {
            View row = inflater.inflate(R.layout.item_legal_clause, container, false);
            ((TextView) row.findViewById(R.id.clauseNum)).setText(String.valueOf(i + 1));
            ((TextView) row.findViewById(R.id.clauseTitle)).setText(titles[i]);
            ((TextView) row.findViewById(R.id.clauseBody)).setText(bodies[i]);
            container.addView(row);
        }
    }
}
