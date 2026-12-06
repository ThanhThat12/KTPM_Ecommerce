package com.example.ecommerce.media.config;

import com.example.ecommerce.media.model.MediaAsset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.IndexResolver;
import org.springframework.stereotype.Component;

/**
 * Creates the indexes declared on {@link MediaAsset} (@Indexed / @CompoundIndex).
 * Done here for this module only, instead of the global auto-index-creation switch,
 * so the collections of other modules are left untouched.
 * <p>
 * Runs once all singletons exist, which is before the web server starts accepting requests.
 * A failure (e.g. old duplicate rows blocking the unique index) is logged at ERROR but does not stop startup:
 * the app still works, but storedFilename uniqueness is then not enforced and must be fixed by hand.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class MediaAssetIndexInitializer implements SmartInitializingSingleton {

    private final MongoTemplate mongoTemplate;

    @Override
    public void afterSingletonsInstantiated() {
        IndexOperations indexes = mongoTemplate.indexOps(MediaAsset.class);
        IndexResolver.create(mongoTemplate.getConverter().getMappingContext())
                .resolveIndexFor(MediaAsset.class)
                .forEach(index -> {
                    try {
                        indexes.createIndex(index);
                    } catch (RuntimeException ex) {
                        log.error("Could not create index {} on MediaAsset; fix the data (e.g. duplicate storedFilename) and restart",
                                index.getIndexKeys(), ex);
                    }
                });
    }
}
