package com.alok.home.service;

import com.alok.home.audit.AuditEventClient;
import com.alok.home.audit.AuditEventRequest;
import com.alok.home.commons.utils.annotation.compiletime.CompileTimeInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@CompileTimeInfo(author = "Alok Singh")
@Slf4j
@Service
public class CacheService {

    private final AuditEventClient auditEventClient;

    public CacheService(AuditEventClient auditEventClient) {
        this.auditEventClient = auditEventClient;
    }
    //private CacheManager cacheManager;

    //public CacheService(CacheManager cacheManager) {
    //    this.cacheManager = cacheManager;
    //}

    public void evictAllCaches() {
        log.info("Evicting all caches!");
   //     cacheManager.getCacheNames().stream().forEach(cacheName -> cacheManager.getCache(cacheName).clear());
    }

    public void evictCacheByName(String cacheName) {
        log.info("Evicting cache: {}", cacheName);
   //     cacheManager.getCache(cacheName).clear();
    }

    @Scheduled(fixedRate = 3600000)
    public void evictAllCachesAtIntervals() {
        try {
            evictAllCaches();
            auditEventClient.record(new AuditEventRequest(
                    "system", "SCHEDULED_ACTIVITY", "home-api-service", "cache.evict-all",
                    null, null, "SUCCESS", null
            ));
        } catch (RuntimeException exception) {
            auditEventClient.record(new AuditEventRequest(
                    "system", "SCHEDULED_ACTIVITY", "home-api-service", "cache.evict-all",
                    null, null, "FAILURE", null
            ));
            throw exception;
        }
    }
}
