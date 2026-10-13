package com.example.fitsync.data.model;

/** Returned after a mock payment request is saved to Firestore. */
public class PaymentReceipt {
    private final String code;
    private final String reference;
    private final String method;
    private final String channel;
    private final String planName;
    private final long amount;
    private final boolean confirmed;
    private final String newExp;

    public PaymentReceipt(String code, String reference, String method,
                          String channel, String planName, long amount,
                          boolean confirmed, String newExp) {
        this.code = code;
        this.reference = reference;
        this.method = method;
        this.channel = channel;
        this.planName = planName;
        this.amount = amount;
        this.confirmed = confirmed;
        this.newExp = newExp;
    }

    public String getCode() { return code; }
    public String getReference() { return reference; }
    public String getMethod() { return method; }
    public String getChannel() { return channel; }
    public String getPlanName() { return planName; }
    public long getAmount() { return amount; }
    public boolean isConfirmed() { return confirmed; }
    public String getNewExp() { return newExp; }
}
