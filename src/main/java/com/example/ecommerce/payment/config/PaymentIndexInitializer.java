package com.example.ecommerce.payment.config;

import com.example.ecommerce.payment.model.Payment;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.IndexResolver;
import org.springframework.stereotype.Component;

/**
 * Creates the indexes declared on {@link Payment} (@Indexed / @CompoundIndex).
 * Done here for this module only, instead of the global auto-index-creation switch,
 * so the collections of other modules are left untouched.
 */
@Component
@RequiredArgsConstructor
class PaymentIndexInitializer {

    private final MongoTemplate mongoTemplate;

    @EventListener(ApplicationReadyEvent.class)
    void createIndexes() {
        IndexOperations indexes = mongoTemplate.indexOps(Payment.class);
        IndexResolver.create(mongoTemplate.getConverter().getMappingContext())
                .resolveIndexFor(Payment.class)
                .forEach(indexes::createIndex);
    }
}
