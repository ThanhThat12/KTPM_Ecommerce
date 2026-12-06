package com.example.ecommerce.payment.service.adapter;

import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.model.PaymentMethod;

import java.math.BigDecimal;

/**
 * Adapter Pattern: the <b>target</b> interface. Each adapter wraps one provider SDK
 * (the adaptee, see {@code service.sdk}) whose API differs from this contract.
 */
public interface PaymentGatewayAdapter {

    PaymentMethod supportedMethod();

    GatewayPaymentResult charge(String orderId, BigDecimal amount);

    GatewayPaymentResult refund(String transactionRef, BigDecimal amount);
}
