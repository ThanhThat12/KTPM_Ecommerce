package com.example.ecommerce.payment;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.model.PaymentStatus;
import com.example.ecommerce.payment.service.adapter.CodPaymentAdapter;
import com.example.ecommerce.payment.service.adapter.MoMoPaymentAdapter;
import com.example.ecommerce.payment.service.adapter.PaymentGatewayAdapter;
import com.example.ecommerce.payment.service.adapter.VnPayPaymentAdapter;
import com.example.ecommerce.payment.service.factory.PaymentGatewayFactory;
import com.example.ecommerce.payment.service.sdk.MoMoSdkClient;
import com.example.ecommerce.payment.service.sdk.VnPaySdkClient;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What each adapter sends to its SDK (adaptee), and how the factory picks an adapter. */
class PaymentAdapterTest {

    @Test
    void vnPayGetsAmountTimes100AsString() {
        VnPaySdkClient sdk = mock(VnPaySdkClient.class);
        when(sdk.pay(anyMap())).thenReturn(Map.of(
                "vnp_ResponseCode", "00", "vnp_TransactionNo", "T1", "vnp_Message", "ok"));

        new VnPayPaymentAdapter(sdk).charge("o1", new BigDecimal("150000.00"));

        verify(sdk).pay(Map.of("vnp_TxnRef", "o1", "vnp_Amount", "15000000"));
    }

    @Test
    void vnPayErrorCodeBecomesFailed() {
        VnPaySdkClient sdk = mock(VnPaySdkClient.class);
        when(sdk.pay(anyMap())).thenReturn(Map.of(
                "vnp_ResponseCode", "24", "vnp_TransactionNo", "T1", "vnp_Message", "Customer cancelled"));

        var result = new VnPayPaymentAdapter(sdk).charge("o1", BigDecimal.TEN);

        assertEquals(PaymentStatus.FAILED, result.status());
    }

    @Test
    void moMoGetsWholeVndAsLong() {
        MoMoSdkClient sdk = mock(MoMoSdkClient.class);
        when(sdk.pay("o1", 99_001L)).thenReturn(new MoMoSdkClient.MoMoResult(0, "M1", "ok"));

        new MoMoPaymentAdapter(sdk).charge("o1", new BigDecimal("99000.50"));

        verify(sdk).pay("o1", 99_001L); // rounded half up
    }

    @Test
    void factoryPicksAdapterByMethod() {
        PaymentGatewayFactory factory = new PaymentGatewayFactory(List.of(
                new CodPaymentAdapter(), new MoMoPaymentAdapter(new MoMoSdkClient())));

        assertInstanceOf(CodPaymentAdapter.class, factory.getAdapter(PaymentMethod.COD));
        assertInstanceOf(MoMoPaymentAdapter.class, factory.getAdapter(PaymentMethod.MOMO));
    }

    @Test
    void factoryRejectsMethodWithoutAdapter() {
        PaymentGatewayFactory factory = new PaymentGatewayFactory(List.<PaymentGatewayAdapter>of(new CodPaymentAdapter()));

        assertThrows(BusinessException.class, () -> factory.getAdapter(PaymentMethod.VNPAY));
    }
}
