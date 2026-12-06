package com.example.ecommerce.payment.service.adapter;

import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.service.sdk.VnPaySdkClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

/** Adapter: translates our PaymentGatewayAdapter calls into VNPay parameter maps and back. */
@Component
@RequiredArgsConstructor
public class VnPayPaymentAdapter implements PaymentGatewayAdapter {

    private final VnPaySdkClient vnPay;

    @Override
    public PaymentMethod supportedMethod() {
        return PaymentMethod.VNPAY;
    }

    @Override
    public GatewayPaymentResult charge(String orderId, BigDecimal amount) {
        Map<String, String> response = vnPay.pay(Map.of(
                "vnp_TxnRef", orderId,
                "vnp_Amount", toVnPayAmount(amount)));
        return toResult(response, PaymentStatus.COMPLETED);
    }

    @Override
    public GatewayPaymentResult refund(String transactionRef, BigDecimal amount) {
        Map<String, String> response = vnPay.refund(Map.of(
                "vnp_TransactionNo", transactionRef,
                "vnp_Amount", toVnPayAmount(amount)));
        return toResult(response, PaymentStatus.REFUNDED);
    }

    /** VNPay expects the amount multiplied by 100, as a string. */
    private static String toVnPayAmount(BigDecimal amount) {
        return String.valueOf(Money.toVnd(amount) * 100);
    }

    private static GatewayPaymentResult toResult(Map<String, String> response, PaymentStatus statusOnSuccess) {
        boolean success = VnPaySdkClient.SUCCESS.equals(response.get("vnp_ResponseCode"));
        return new GatewayPaymentResult(
                success ? statusOnSuccess : PaymentStatus.FAILED,
                response.get("vnp_TransactionNo"),
                "VNPay: " + response.get("vnp_Message"));
    }
}
