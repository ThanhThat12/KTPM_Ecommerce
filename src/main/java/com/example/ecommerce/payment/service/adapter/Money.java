package com.example.ecommerce.payment.service.adapter;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Conversions shared by the gateway adapters. */
final class Money {

    private Money() {
    }

    /** Gateways take whole VND (no decimals). */
    static long toVnd(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
