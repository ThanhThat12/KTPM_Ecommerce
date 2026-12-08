package com.example.ecommerce.notification.service;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.common.security.AuthenticatedUser;
import com.example.ecommerce.notification.dto.NotificationRequest;
import com.example.ecommerce.notification.dto.NotificationResponse;
import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import com.example.ecommerce.notification.model.NotificationStatus;
import com.example.ecommerce.notification.repository.NotificationRepository;
import com.example.ecommerce.notification.service.factory.EmailNotificationSender;
import com.example.ecommerce.notification.service.factory.InAppNotificationSender;
import com.example.ecommerce.notification.service.factory.NotificationDeliveryException;
import com.example.ecommerce.notification.service.factory.NotificationSender;
import com.example.ecommerce.notification.service.factory.NotificationSenderFactory;
import com.example.ecommerce.notification.service.factory.SmsNotificationSender;
import com.example.ecommerce.user.model.User;
import com.example.ecommerce.user.model.UserRole;
import com.example.ecommerce.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real senders and factory (they only log), mocked repository and user lookup. */
class NotificationServiceTest {

    private static final AuthenticatedUser OWNER = new AuthenticatedUser("u1", "u1@test.com", UserRole.CUSTOMER);
    private static final AuthenticatedUser OTHER = new AuthenticatedUser("u2", "u2@test.com", UserRole.CUSTOMER);
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser("admin", "admin@test.com", UserRole.ADMIN);

    private NotificationRepository repository;
    private UserService userService;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repository = mock(NotificationRepository.class);
        when(repository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
        userService = mock(UserService.class);
        givenUser("u1", "u1@test.com", "0900000000");
        service = newService(List.of(new EmailNotificationSender(), new InAppNotificationSender(), new SmsNotificationSender()));
    }

    // ---- send ----

    @Test
    void recipientComesFromUserProfileForEachChannel() {
        assertEquals("u1@test.com", service.send(request(NotificationChannel.EMAIL)).recipient());
        assertEquals("0900000000", service.send(request(NotificationChannel.SMS)).recipient());
        assertEquals("u1", service.send(request(NotificationChannel.IN_APP)).recipient());
    }

    @Test
    void deliveredNotificationIsSent() {
        NotificationResponse res = service.send(request(NotificationChannel.IN_APP));

        assertEquals(NotificationStatus.SENT, res.status());
        assertNull(res.failureReason());
        assertEquals(false, res.read());
    }

    @Test
    void brokenChannelIsStoredAsFailedNotThrown() {
        NotificationSender broken = mock(NotificationSender.class);
        when(broken.channel()).thenReturn(NotificationChannel.EMAIL);
        org.mockito.Mockito.doThrow(new NotificationDeliveryException("Mailbox full")).when(broken).send(any());
        service = newService(List.of(broken));

        NotificationResponse res = service.send(request(NotificationChannel.EMAIL));

        assertEquals(NotificationStatus.FAILED, res.status());
        assertEquals("Mailbox full", res.failureReason());
        verify(repository).save(any(Notification.class));
    }

    @Test
    void userWithoutPhoneGetsFailedSms() {
        givenUser("u1", "u1@test.com", null);

        NotificationResponse res = service.send(request(NotificationChannel.SMS));

        assertEquals(NotificationStatus.FAILED, res.status());
        assertEquals("User has no phone number", res.failureReason());
    }

    @Test
    void unexpectedErrorIsStoredWithGenericReasonNotItsMessage() {
        NotificationSender broken = mock(NotificationSender.class);
        when(broken.channel()).thenReturn(NotificationChannel.IN_APP);
        org.mockito.Mockito.doThrow(new IllegalStateException("Connection refused: smtp.internal:25")).when(broken).send(any());
        service = newService(List.of(broken));

        NotificationResponse res = service.send(request(NotificationChannel.IN_APP));

        assertEquals(NotificationStatus.FAILED, res.status());
        assertEquals(NotificationService.GENERIC_FAILURE_REASON, res.failureReason());
    }

    @Test
    void longFailureReasonIsTruncated() {
        NotificationSender broken = mock(NotificationSender.class);
        when(broken.channel()).thenReturn(NotificationChannel.IN_APP);
        org.mockito.Mockito.doThrow(new NotificationDeliveryException("x".repeat(5000))).when(broken).send(any());
        service = newService(List.of(broken));

        assertEquals(NotificationService.MAX_FAILURE_REASON_LENGTH,
                service.send(request(NotificationChannel.IN_APP)).failureReason().length());
    }

    @Test
    void rejectsMissingOrTooLongFields() {
        assertInvalid(null);
        assertInvalid(new NotificationRequest(null, NotificationChannel.IN_APP, "t", "c"));
        assertInvalid(new NotificationRequest("u1", null, "t", "c"));
        assertInvalid(new NotificationRequest("u1", NotificationChannel.IN_APP, "  ", "c"));
        assertInvalid(new NotificationRequest("u1", NotificationChannel.IN_APP, "t", null));
        assertInvalid(new NotificationRequest("u1", NotificationChannel.IN_APP,
                "t".repeat(NotificationService.MAX_TITLE_LENGTH + 1), "c"));
        assertInvalid(new NotificationRequest("u1", NotificationChannel.IN_APP, "t",
                "c".repeat(NotificationService.MAX_CONTENT_LENGTH + 1)));
        verify(repository, never()).save(any());
    }

    @Test
    void unknownUserIsNotFoundAndNothingIsStored() {
        when(userService.getEntityById("ghost")).thenThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.send(new NotificationRequest("ghost", NotificationChannel.IN_APP, "t", "c")));

        assertEquals(ErrorCode.USER_NOT_FOUND, ex.getErrorCode());
        verify(repository, never()).save(any());
    }

    // ---- getByUserId ----

    @Test
    void ownerAndAdminSeeInAppInbox() {
        when(repository.findByUserIdAndChannelOrderByCreatedAtDesc("u1", NotificationChannel.IN_APP))
                .thenReturn(List.of(notification("n1", "u1", false)));

        assertEquals(1, service.getByUserId("u1", OWNER).size());
        assertEquals(1, service.getByUserId("u1", ADMIN).size());
    }

    @Test
    void otherCustomerCannotReadInbox() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.getByUserId("u1", OTHER));

        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(repository, never()).findByUserIdAndChannelOrderByCreatedAtDesc(any(), any());
    }

    // ---- markAsRead ----

    @Test
    void ownerMarksAsRead() {
        when(repository.findById("n1")).thenReturn(Optional.of(notification("n1", "u1", false)));

        assertTrue(service.markAsRead("n1", OWNER).read());
        verify(repository).save(any(Notification.class));
    }

    @Test
    void markingAlreadyReadDoesNotWriteAgain() {
        when(repository.findById("n1")).thenReturn(Optional.of(notification("n1", "u1", true)));

        assertTrue(service.markAsRead("n1", OWNER).read());
        verify(repository, never()).save(any());
    }

    @Test
    void otherCustomerAndAdminCannotMarkSomeoneElsesNotification() {
        when(repository.findById("n1")).thenReturn(Optional.of(notification("n1", "u1", false)));

        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BusinessException.class, () -> service.markAsRead("n1", OTHER)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BusinessException.class, () -> service.markAsRead("n1", ADMIN)).getErrorCode());
        verify(repository, never()).save(any());
    }

    @Test
    void unknownNotificationIsNotFound() {
        when(repository.findById("missing")).thenReturn(Optional.empty());

        assertEquals(ErrorCode.NOTIFICATION_NOT_FOUND,
                assertThrows(BusinessException.class, () -> service.markAsRead("missing", OWNER)).getErrorCode());
    }

    // ---- helpers ----

    private NotificationService newService(List<NotificationSender> senders) {
        return new NotificationService(repository, new NotificationSenderFactory(senders), userService);
    }

    private void givenUser(String id, String email, String phone) {
        User user = User.builder().email(email).phone(phone).build();
        user.setId(id);
        when(userService.getEntityById(id)).thenReturn(user);
    }

    private static NotificationRequest request(NotificationChannel channel) {
        return new NotificationRequest("u1", channel, " Order Confirmed #o1 ", "Thanks!");
    }

    private static Notification notification(String id, String userId, boolean read) {
        Notification n = Notification.builder().userId(userId).channel(NotificationChannel.IN_APP).read(read).build();
        n.setId(id);
        return n;
    }

    private void assertInvalid(NotificationRequest request) {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.send(request));
        assertEquals(ErrorCode.INVALID_REQUEST, ex.getErrorCode());
    }
}
