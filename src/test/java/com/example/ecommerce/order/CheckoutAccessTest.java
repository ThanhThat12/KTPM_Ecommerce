package com.example.ecommerce.order;

import com.example.ecommerce.cart.service.CartService;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.order.dto.CheckoutRequest;
import com.example.ecommerce.order.repository.OrderRepository;
import com.example.ecommerce.order.service.facade.CheckoutFacade;
import com.example.ecommerce.order.service.state.OrderStateResolver;
import com.example.ecommerce.payment.model.PaymentMethod;
import com.example.ecommerce.payment.service.PaymentService;
import com.example.ecommerce.product.service.ProductService;
import com.example.ecommerce.user.model.UserRole;
import com.example.ecommerce.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** A customer can only check out their own cart: checkout creates a payment, so it falls under the payment IDOR fix. */
class CheckoutAccessTest {

    private final UserService userService = mock(UserService.class);
    private final PaymentService paymentService = mock(PaymentService.class);
    private final CheckoutFacade checkoutFacade = new CheckoutFacade(
            userService, mock(CartService.class), mock(ProductService.class), paymentService,
            mock(OrderRepository.class), new OrderStateResolver(List.of()), mock(ApplicationEventPublisher.class));

    @Test
    void cannotCheckOutAnotherUsersCart() {
        CheckoutRequest request = new CheckoutRequest("victim", PaymentMethod.VNPAY, null, null);
        AuthenticatedUser attacker = new AuthenticatedUser("attacker", "a@test.com", UserRole.CUSTOMER);

        BusinessException ex = assertThrows(BusinessException.class, () -> checkoutFacade.checkout(request, attacker));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verifyNoInteractions(userService);
        verify(paymentService, never()).processPayment(any());
    }

    @Test
    void missingUserIdIsRejected() {
        CheckoutRequest request = new CheckoutRequest(null, PaymentMethod.COD, null, null);
        AuthenticatedUser user = new AuthenticatedUser("u1", "u1@test.com", UserRole.CUSTOMER);

        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BusinessException.class, () -> checkoutFacade.checkout(request, user)).getErrorCode());
    }
}
