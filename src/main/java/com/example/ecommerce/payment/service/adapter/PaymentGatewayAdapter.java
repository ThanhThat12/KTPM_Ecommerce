package com.example.ecommerce.payment.service.adapter;

import com.example.ecommerce.payment.dto.GatewayPaymentResult;
import com.example.ecommerce.payment.model.PaymentMethod;

import java.math.BigDecimal;

/**
 * Adapter Pattern, <b>target</b> interface: the one contract PaymentService knows.
 * Each adapter translates it into the API of one provider (VNPay SDK, MoMo SDK, cash on delivery).
 */
public interface PaymentGatewayAdapter {

    PaymentMethod supportedMethod();

    GatewayPaymentResult charge(String orderId, BigDecimal amount);

    GatewayPaymentResult refund(String transactionRef, BigDecimal amount);
}
