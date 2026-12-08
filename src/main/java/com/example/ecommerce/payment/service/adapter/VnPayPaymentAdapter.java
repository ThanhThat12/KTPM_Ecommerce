package com.example.ecommerce.payment.service.adapter;

import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.service.sdk.VnPaySdkClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/** Adapter: our charge/refund calls -> VNPay string maps, and VNPay response codes -> PaymentStatus. */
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

    /** VNPay wants whole VND multiplied by 100, as a string: 150000.00 -> "15000000". */
    static String toVnPayAmount(BigDecimal amount) {
        return String.valueOf(amount.setScale(0, RoundingMode.HALF_UP).longValueExact() * 100);
    }

    private static GatewayPaymentResult toResult(Map<String, String> response, PaymentStatus statusOnSuccess) {
        boolean success = VnPaySdkClient.SUCCESS.equals(response.get("vnp_ResponseCode"));
        return new GatewayPaymentResult(
                success ? statusOnSuccess : PaymentStatus.FAILED,
                response.get("vnp_TransactionNo"),
                "VNPay: " + response.get("vnp_Message"));
    }
}
