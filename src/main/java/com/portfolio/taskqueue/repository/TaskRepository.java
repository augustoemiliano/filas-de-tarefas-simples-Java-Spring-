package com.portfolio.taskqueue.repository;

import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface TaskRepository extends JpaRepository<TaskEntity, UUID> {

    List<TaskEntity> findAllByOrderByCreatedAtDesc();

    List<TaskEntity> findAllByStatusOrderByCreatedAtDesc(TaskStatus status);

    List<TaskEntity> findAllByTypeOrderByCreatedAtDesc(TaskType type);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<TaskEntity> findByStatusInOrderByCreatedAtAsc(Collection<TaskStatus> statuses, Pageable pageable);
}
