package ru.itmo.vehicle.domain;

import javax.persistence.*;
import java.time.ZonedDateTime;

@Entity
@Table(name = "storage_cleanup_task",
        indexes = {
                @Index(name = "idx_storage_cleanup_task_status_next", columnList = "status, next_attempt_at"),
                @Index(name = "idx_storage_cleanup_task_created", columnList = "created_at")
        })
public class StorageCleanupTask {

    public enum Status {
        PENDING,   // ожидает обработки
        COMPLETED, // объект успешно удалён
        FAILED     // превышено число попыток, требует ручного вмешательства
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "object_key", nullable = false, length = 500)
    private String objectKey;

    @Column(name = "bucket", nullable = false, length = 200)
    private String bucket;

    @Column(name = "attempts", nullable = false)
    private Integer attempts;

    @Column(name = "max_attempts", nullable = false)
    private Integer maxAttempts;

    @Column(name = "last_error", length = 4000)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    @Convert(converter = ZonedDateTimeConverter.class)
    private ZonedDateTime createdAt;

    @Column(name = "next_attempt_at", nullable = false)
    @Convert(converter = ZonedDateTimeConverter.class)
    private ZonedDateTime nextAttemptAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;

    public StorageCleanupTask() {
    }

    public StorageCleanupTask(String objectKey, String bucket, Integer attempts, Integer maxAttempts,
                              String lastError, ZonedDateTime createdAt, ZonedDateTime nextAttemptAt, Status status) {
        this.objectKey = objectKey;
        this.bucket = bucket;
        this.attempts = attempts;
        this.maxAttempts = maxAttempts;
        this.lastError = lastError;
        this.createdAt = createdAt;
        this.nextAttemptAt = nextAttemptAt;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public Integer getAttempts() {
        return attempts;
    }

    public void setAttempts(Integer attempts) {
        this.attempts = attempts;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(Integer maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public ZonedDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(ZonedDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public ZonedDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public void setNextAttemptAt(ZonedDateTime nextAttemptAt) {
        this.nextAttemptAt = nextAttemptAt;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }
}
