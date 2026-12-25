package com.hospital.ivr.repository;

import com.hospital.ivr.entity.SecurityEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface SecurityEventRepository extends JpaRepository<SecurityEvent, Long> {
    long countBySeverity(String severity);
    long countByBlockedTrue();

    long countBySourceComponent(String sourceComponent);
    long countBySourceComponentAndBlockedTrue(String sourceComponent);
    long countBySourceComponentAndReviewStatus(String sourceComponent, String reviewStatus);
    long countBySourceComponentAndCallSessionId(String sourceComponent, String callSessionId);
    long countBySourceComponentAndCallerIdentifierAndCreatedAtAfter(
            String sourceComponent, String callerIdentifier, LocalDateTime since);

    @Query("""
        SELECT e FROM SecurityEvent e
        WHERE (:eventType IS NULL OR :eventType = '' OR e.eventType = :eventType)
          AND (:severity IS NULL OR :severity = '' OR e.severity = :severity)
        ORDER BY e.createdAt DESC
    """)
    Page<SecurityEvent> searchEvents(@Param("eventType") String eventType, @Param("severity") String severity, Pageable pageable);

    @Query("""
        SELECT e FROM SecurityEvent e
        WHERE e.sourceComponent = :sourceComponent
          AND (:severity IS NULL OR :severity = '' OR e.severity = :severity)
          AND (:eventType IS NULL OR :eventType = '' OR e.eventType = :eventType)
          AND (:reviewStatus IS NULL OR :reviewStatus = '' OR e.reviewStatus = :reviewStatus)
          AND (:callerSearch IS NULL OR :callerSearch = ''
               OR LOWER(COALESCE(e.callerIdentifier, '')) LIKE LOWER(CONCAT('%', :callerSearch, '%'))
               OR LOWER(COALESCE(e.callSessionId, '')) LIKE LOWER(CONCAT('%', :callerSearch, '%'))
               OR LOWER(COALESCE(e.requestedQuery, '')) LIKE LOWER(CONCAT('%', :callerSearch, '%')))
          AND (:fromTs IS NULL OR e.createdAt >= :fromTs)
          AND (:toTs IS NULL OR e.createdAt <= :toTs)
        ORDER BY e.createdAt DESC
    """)
    Page<SecurityEvent> searchIvrAlerts(
            @Param("sourceComponent") String sourceComponent,
            @Param("severity") String severity,
            @Param("eventType") String eventType,
            @Param("reviewStatus") String reviewStatus,
            @Param("callerSearch") String callerSearch,
            @Param("fromTs") LocalDateTime fromTs,
            @Param("toTs") LocalDateTime toTs,
            Pageable pageable);

    @Query("SELECT e.eventType, COUNT(e) FROM SecurityEvent e GROUP BY e.eventType ORDER BY COUNT(e) DESC")
    List<Object[]> countByEventType();

    @Query("SELECT e.severity, COUNT(e) FROM SecurityEvent e WHERE e.sourceComponent = :sourceComponent GROUP BY e.severity")
    List<Object[]> countIvrBySeverity(@Param("sourceComponent") String sourceComponent);

    @Query("SELECT e.eventType, COUNT(e) FROM SecurityEvent e WHERE e.sourceComponent = :sourceComponent GROUP BY e.eventType ORDER BY COUNT(e) DESC")
    List<Object[]> countIvrByEventType(@Param("sourceComponent") String sourceComponent);

    @Query("""
        SELECT e.callerIdentifier,
               COUNT(e),
               MAX(e.riskScore),
               SUM(CASE WHEN e.callerFlagged = true THEN 1 ELSE 0 END),
               MAX(e.createdAt),
               MAX(CASE WHEN e.severity = 'CRITICAL' THEN 4
                        WHEN e.severity = 'HIGH' THEN 3
                        WHEN e.severity = 'MEDIUM' THEN 2
                        ELSE 1 END)
        FROM SecurityEvent e
        WHERE e.sourceComponent = :sourceComponent AND e.callerIdentifier IS NOT NULL
        GROUP BY e.callerIdentifier
        ORDER BY MAX(e.riskScore) DESC, COUNT(e) DESC
    """)
    List<Object[]> findSuspiciousCallers(@Param("sourceComponent") String sourceComponent, Pageable pageable);

    @Query("""
        SELECT CAST(e.createdAt AS LocalDate), COUNT(e),
               SUM(CASE WHEN e.severity IN ('HIGH', 'CRITICAL') THEN 1 ELSE 0 END)
        FROM SecurityEvent e
        WHERE e.sourceComponent = :sourceComponent AND e.createdAt >= :since
        GROUP BY CAST(e.createdAt AS LocalDate)
        ORDER BY CAST(e.createdAt AS LocalDate) ASC
    """)
    List<Object[]> ivrTimeline(@Param("sourceComponent") String sourceComponent, @Param("since") LocalDateTime since);
}
