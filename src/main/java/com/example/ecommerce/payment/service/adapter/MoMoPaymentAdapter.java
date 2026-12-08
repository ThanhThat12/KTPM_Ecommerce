package com.example.ecommerce.payment.service.adapter;

import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient.MoMoResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Adapter: our charge/refund calls -> MoMo SDK calls (long VND), and MoMo result codes -> PaymentStatus. */
@Component
@RequiredArgsConstructor
public class MoMoPaymentAdapter implements PaymentGatewayAdapter {

    private final MoMoSdkClient momo;

    @Override
    public PaymentMethod supportedMethod() {
        return PaymentMethod.MOMO;
    }

    @Override
    public GatewayPaymentResult charge(String orderId, BigDecimal amount) {
        return toResult(momo.pay(orderId, toVnd(amount)), PaymentStatus.COMPLETED);
    }

    @Override
    public GatewayPaymentResult refund(String transactionRef, BigDecimal amount) {
        return toResult(momo.refund(transactionRef, toVnd(amount)), PaymentStatus.REFUNDED);
    }

    private static long toVnd(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static GatewayPaymentResult toResult(MoMoResult result, PaymentStatus statusOnSuccess) {
        PaymentStatus status = result.resultCode() == MoMoSdkClient.SUCCESS ? statusOnSuccess : PaymentStatus.FAILED;
        return new GatewayPaymentResult(status, result.transId(), "MoMo: " + result.message());
    }
}
