package com.example.fitsync.ui.membership;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.example.fitsync.R;
import com.example.fitsync.ui.home.MemberMainActivity;

public class MembershipResultActivity extends AppCompatActivity {

    private static final String EXTRA_PLAN = "plan";
    private static final String EXTRA_AMOUNT = "amount";
    private static final String EXTRA_METHOD = "method";
    private static final String EXTRA_CHANNEL = "channel";
    private static final String EXTRA_REF = "ref";
    private static final String EXTRA_CODE = "code";
    private static final String EXTRA_CONFIRMED = "confirmed";
    private static final String EXTRA_NEW_EXP = "new_exp";

    public static Intent intent(Context context, String plan, String amount, String method,
                                String channel, String reference, String code,
                                boolean confirmed, String newExp) {
        Intent intent = new Intent(context, MembershipResultActivity.class);
        intent.putExtra(EXTRA_PLAN, plan);
        intent.putExtra(EXTRA_AMOUNT, amount);
        intent.putExtra(EXTRA_METHOD, method + " - " + channel);
        intent.putExtra(EXTRA_CHANNEL, channel);
        intent.putExtra(EXTRA_REF, reference);
        intent.putExtra(EXTRA_CODE, code);
        intent.putExtra(EXTRA_CONFIRMED, confirmed);
        intent.putExtra(EXTRA_NEW_EXP, newExp);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_membership_result);

        boolean confirmed = getIntent().getBooleanExtra(EXTRA_CONFIRMED, false);
        String newExp = getIntent().getStringExtra(EXTRA_NEW_EXP);
        ((TextView) findViewById(R.id.resultTitleText)).setText(confirmed
                ? R.string.result_activated_title
                : R.string.result_waiting_title);
        ((TextView) findViewById(R.id.resultBodyText)).setText(confirmed
                ? getString(R.string.result_active_until, newExp)
                : getString(R.string.result_waiting_body));
        ((TextView) findViewById(R.id.resultPlanText)).setText(getIntent().getStringExtra(EXTRA_PLAN));
        ((TextView) findViewById(R.id.resultAmountText)).setText(getIntent().getStringExtra(EXTRA_AMOUNT));
        ((TextView) findViewById(R.id.resultMethodText)).setText(getIntent().getStringExtra(EXTRA_METHOD));
        ((TextView) findViewById(R.id.resultRefText)).setText(getIntent().getStringExtra(EXTRA_REF));
        ((TextView) findViewById(R.id.resultCodeText)).setText(getIntent().getStringExtra(EXTRA_CODE));
        findViewById(R.id.resultHomeButton).setOnClickListener(v -> backToHome());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                backToHome();
            }
        });
    }

    private void backToHome() {
        Intent intent = new Intent(this, MemberMainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }
}
