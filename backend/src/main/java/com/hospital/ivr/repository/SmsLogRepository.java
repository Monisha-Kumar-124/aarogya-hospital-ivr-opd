package com.hospital.ivr.repository;

import com.hospital.ivr.entity.SmsLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface SmsLogRepository extends JpaRepository<SmsLog, Long> {
    List<SmsLog> findByCallSidOrderBySentAtAsc(String callSid);

    @Query("""
        SELECT s FROM SmsLog s
        WHERE (:type IS NULL OR :type = '' OR s.messageType = :type)
          AND (:status IS NULL OR :status = '' OR s.status = :status)
        ORDER BY s.sentAt DESC
    """)
    Page<SmsLog> searchSms(@Param("type") String type, @Param("status") String status, Pageable pageable);
}
