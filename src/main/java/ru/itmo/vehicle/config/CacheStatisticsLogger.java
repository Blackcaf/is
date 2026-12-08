package ru.itmo.vehicle.config;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
    private final Statistics statistics;
    private final AtomicBoolean enabled;
    public CacheStatisticsLogger(EntityManagerFactory emf, @Value("${app.cache.statistics.enabled:false}") boolean enabled) {
        this.statistics = emf.unwrap(SessionFactory.class).getStatistics();
        this.enabled = new AtomicBoolean(enabled);
    }
    public boolean setEnabled(boolean value) { enabled.set(value); return value; }
    public boolean isEnabled() { return enabled.get(); }
    public long getHits() { return statistics.getSecondLevelCacheHitCount(); }
    public long getMisses() { return statistics.getSecondLevelCacheMissCount(); }
    @Around("within(ru.itmo.vehicle.service..*) && execution(public * *(..))")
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
        String configured = System.getProperty("app.cache.statistics.log-file");
        String serverLogDir = System.getProperty("jboss.server.log.dir", "logs");
        Path file = configured == null || configured.isBlank()
                ? Path.of(serverLogDir, "jpa-l2-cache-statistics.log")
                : Path.of(configured);
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, message + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            System.err.println("Could not write JPA L2 cache statistics: " + exception.getMessage());
        }
    }
}
