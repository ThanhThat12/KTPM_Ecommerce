package com.example.ecommerce.notification.service.factory;

import com.example.ecommerce.common.exception.BusinessException;
import com.example.ecommerce.common.exception.ErrorCode;
import com.example.ecommerce.notification.model.NotificationChannel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NotificationSenderFactoryTest {

    @Test
    void returnsTheSenderRegisteredForEachChannel() {
        NotificationSenderFactory factory = new NotificationSenderFactory(List.of(
                new EmailNotificationSender(), new InAppNotificationSender(), new SmsNotificationSender()));

        assertInstanceOf(EmailNotificationSender.class, factory.getSender(NotificationChannel.EMAIL));
        assertInstanceOf(InAppNotificationSender.class, factory.getSender(NotificationChannel.IN_APP));
        assertInstanceOf(SmsNotificationSender.class, factory.getSender(NotificationChannel.SMS));
    }

    @Test
    void channelWithoutSenderIsRejected() {
        NotificationSenderFactory factory = new NotificationSenderFactory(List.of(new InAppNotificationSender()));

        BusinessException ex = assertThrows(BusinessException.class, () -> factory.getSender(NotificationChannel.SMS));
        assertEquals(ErrorCode.INVALID_REQUEST, ex.getErrorCode());
    }
}
