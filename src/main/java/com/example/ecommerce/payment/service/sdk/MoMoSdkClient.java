package com.example.ecommerce.payment.service.sdk;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Simulated MoMo SDK: the <b>adaptee</b> of {@code MoMoPaymentAdapter}.
 * Its API is deliberately unlike ours: amounts are whole VND as {@code long},
 * results are numeric codes and transactions are {@code long} ids.
 */
@Component
public class MoMoSdkClient {

    public static final int SUCCESS = 0;

    public record MoMoResult(int resultCode, long transId, String message) {
    }

    private final AtomicLong lastTransId = new AtomicLong(System.currentTimeMillis());

    public MoMoResult pay(String requestId, long amountVnd) {
        return new MoMoResult(SUCCESS, lastTransId.incrementAndGet(), "Successful.");
    }

    public MoMoResult refund(long transId, long amountVnd) {
        return new MoMoResult(SUCCESS, transId, "Refund successful.");
    }
}
