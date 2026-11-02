package com.portfolio.taskqueue.repository;

import com.portfolio.taskqueue.entity.TaskEntity;
import com.portfolio.taskqueue.enums.TaskStatus;
import com.portfolio.taskqueue.enums.TaskType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface TaskRepository extends JpaRepository<TaskEntity, UUID> {

    List<TaskEntity> findAllByOrderByCreatedAtDesc();

    List<TaskEntity> findAllByStatusOrderByCreatedAtDesc(TaskStatus status);

    List<TaskEntity> findAllByTypeOrderByCreatedAtDesc(TaskType type);

    /** Candidatas ao próximo lote (mais antigas primeiro). Não reserva nada: ver {@link #claim}. */
    @Query("select t.id from TaskEntity t where t.status in :statuses order by t.createdAt asc, t.id asc")
    List<UUID> findIdsByStatusIn(@Param("statuses") Collection<TaskStatus> statuses, Pageable pageable);

    /**
     * Reserva atômica de uma tarefa: só muda para PROCESSING se ela ainda estiver num status
     * reservável. Se dois workers tentarem a mesma tarefa, o banco serializa os UPDATEs e apenas
     * um recebe {@code 1}; o outro recebe {@code 0} e ignora a tarefa.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            update TaskEntity t
               set t.status = :processing,
                   t.attempts = t.attempts + 1,
                   t.errorMessage = null,
                   t.updatedAt = :now,
                   t.version = t.version + 1
             where t.id = :id
               and t.status in :claimable
            """)
    int claim(
            @Param("id") UUID id,
            @Param("claimable") Collection<TaskStatus> claimable,
            @Param("processing") TaskStatus processing,
            @Param("now") Instant now);

    /**
     * Finaliza uma tarefa que está em PROCESSING. Retorna {@code 0} se ela não estiver mais
     * nesse status (ex.: foi recuperada por timeout).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            update TaskEntity t
               set t.status = :finalStatus,
                   t.errorMessage = :errorMessage,
                   t.processedAt = :now,
                   t.updatedAt = :now,
                   t.version = t.version + 1
             where t.id = :id
               and t.status = :processing
            """)
    int finish(
            @Param("id") UUID id,
            @Param("processing") TaskStatus processing,
            @Param("finalStatus") TaskStatus finalStatus,
            @Param("errorMessage") String errorMessage,
            @Param("now") Instant now);

    /** Marca como FAILED as tarefas presas em PROCESSING desde antes de {@code threshold}. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            update TaskEntity t
               set t.status = :failed,
                   t.errorMessage = :errorMessage,
                   t.processedAt = :now,
                   t.updatedAt = :now,
                   t.version = t.version + 1
             where t.status = :processing
               and t.updatedAt < :threshold
            """)
    int failStuckTasks(
            @Param("processing") TaskStatus processing,
            @Param("failed") TaskStatus failed,
            @Param("errorMessage") String errorMessage,
            @Param("threshold") Instant threshold,
            @Param("now") Instant now);
}
