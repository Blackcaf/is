package ru.itmo.vehicle.service.importing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.vehicle.domain.StorageCleanupTask;
import ru.itmo.vehicle.repo.StorageCleanupTaskRepository;

import java.time.ZonedDateTime;
import java.util.List;

@Service
public class StorageCleanupService {
    private static final Logger log = LoggerFactory.getLogger(StorageCleanupService.class);

    private final ImportFileStorage fileStorage;
    private final StorageCleanupTaskRepository taskRepository;
    private final boolean enabled;
    private final int maxAttempts;
    private final long initialDelayMillis;
    private final long fixedDelayMillis;

    public StorageCleanupService(ImportFileStorage fileStorage,
                                 StorageCleanupTaskRepository taskRepository,
                                 @Value("${app.storage.cleanup.enabled:true}") boolean enabled,
                                 @Value("${app.storage.cleanup.max-attempts:10}") int maxAttempts,
                                 @Value("${app.storage.cleanup.initial-delay-millis:60000}") long initialDelayMillis,
                                 @Value("${app.storage.cleanup.fixed-delay-millis:300000}") long fixedDelayMillis) {
        this.fileStorage = fileStorage;
        this.taskRepository = taskRepository;
        this.enabled = enabled;
        this.maxAttempts = maxAttempts;
        this.initialDelayMillis = initialDelayMillis;
        this.fixedDelayMillis = fixedDelayMillis;
    }

    /**
     * Сохраняет задачу на повторную очистку объекта, если все быстрые попытки в deleteQuietly исчерпаны.
     * Вызывается из ImportService.compensate().
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void scheduleCleanup(String objectKey, String bucket, String lastError) {
        ZonedDateTime now = ZonedDateTime.now();
        StorageCleanupTask task = new StorageCleanupTask();
        task.setObjectKey(objectKey);
        task.setBucket(bucket);
        task.setAttempts(0);
        task.setMaxAttempts(maxAttempts);
        task.setLastError(lastError);
        task.setCreatedAt(now);
        task.setNextAttemptAt(now.plusSeconds(initialDelayMillis / 1000));
        task.setStatus(StorageCleanupTask.Status.PENDING);
        taskRepository.save(task);
        log.info("Запланирована повторная очистка объекта {} из bucket {}, первая попытка через {} мс",
                objectKey, bucket, initialDelayMillis);
    }

    /**
     * Фоновая задача: периодически проверяет pending задачи и пытается удалить объекты из MinIO.
     * Запускается с фиксированной задержкой fixedDelayMillis после завершения предыдущего выполнения.
     */
    @Scheduled(fixedDelayString = "${app.storage.cleanup.fixed-delay-millis:300000}",
            initialDelayString = "${app.storage.cleanup.initial-delay-millis:60000}")
    @Transactional
    public void cleanupOrphanedObjects() {
        if (!enabled) {
            return;
        }
        ZonedDateTime now = ZonedDateTime.now();
        List<StorageCleanupTask> pending = taskRepository.findPendingTasks(now);
        if (pending.isEmpty()) {
            return;
        }
        log.info("Найдено {} задач на очистку объектов хранения", pending.size());
        for (StorageCleanupTask task : pending) {
            try {
                fileStorage.deleteObject(task.getObjectKey());
                taskRepository.markCompleted(task.getId());
                log.info("Объект {} успешно удалён из bucket {}, задача {} завершена",
                        task.getObjectKey(), task.getBucket(), task.getId());
            } catch (Exception exception) {
                int attempts = task.getAttempts() + 1;
                task.setAttempts(attempts);
                task.setLastError(exception.getMessage());
                if (attempts >= task.getMaxAttempts()) {
                    task.setStatus(StorageCleanupTask.Status.FAILED);
                    taskRepository.save(task);
                    log.error("Объект {} из bucket {} не удалён после {} попыток, задача {} помечена как FAILED",
                            task.getObjectKey(), task.getBucket(), attempts, task.getId());
                } else {
                    long backoffMillis = (long) Math.pow(2, attempts) * 5000L;
                    task.setNextAttemptAt(now.plusNanos(backoffMillis * 1_000_000L));
                    task.setStatus(StorageCleanupTask.Status.PENDING);
                    taskRepository.save(task);
                    log.warn("Попытка {} из {} удалить объект {} не удалась, следующая попытка через {} мс",
                            attempts, task.getMaxAttempts(), task.getObjectKey(), backoffMillis);
                }
            }
        }
    }
}
