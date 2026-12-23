package com.hospital.ivr.repository;

import com.hospital.ivr.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    @Query("""
        SELECT a FROM AuditLog a
        WHERE (:action IS NULL OR :action = '' OR a.action = :action)
          AND (:actor IS NULL OR :actor = '' OR LOWER(a.actorUsername) LIKE LOWER(CONCAT('%', :actor, '%')))
        ORDER BY a.createdAt DESC
    """)
    Page<AuditLog> searchLogs(@Param("action") String action, @Param("actor") String actor, Pageable pageable);
}
