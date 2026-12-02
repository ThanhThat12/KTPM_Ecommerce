package com.example.ecommerce.notification;

import com.example.ecommerce.common.event.OrderPlacedEvent;
import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.dto.NotificationResponse;
import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import com.example.ecommerce.notification.model.NotificationStatus;
import com.example.ecommerce.notification.repository.NotificationRepository;
import com.example.ecommerce.notification.service.NotificationService;
import com.example.ecommerce.notification.service.OrderNotificationListener;
import com.example.ecommerce.notification.service.factory.EmailNotificationSender;
import com.example.ecommerce.notification.service.factory.InAppNotificationSender;
import com.example.ecommerce.notification.service.factory.NotificationSender;
import com.example.ecommerce.notification.service.factory.NotificationSenderFactory;
import com.example.ecommerce.notification.service.factory.SmsNotificationSender;
import com.example.ecommerce.user.model.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationServiceTest {

    private NotificationRepository repository;
    private NotificationService service;

    private final AuthenticatedUser owner = new AuthenticatedUser("u1", "u1@test.vn", UserRole.CUSTOMER);
    private final AuthenticatedUser stranger = new AuthenticatedUser("u2", "u2@test.vn", UserRole.CUSTOMER);

    @BeforeEach
    void setUp() {
        repository = mock(NotificationRepository.class);
        when(repository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
        service = new NotificationService(repository, defaultFactory());
    }

    private static NotificationSenderFactory defaultFactory() {
        return new NotificationSenderFactory(List.of(
                new EmailNotificationSender(), new InAppNotificationSender(), new SmsNotificationSender()));
    }

    @Test
    void factoryResolvesEveryChannelIncludingNewSms() {
        NotificationSenderFactory factory = defaultFactory();
        assertInstanceOf(EmailNotificationSender.class, factory.getSender(NotificationChannel.EMAIL));
        assertInstanceOf(InAppNotificationSender.class, factory.getSender(NotificationChannel.IN_APP));
        assertInstanceOf(SmsNotificationSender.class, factory.getSender(NotificationChannel.SMS));
    }

    @Test
    void successfulSendIsMarkedSent() {
        NotificationResponse res = service.send(
                new NotificationRequest("u1", "u1@test.vn", NotificationChannel.EMAIL, "Hi", "Body"));
        assertEquals(NotificationStatus.SENT, res.status());
    }

    @Test
    void failingChannelIsRecordedAsFailedInsteadOfThrowing() {
        NotificationSender broken = mock(NotificationSender.class);
        when(broken.channel()).thenReturn(NotificationChannel.EMAIL);
        doThrow(new RuntimeException("SMTP down")).when(broken).send(any());
        NotificationService withBrokenEmail = new NotificationService(
                repository, new NotificationSenderFactory(List.of(broken)));

        NotificationResponse res = withBrokenEmail.send(
                new NotificationRequest("u1", "u1@test.vn", NotificationChannel.EMAIL, "Hi", "Body"));

        assertEquals(NotificationStatus.FAILED, res.status());
    }

    @Test
    void smsWithoutPhoneNumberFails() {
        NotificationResponse res = service.send(
                new NotificationRequest("u1", null, NotificationChannel.SMS, "Hi", "Body"));
        assertEquals(NotificationStatus.FAILED, res.status());
    }

    @Test
    void strangerCannotReadOrMarkNotificationsOfOwner() {
        assertThrows(BusinessException.class, () -> service.getByUserId("u1", stranger));

        Notification n = Notification.builder().userId("u1").title("Hi").build();
        when(repository.findById("n1")).thenReturn(Optional.of(n));
        BusinessException ex = assertThrows(BusinessException.class, () -> service.markAsRead("n1", stranger));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());

        assertTrue(service.markAsRead("n1", owner).read());
    }

    @Test
    void markAllAsReadUpdatesEveryUnreadNotification() {
        List<Notification> unread = new ArrayList<>(List.of(
                Notification.builder().userId("u1").title("A").build(),
                Notification.builder().userId("u1").title("B").build()));
        when(repository.findByUserIdAndReadFalse("u1")).thenReturn(unread);

        assertEquals(2, service.markAllAsRead(owner));
        assertTrue(unread.stream().allMatch(Notification::isRead));
    }

    @Test
    void listenerSendsEmailAndInAppAndNeverPropagatesErrors() {
        NotificationService failing = mock(NotificationService.class);
        when(failing.send(any())).thenThrow(new RuntimeException("db down"));
        OrderNotificationListener listener = new OrderNotificationListener(failing);

        OrderPlacedEvent event = new OrderPlacedEvent("o1", "u1", "u1@test.vn",
                new BigDecimal("100000"), List.of(), Instant.now());

        assertDoesNotThrow(() -> listener.onOrderPlaced(event));
        verify(failing, times(2)).send(any());
    }
}
