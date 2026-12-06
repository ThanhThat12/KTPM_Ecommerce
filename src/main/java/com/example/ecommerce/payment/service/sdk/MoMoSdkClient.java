package com.example.ecommerce.payment.service.sdk;

import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Simulated MoMo SDK, the <b>adaptee</b> of MoMoPaymentAdapter.
 * Its API does not match ours on purpose: amounts are whole VND as long,
 * and the result is a numeric code (0 = success).
 */
@Component
public class MoMoSdkClient {

    public static final int SUCCESS = 0;

    public record MoMoResult(int resultCode, String transId, String message) {
    }

    public MoMoResult pay(String requestId, long amountVnd) {
        return new MoMoResult(SUCCESS, "MOMO" + UUID.randomUUID().toString().substring(0, 10).toUpperCase(), "Successful.");
    }

    public MoMoResult refund(String transId, long amountVnd) {
        return new MoMoResult(SUCCESS, transId, "Refund successful.");
    }
}
