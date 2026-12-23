package com.hospital.ivr.repository;

import com.hospital.ivr.entity.RagAuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RagAuditLogRepository extends JpaRepository<RagAuditLog, Long> {
    Page<RagAuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
    long countBySecurityFlaggedTrue();
}
