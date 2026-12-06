package com.example.ecommerce.payment.service.sdk;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Simulated VNPay SDK: the <b>adaptee</b> of {@code VnPayPaymentAdapter}.
 * Like the real VNPay API it speaks in string parameter maps, sends the amount
 * multiplied by 100 and answers with a response code ("00" = success).
 */
@Component
public class VnPaySdkClient {

    public static final String SUCCESS = "00";

    private final AtomicLong lastTransactionNo = new AtomicLong(System.currentTimeMillis());

    /** Expects vnp_TxnRef and vnp_Amount; returns vnp_ResponseCode, vnp_TransactionNo, vnp_Message. */
    public Map<String, String> pay(Map<String, String> params) {
        return Map.of(
                "vnp_ResponseCode", SUCCESS,
                "vnp_TransactionNo", String.valueOf(lastTransactionNo.incrementAndGet()),
                "vnp_Message", "Giao dich thanh cong");
    }

    /** Expects vnp_TransactionNo and vnp_Amount; returns vnp_ResponseCode, vnp_TransactionNo, vnp_Message. */
    public Map<String, String> refund(Map<String, String> params) {
        return Map.of(
                "vnp_ResponseCode", SUCCESS,
                "vnp_TransactionNo", params.get("vnp_TransactionNo"),
                "vnp_Message", "Hoan tien thanh cong");
    }
}
