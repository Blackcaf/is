package ru.itmo.vehicle.repo;

import org.hibernate.LockOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import ru.itmo.vehicle.domain.StorageCleanupTask;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.LockModeType;
import javax.persistence.TypedQuery;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class StorageCleanupTaskRepository {
    private static final String LOCK_TIMEOUT_HINT = "javax.persistence.lock.timeout";

    private final EntityManager em;

    @Autowired
    public StorageCleanupTaskRepository(EntityManagerFactory entityManagerFactory) {
        this(EntityManagerSupport.sharedEntityManager(entityManagerFactory));
    }

    StorageCleanupTaskRepository(EntityManager em) {
        this.em = em;
    }

    public StorageCleanupTask save(StorageCleanupTask task) {
        if (task.getId() == null) {
            em.persist(task);
            return task;
        }
        return em.merge(task);
    }

    public List<StorageCleanupTask> claimPendingTasks(ZonedDateTime now) {
        TypedQuery<StorageCleanupTask> query = em.createQuery(
                "SELECT t FROM StorageCleanupTask t " +
                "WHERE t.status = :status AND t.nextAttemptAt <= :now " +
                "ORDER BY t.nextAttemptAt",
                StorageCleanupTask.class);
        query.setParameter("status", StorageCleanupTask.Status.PENDING);
        query.setParameter("now", now);
        query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        query.setHint(LOCK_TIMEOUT_HINT, LockOptions.SKIP_LOCKED);
        List<StorageCleanupTask> tasks = query.getResultList();
        for (StorageCleanupTask task : tasks) {
            task.setStatus(StorageCleanupTask.Status.PROCESSING);
        }
        if (!tasks.isEmpty()) {
            em.flush();
        }
        return tasks;
    }

    public Optional<StorageCleanupTask> findById(Long id) {
        return Optional.ofNullable(em.find(StorageCleanupTask.class, id));
    }

    public List<StorageCleanupTask> findByStatus(StorageCleanupTask.Status status) {
        TypedQuery<StorageCleanupTask> query = em.createQuery(
                "SELECT t FROM StorageCleanupTask t WHERE t.status = :status ORDER BY t.createdAt DESC",
                StorageCleanupTask.class);
        query.setParameter("status", status);
        return query.getResultList();
    }

    public void markCompleted(Long id) {
        StorageCleanupTask task = em.find(StorageCleanupTask.class, id);
        if (task != null) {
            task.setStatus(StorageCleanupTask.Status.COMPLETED);
            em.merge(task);
        }
    }

    public void markFailed(Long id) {
        StorageCleanupTask task = em.find(StorageCleanupTask.class, id);
        if (task != null) {
            task.setStatus(StorageCleanupTask.Status.FAILED);
            em.merge(task);
        }
    }
}
