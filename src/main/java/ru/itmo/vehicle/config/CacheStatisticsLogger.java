package ru.itmo.vehicle.config;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import javax.persistence.EntityManagerFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicBoolean;

@Aspect @Component
public class CacheStatisticsLogger {
    private static final Logger log = LoggerFactory.getLogger(CacheStatisticsLogger.class);

    private final Statistics statistics;
    private final AtomicBoolean enabled;
    private final Path logFile;
    public CacheStatisticsLogger(EntityManagerFactory emf,
                                 @Value("${app.cache.statistics.enabled:false}") boolean enabled,
                                 @Value("${app.cache.statistics.log-file:}") String logFile) {
        this.statistics = emf.unwrap(SessionFactory.class).getStatistics();
        this.enabled = new AtomicBoolean(enabled);
        this.logFile = logFile == null || logFile.isBlank()
                ? Path.of(System.getProperty("jboss.server.log.dir", "logs"), "jpa-l2-cache-statistics.log")
                : Path.of(logFile);
    }
    public boolean setEnabled(boolean value) { enabled.set(value); return value; }
    public boolean isEnabled() { return enabled.get(); }
    public long getHits() { return statistics.getSecondLevelCacheHitCount(); }
    public long getMisses() { return statistics.getSecondLevelCacheMissCount(); }
    @Around("within(ru.itmo.vehicle.service..*) && execution(public * *(..)) "
            + "&& @annotation(org.springframework.transaction.annotation.Transactional)")
    public Object logCacheUsage(ProceedingJoinPoint invocation) throws Throwable {
        if (!enabled.get()) return invocation.proceed();
        long hits = statistics.getSecondLevelCacheHitCount();
        long misses = statistics.getSecondLevelCacheMissCount();
        try { return invocation.proceed(); }
        finally {
            long h = statistics.getSecondLevelCacheHitCount() - hits;
            long m = statistics.getSecondLevelCacheMissCount() - misses;
            String message = String.format("JPA L2 cache %s: hits=%d, misses=%d",
                    invocation.getSignature().toShortString(), h, m);
            appendToLogFile(message);
        }
    }

    private synchronized void appendToLogFile(String message) {
        Path file = logFile;
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, message + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            log.error("Could not write JPA L2 cache statistics to {}", file, exception);
        }
    }
}
