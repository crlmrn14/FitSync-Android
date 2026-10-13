package com.example.fitsync.ui.membership;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.fitsync.R;
import com.google.android.material.button.MaterialButton;

public class MockPaymentActivity extends AppCompatActivity {

    private static final String EXTRA_CHANNEL = "channel";
    private static final String EXTRA_PLAN_NAME = "plan_name";
    private static final String EXTRA_AMOUNT = "amount";
    private static final String EXTRA_AMOUNT_LABEL = "amount_label";

    private MaterialButton approveButton;
    private MaterialButton declineButton;
    private TextView stateText;
    private boolean finishing;

    public static Intent intent(Context context, String channel, String planName,
                                long amount, String amountLabel) {
        Intent intent = new Intent(context, MockPaymentActivity.class);
        intent.putExtra(EXTRA_CHANNEL, channel);
        intent.putExtra(EXTRA_PLAN_NAME, planName);
        intent.putExtra(EXTRA_AMOUNT, amount);
        intent.putExtra(EXTRA_AMOUNT_LABEL, amountLabel);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mock_payment);

        String channel = getIntent().getStringExtra(EXTRA_CHANNEL);
        String planName = getIntent().getStringExtra(EXTRA_PLAN_NAME);
        String amountLabel = getIntent().getStringExtra(EXTRA_AMOUNT_LABEL);

        ((TextView) findViewById(R.id.mockChannelText)).setText(channel);
        ((TextView) findViewById(R.id.mockPlanText)).setText(planName);
        ((TextView) findViewById(R.id.mockAmountText)).setText(amountLabel);
        stateText = findViewById(R.id.mockStateText);
        approveButton = findViewById(R.id.mockApproveButton);
        declineButton = findViewById(R.id.mockDeclineButton);

        approveButton.setOnClickListener(v -> approve());
        declineButton.setOnClickListener(v -> {
            setResult(Activity.RESULT_FIRST_USER);
            finish();
        });
    }

    private void approve() {
        if (finishing) return;
        finishing = true;
        approveButton.setEnabled(false);
        declineButton.setEnabled(false);
        stateText.setText(R.string.mock_processing);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            setResult(Activity.RESULT_OK);
            finish();
        }, 1500);
    }
}
