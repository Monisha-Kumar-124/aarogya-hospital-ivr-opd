package com.hospital.ivr.repository;

import com.hospital.ivr.entity.IvrCallSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface IvrCallSessionRepository extends JpaRepository<IvrCallSession, Long> {
    Optional<IvrCallSession> findByCallSid(String callSid);
    long countByCallStatus(String status);
    long countByCallStatusAndStartedAtAfter(String status, LocalDateTime after);
    long countByStartedAtBetween(LocalDateTime start, LocalDateTime end);

    @Query("""
        SELECT s FROM IvrCallSession s
        WHERE (:status IS NULL OR :status = '' OR s.callStatus = :status)
          AND (:language IS NULL OR :language = '' OR s.selectedLanguage = :language)
        ORDER BY s.startedAt DESC
    """)
    Page<IvrCallSession> searchSessions(@Param("status") String status, @Param("language") String language, Pageable pageable);

    @Query("SELECT s.selectedLanguage, COUNT(s) FROM IvrCallSession s GROUP BY s.selectedLanguage ORDER BY COUNT(s) DESC")
    List<Object[]> countByLanguage();

    @Query("SELECT s.callStatus, COUNT(s) FROM IvrCallSession s GROUP BY s.callStatus")
    List<Object[]> countByStatus();

    @Query("SELECT COALESCE(AVG(s.durationSeconds), 0) FROM IvrCallSession s WHERE s.durationSeconds > 0")
    Double averageDurationSeconds();

    @Query("SELECT FUNCTION('HOUR', s.startedAt), COUNT(s) FROM IvrCallSession s GROUP BY FUNCTION('HOUR', s.startedAt) ORDER BY FUNCTION('HOUR', s.startedAt)")
    List<Object[]> countByHour();
}
