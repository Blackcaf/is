package ru.itmo.vehicle.service.importing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.itmo.vehicle.domain.StorageCleanupTask;
import ru.itmo.vehicle.repo.StorageCleanupTaskRepository;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StorageCleanupServiceTest {
    private static final String BUCKET = "vehicle-imports";
    private static final String KEY = "imports/file.csv";

    private final Map<Long, StorageCleanupTask> tasks = new LinkedHashMap<>();
    private final AtomicLong idSequence = new AtomicLong(1);

    private StorageCleanupTaskRepository repository;
    private ImportFileStorage fileStorage;
    private StorageCleanupService service;

    @BeforeEach
    void setUp() {
        repository = mock(StorageCleanupTaskRepository.class);
        when(repository.save(any(StorageCleanupTask.class))).thenAnswer(invocation -> {
            StorageCleanupTask task = invocation.getArgument(0);
            if (task.getId() == null) {
                task.setId(idSequence.getAndIncrement());
            }
            tasks.put(task.getId(), task);
            return task;
        });
        when(repository.findById(anyLong())).thenAnswer(invocation ->
                Optional.ofNullable(tasks.get(invocation.getArgument(0))));
        doAnswer(invocation -> {
            StorageCleanupTask task = tasks.get(invocation.getArgument(0));
            if (task != null) {
                task.setStatus(StorageCleanupTask.Status.COMPLETED);
            }
            return null;
        }).when(repository).markCompleted(anyLong());
        when(repository.claimPendingTasks(any(ZonedDateTime.class))).thenAnswer(invocation -> {
            ZonedDateTime now = invocation.getArgument(0);
            List<StorageCleanupTask> claimed = new ArrayList<>();
            for (StorageCleanupTask task : tasks.values()) {
                if (task.getStatus() == StorageCleanupTask.Status.PENDING
                        && !task.getNextAttemptAt().isAfter(now)) {
                    task.setStatus(StorageCleanupTask.Status.PROCESSING);
                    claimed.add(task);
                }
            }
            return claimed;
        });

        fileStorage = mock(ImportFileStorage.class);
        StorageCleanupTaskService taskService = new StorageCleanupTaskService(repository);
        service = new StorageCleanupService(fileStorage, taskService, true, 3, 60000L);
    }

    @Test
    void successfulCleanupMarksTaskCompleted() {
        StorageCleanupTask task = addTask(StorageCleanupTask.Status.PENDING, 0, 3,
                ZonedDateTime.now().minusSeconds(1));

        service.cleanupOrphanedObjects();

        assertEquals(StorageCleanupTask.Status.COMPLETED, task.getStatus());
        assertEquals(0, task.getAttempts());
        assertNull(task.getLastError());
        verify(fileStorage).deleteObject(BUCKET, KEY);
        verify(repository).markCompleted(task.getId());
    }

    @Test
    void deleteFailureIncrementsAttemptsAndSchedulesRetry() {
        StorageCleanupTask task = addTask(StorageCleanupTask.Status.PENDING, 0, 3,
                ZonedDateTime.now().minusSeconds(1));
        doThrow(new IllegalStateException("minio unavailable"))
                .when(fileStorage).deleteObject(BUCKET, KEY);

        ZonedDateTime before = ZonedDateTime.now();
        service.cleanupOrphanedObjects();
        ZonedDateTime after = ZonedDateTime.now();

        assertEquals(1, task.getAttempts());
        assertEquals(StorageCleanupTask.Status.PENDING, task.getStatus());
        assertEquals("minio unavailable", task.getLastError());
        assertTrue(task.getNextAttemptAt().isAfter(before.plusSeconds(9)));
        assertTrue(task.getNextAttemptAt().isBefore(after.plusSeconds(11)));
        verify(repository, never()).markCompleted(task.getId());
    }

    @Test
    void repeatedDeleteFailureUpdatesNextAttemptAt() {
        StorageCleanupTask task = addTask(StorageCleanupTask.Status.PENDING, 0, 5,
                ZonedDateTime.now().minusSeconds(1));
        doThrow(new IllegalStateException("minio unavailable"))
                .when(fileStorage).deleteObject(BUCKET, KEY);

        service.cleanupOrphanedObjects();
        ZonedDateTime firstNextAttemptAt = task.getNextAttemptAt();
        assertEquals(1, task.getAttempts());
        assertEquals(StorageCleanupTask.Status.PENDING, task.getStatus());

        task.setNextAttemptAt(ZonedDateTime.now().minusSeconds(1));
        service.cleanupOrphanedObjects();

        assertEquals(2, task.getAttempts());
        assertEquals(StorageCleanupTask.Status.PENDING, task.getStatus());
        assertTrue(task.getNextAttemptAt().isAfter(firstNextAttemptAt));
        verify(fileStorage, times(2)).deleteObject(BUCKET, KEY);
    }

    @Test
    void reachingMaxAttemptsMarksTaskFailed() {
        StorageCleanupTask task = addTask(StorageCleanupTask.Status.PENDING, 2, 3,
                ZonedDateTime.now().minusSeconds(1));
        doThrow(new IllegalStateException("still unavailable"))
                .when(fileStorage).deleteObject(BUCKET, KEY);

        service.cleanupOrphanedObjects();

        assertEquals(3, task.getAttempts());
        assertEquals(StorageCleanupTask.Status.FAILED, task.getStatus());
        assertEquals("still unavailable", task.getLastError());
        verify(repository, never()).markCompleted(task.getId());
    }

    @Test
    void taskNotYetDueIsNotProcessed() {
        StorageCleanupTask task = addTask(StorageCleanupTask.Status.PENDING, 0, 3,
                ZonedDateTime.now().plusMinutes(5));

        service.cleanupOrphanedObjects();

        assertEquals(StorageCleanupTask.Status.PENDING, task.getStatus());
        assertEquals(0, task.getAttempts());
        verifyNoInteractions(fileStorage);
        verify(repository, never()).markCompleted(anyLong());
    }

    @Test
    void statusUpdateFailureDoesNotCountAsDeleteFailure() {
        StorageCleanupTask task = addTask(StorageCleanupTask.Status.PENDING, 0, 3,
                ZonedDateTime.now().minusSeconds(1));
        doThrow(new IllegalStateException("db update failed"))
                .when(repository).markCompleted(task.getId());

        service.cleanupOrphanedObjects();

        assertEquals(0, task.getAttempts());
        assertEquals(StorageCleanupTask.Status.PENDING, task.getStatus());
        assertNull(task.getLastError());
        verify(fileStorage).deleteObject(BUCKET, KEY);
        verify(repository).markCompleted(task.getId());
    }

    private StorageCleanupTask addTask(StorageCleanupTask.Status status, int attempts, int maxAttempts,
                                       ZonedDateTime nextAttemptAt) {
        StorageCleanupTask task = new StorageCleanupTask();
        task.setId(idSequence.getAndIncrement());
        task.setObjectKey(KEY);
        task.setBucket(BUCKET);
        task.setStatus(status);
        task.setAttempts(attempts);
        task.setMaxAttempts(maxAttempts);
        task.setCreatedAt(ZonedDateTime.now().minusMinutes(1));
        task.setNextAttemptAt(nextAttemptAt);
        tasks.put(task.getId(), task);
        return task;
    }
}
