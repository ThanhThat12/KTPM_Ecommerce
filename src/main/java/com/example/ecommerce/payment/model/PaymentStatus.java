package com.example.ecommerce.payment.model;

/** CANCELLED = a PENDING (not yet collected) payment that was voided; REFUNDED = a COMPLETED one paid back. */
public enum PaymentStatus {
    PENDING,
    COMPLETED,
    FAILED,
    REFUNDED,
    CANCELLED
}
