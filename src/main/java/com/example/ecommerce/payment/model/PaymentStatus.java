package com.example.ecommerce.payment.model;

/**
 * PENDING (COD, not collected yet) -> COMPLETED -> REFUNDED
 * PENDING -> CANCELLED (order cancelled before the cash was collected)
 */
public enum PaymentStatus {
    PENDING,
    COMPLETED,
    FAILED,
    REFUNDED,
    CANCELLED
}
