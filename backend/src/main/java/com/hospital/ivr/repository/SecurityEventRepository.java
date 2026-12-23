package com.hospital.ivr.repository;

import com.hospital.ivr.entity.SecurityEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface SecurityEventRepository extends JpaRepository<SecurityEvent, Long> {
    long countBySeverity(String severity);
    long countByBlockedTrue();

    @Query("""
        SELECT e FROM SecurityEvent e
        WHERE (:eventType IS NULL OR :eventType = '' OR e.eventType = :eventType)
          AND (:severity IS NULL OR :severity = '' OR e.severity = :severity)
        ORDER BY e.createdAt DESC
    """)
    Page<SecurityEvent> searchEvents(@Param("eventType") String eventType, @Param("severity") String severity, Pageable pageable);

    @Query("SELECT e.eventType, COUNT(e) FROM SecurityEvent e GROUP BY e.eventType ORDER BY COUNT(e) DESC")
    List<Object[]> countByEventType();
}
