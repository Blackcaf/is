package ru.itmo.vehicle.repo;

import org.springframework.stereotype.Repository;
import ru.itmo.vehicle.domain.StorageCleanupTask;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.TypedQuery;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class StorageCleanupTaskRepository {
    private final EntityManager em;

    public StorageCleanupTaskRepository(EntityManagerFactory entityManagerFactory) {
        this.em = EntityManagerSupport.sharedEntityManager(entityManagerFactory);
    }

    public StorageCleanupTask save(StorageCleanupTask task) {
        if (task.getId() == null) {
            em.persist(task);
            return task;
        }
        return em.merge(task);
    }

    public List<StorageCleanupTask> findPendingTasks(ZonedDateTime before) {
        TypedQuery<StorageCleanupTask> query = em.createQuery(
                "SELECT t FROM StorageCleanupTask t WHERE t.status = :status AND t.nextAttemptAt <= :before",
                StorageCleanupTask.class);
        query.setParameter("status", StorageCleanupTask.Status.PENDING);
        query.setParameter("before", before);
        return query.getResultList();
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
