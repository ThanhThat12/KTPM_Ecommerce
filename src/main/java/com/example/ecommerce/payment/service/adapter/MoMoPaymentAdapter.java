package com.example.ecommerce.payment.service.adapter;

import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient.MoMoResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Adapter: translates our PaymentGatewayAdapter calls into MoMo SDK calls and back. */
@Slf4j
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
        return toResult(momo.pay(orderId, Money.toVnd(amount)), PaymentStatus.COMPLETED);
    }

    @Override
    public GatewayPaymentResult refund(String transactionRef, BigDecimal amount) {
        Long transId = parseTransId(transactionRef);
        if (transId == null) {
            // Not a MoMo transId, e.g. a "MOMO-XXXX" ref saved before this adapter existed.
            // Report a clear failure instead of letting NumberFormatException escape as a vague 400.
            log.warn("MoMo refund skipped: '{}' is not a MoMo transaction id", transactionRef);
            return new GatewayPaymentResult(PaymentStatus.FAILED, transactionRef,
                    "MoMo: unknown transaction id " + transactionRef);
        }
        return toResult(momo.refund(transId, Money.toVnd(amount)), PaymentStatus.REFUNDED);
    }

    private static Long parseTransId(String transactionRef) {
        try {
            return transactionRef == null ? null : Long.valueOf(transactionRef);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static GatewayPaymentResult toResult(MoMoResult result, PaymentStatus statusOnSuccess) {
        PaymentStatus status = result.resultCode() == MoMoSdkClient.SUCCESS ? statusOnSuccess : PaymentStatus.FAILED;
        return new GatewayPaymentResult(status, String.valueOf(result.transId()), "MoMo: " + result.message());
    }
}
