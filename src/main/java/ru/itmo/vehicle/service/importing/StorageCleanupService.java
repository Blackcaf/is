package ru.itmo.vehicle.service.importing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import ru.itmo.vehicle.domain.StorageCleanupTask;

import java.time.ZonedDateTime;
import java.util.List;

@Service
public class StorageCleanupService {
    private static final Logger log = LoggerFactory.getLogger(StorageCleanupService.class);

    private final ImportFileStorage fileStorage;
    private final StorageCleanupTaskService taskService;
    private final boolean enabled;
    private final int maxAttempts;
    private final long retryDelayMillis;

    public StorageCleanupService(ImportFileStorage fileStorage,
                                 StorageCleanupTaskService taskService,
                                 @Value("${app.storage.cleanup.enabled:true}") boolean enabled,
                                 @Value("${app.storage.cleanup.max-attempts:10}") int maxAttempts,
                                 @Value("${app.storage.cleanup.retry-delay-millis:60000}") long retryDelayMillis) {
        this.fileStorage = fileStorage;
        this.taskService = taskService;
        this.enabled = enabled;
        this.maxAttempts = maxAttempts;
        this.retryDelayMillis = retryDelayMillis;
    }

    public void scheduleCleanup(String objectKey, String bucket, String lastError) {
        taskService.scheduleCleanup(objectKey, bucket, lastError, maxAttempts, retryDelayMillis);
    }

    @Scheduled(fixedDelayString = "${app.storage.cleanup.fixed-delay-millis:30000}",
            initialDelayString = "${app.storage.cleanup.scheduler-initial-delay-millis:30000}")
    public void cleanupOrphanedObjects() {
        if (!enabled) {
            return;
        }
        List<StorageCleanupTask> pending = taskService.findPendingTasks(ZonedDateTime.now());
        if (pending.isEmpty()) {
            return;
        }
        log.info("Найдено {} задач на очистку объектов хранения", pending.size());
        for (StorageCleanupTask task : pending) {
            try {
                fileStorage.deleteObject(task.getBucket(), task.getObjectKey());
                taskService.markCompleted(task.getId());
                log.info("Объект {} успешно удалён из bucket {}, задача {} завершена",
                        task.getObjectKey(), task.getBucket(), task.getId());
            } catch (RuntimeException exception) {
                try {
                    taskService.recordAttemptFailure(task.getId(), exception.getMessage());
                } catch (RuntimeException updateException) {
                    log.error("Не удалось обновить задачу очистки {} после ошибки удаления объекта {}",
                            task.getId(), task.getObjectKey(), updateException);
                }
            }
        }
    }
}
