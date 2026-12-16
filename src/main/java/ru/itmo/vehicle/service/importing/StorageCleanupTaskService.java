package ru.itmo.vehicle.service.importing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.vehicle.domain.StorageCleanupTask;
import ru.itmo.vehicle.repo.StorageCleanupTaskRepository;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;

@Service
public class StorageCleanupTaskService {
    private static final Logger log = LoggerFactory.getLogger(StorageCleanupTaskService.class);

    private final StorageCleanupTaskRepository taskRepository;

    public StorageCleanupTaskService(StorageCleanupTaskRepository taskRepository) {
        this.taskRepository = taskRepository;
    }

    @Transactional
    public List<StorageCleanupTask> claimPendingTasks(ZonedDateTime now) {
        return taskRepository.claimPendingTasks(now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void scheduleCleanup(String objectKey, String bucket, String lastError,
                                int maxAttempts, long retryDelayMillis) {
        ZonedDateTime now = ZonedDateTime.now();
        StorageCleanupTask task = new StorageCleanupTask();
        task.setObjectKey(objectKey);
        task.setBucket(bucket);
        task.setAttempts(0);
        task.setMaxAttempts(maxAttempts);
        task.setLastError(lastError);
        task.setCreatedAt(now);
        task.setNextAttemptAt(now.plus(Duration.ofMillis(retryDelayMillis)));
        task.setStatus(StorageCleanupTask.Status.PENDING);
        taskRepository.save(task);
        log.info("Запланирована повторная очистка объекта {} из bucket {}, первая попытка через {} мс",
                objectKey, bucket, retryDelayMillis);
    }

    @Transactional
    public void markCompleted(Long taskId) {
        taskRepository.markCompleted(taskId);
    }

    @Transactional
    public void releaseClaim(Long taskId) {
        StorageCleanupTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null || task.getStatus() != StorageCleanupTask.Status.PROCESSING) {
            return;
        }
        task.setStatus(StorageCleanupTask.Status.PENDING);
        task.setNextAttemptAt(ZonedDateTime.now());
        taskRepository.save(task);
        log.warn("Задача {} возвращена в PENDING для повторной обработки", taskId);
    }

    @Transactional
    public void recordAttemptFailure(Long taskId, String errorMessage) {
        StorageCleanupTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        int attempts = task.getAttempts() + 1;
        task.setAttempts(attempts);
        task.setLastError(errorMessage);
        if (attempts >= task.getMaxAttempts()) {
            task.setStatus(StorageCleanupTask.Status.FAILED);
            taskRepository.save(task);
            log.error("Объект {} из bucket {} не удалён после {} попыток, задача {} помечена как FAILED",
                    task.getObjectKey(), task.getBucket(), attempts, task.getId());
        } else {
            long backoffMillis = (long) Math.pow(2, attempts) * 5000L;
            task.setNextAttemptAt(ZonedDateTime.now().plus(Duration.ofMillis(backoffMillis)));
            task.setStatus(StorageCleanupTask.Status.PENDING);
            taskRepository.save(task);
            log.warn("Попытка {} из {} удалить объект {} не удалась, следующая попытка через {} мс",
                    attempts, task.getMaxAttempts(), task.getObjectKey(), backoffMillis);
        }
    }
}
