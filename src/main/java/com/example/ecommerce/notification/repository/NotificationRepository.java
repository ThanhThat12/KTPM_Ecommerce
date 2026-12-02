package com.example.ecommerce.notification.repository;

import com.example.ecommerce.notification.model.Notification;
import com.example.ecommerce.notification.model.NotificationChannel;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface NotificationRepository extends MongoRepository<Notification, String> {

    List<Notification> findByUserIdAndChannelOrderByCreatedAtDesc(String userId, NotificationChannel channel);
}
