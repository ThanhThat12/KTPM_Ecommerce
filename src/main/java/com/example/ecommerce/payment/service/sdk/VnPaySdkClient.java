package com.example.ecommerce.payment.service.sdk;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Simulated VNPay SDK, the <b>adaptee</b> of VnPayPaymentAdapter.
 * Its API does not match ours on purpose: it takes and returns string maps,
 * wants the amount multiplied by 100 and answers with a response code ("00" = success).
 */
@Component
public class VnPaySdkClient {

    public static final String SUCCESS = "00";

    /** Needs vnp_TxnRef and vnp_Amount. */
    public Map<String, String> pay(Map<String, String> params) {
        return Map.of(
                "vnp_ResponseCode", SUCCESS,
                "vnp_TransactionNo", "VNP" + UUID.randomUUID().toString().substring(0, 10).toUpperCase(),
                "vnp_Message", "Giao dich thanh cong");
    }

    /** Needs vnp_TransactionNo and vnp_Amount. */
    public Map<String, String> refund(Map<String, String> params) {
        return Map.of(
                "vnp_ResponseCode", SUCCESS,
                "vnp_TransactionNo", params.get("vnp_TransactionNo"),
                "vnp_Message", "Hoan tien thanh cong");
    }
}
