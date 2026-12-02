package com.example.ecommerce.payment.model;

/**
 * Lifecycle of a payment record.
 * <ul>
 *   <li>PENDING   - created but money not collected yet (e.g. COD waiting for delivery)</li>
 *   <li>COMPLETED - money has been charged by the gateway (VNPay / MoMo)</li>
 *   <li>FAILED    - gateway rejected the charge</li>
 *   <li>REFUNDED  - a COMPLETED payment was returned to the customer</li>
 *   <li>CANCELLED - a PENDING payment was voided before any money was collected</li>
 * </ul>
 */
public enum PaymentStatus {
    PENDING,
    COMPLETED,
    FAILED,
    REFUNDED,
    CANCELLED
}
