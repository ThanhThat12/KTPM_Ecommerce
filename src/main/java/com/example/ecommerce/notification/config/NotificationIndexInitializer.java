package com.example.ecommerce.notification.config;

import com.example.ecommerce.notification.model.Notification;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.IndexResolver;
import org.springframework.stereotype.Component;

/**
 * Creates the indexes declared on {@link Notification} (@Indexed / @CompoundIndex).
 * Done here for this module only, instead of the global auto-index-creation switch,
 * so the collections of other modules are left untouched.
 */
@Component
@RequiredArgsConstructor
class NotificationIndexInitializer {

    private final MongoTemplate mongoTemplate;

    @EventListener(ApplicationReadyEvent.class)
    void createIndexes() {
        IndexOperations indexes = mongoTemplate.indexOps(Notification.class);
        IndexResolver.create(mongoTemplate.getConverter().getMappingContext())
                .resolveIndexFor(Notification.class)
                .forEach(indexes::createIndex);
    }
}
