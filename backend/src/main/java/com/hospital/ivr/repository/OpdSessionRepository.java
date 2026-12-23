package com.hospital.ivr.repository;

import com.hospital.ivr.entity.OpdSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OpdSessionRepository extends JpaRepository<OpdSession, Long> {
    List<OpdSession> findByDepartmentIdAndActiveTrue(Long departmentId);
    List<OpdSession> findByDoctorIdAndActiveTrue(Long doctorId);
    List<OpdSession> findByActiveTrue();
}
