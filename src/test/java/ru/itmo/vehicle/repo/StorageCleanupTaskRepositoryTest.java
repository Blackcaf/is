package ru.itmo.vehicle.repo;

import org.hibernate.LockOptions;
import org.junit.jupiter.api.Test;
import ru.itmo.vehicle.domain.StorageCleanupTask;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.TypedQuery;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StorageCleanupTaskRepositoryTest {

    @Test
    @SuppressWarnings("unchecked")
    void claimPendingTasksUsesSkipLockedAndMarksTasksProcessing() {
        EntityManager em = mock(EntityManager.class);
        TypedQuery<StorageCleanupTask> query = mock(TypedQuery.class);
        StorageCleanupTask task = new StorageCleanupTask();
        task.setId(1L);
        task.setStatus(StorageCleanupTask.Status.PENDING);
        ZonedDateTime now = ZonedDateTime.now();

        when(em.createQuery(anyString(), eq(StorageCleanupTask.class))).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setLockMode(any(LockModeType.class))).thenReturn(query);
        when(query.setHint(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(task));

        StorageCleanupTaskRepository repository = new StorageCleanupTaskRepository(em);
        List<StorageCleanupTask> result = repository.claimPendingTasks(now);

        org.mockito.ArgumentCaptor<String> queryCaptor =
                org.mockito.ArgumentCaptor.forClass(String.class);
        verify(em).createQuery(queryCaptor.capture(), eq(StorageCleanupTask.class));
        String jpql = queryCaptor.getValue();
        assertTrue(jpql.contains("t.status = :status"));
        assertTrue(jpql.contains("t.nextAttemptAt <= :now"));
        verify(query).setParameter("status", StorageCleanupTask.Status.PENDING);
        verify(query).setParameter("now", now);
        verify(query).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        verify(query).setHint("javax.persistence.lock.timeout", LockOptions.SKIP_LOCKED);
        verify(em).flush();
        assertEquals(StorageCleanupTask.Status.PROCESSING, task.getStatus());
        assertEquals(1, result.size());
        assertSame(task, result.get(0));
    }
}
