package com.example.ecommerce.media.config;

import com.example.ecommerce.media.model.MediaAsset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.IndexResolver;
import org.springframework.stereotype.Component;

/**
 * Creates the indexes declared on {@link MediaAsset} (@Indexed / @CompoundIndex).
 * Done here for this module only, instead of the global auto-index-creation switch,
 * so the collections of other modules are left untouched.
 * A failure (e.g. old duplicate rows blocking a unique index) is only logged:
 * a missing index must never stop the whole application from starting.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class MediaAssetIndexInitializer {

    private final MongoTemplate mongoTemplate;

    @EventListener(ApplicationReadyEvent.class)
    void createIndexes() {
        IndexOperations indexes = mongoTemplate.indexOps(MediaAsset.class);
        IndexResolver.create(mongoTemplate.getConverter().getMappingContext())
                .resolveIndexFor(MediaAsset.class)
                .forEach(index -> {
                    try {
                        indexes.createIndex(index);
                    } catch (RuntimeException ex) {
                        log.warn("Could not create index {} on MediaAsset: {}", index.getIndexKeys(), ex.getMessage());
                    }
                });
    }
}
