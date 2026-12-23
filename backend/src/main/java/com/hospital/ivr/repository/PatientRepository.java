package com.hospital.ivr.repository;

import com.hospital.ivr.entity.Patient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {
    Optional<Patient> findByPatientCode(String patientCode);
    List<Patient> findByMobileNumber(String mobileNumber);
    List<Patient> findByPreviousMobile(String previousMobile);
    long countByRegisteredAtBetween(LocalDateTime start, LocalDateTime end);
    long countByAbhaLinkedTrue();
    long countByMobileVerifiedTrue();

    @Query("""
        SELECT p FROM Patient p
        WHERE (:search IS NULL OR :search = ''
               OR LOWER(p.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(p.patientCode) LIKE LOWER(CONCAT('%', :search, '%'))
               OR COALESCE(p.mobileNumber, '') LIKE CONCAT('%', :search, '%')
               OR LOWER(COALESCE(p.abhaId, '')) LIKE LOWER(CONCAT('%', :search, '%')))
          AND (:status IS NULL OR :status = '' OR p.registrationStatus = :status)
          AND (:category IS NULL OR :category = '' OR p.patientCategory = :category)
          AND (:abhaLinked IS NULL OR p.abhaLinked = :abhaLinked)
        ORDER BY p.registeredAt DESC
    """)
    Page<Patient> searchPatients(
            @Param("search") String search,
            @Param("status") String status,
            @Param("category") String category,
            @Param("abhaLinked") Boolean abhaLinked,
            Pageable pageable);

    @Query("SELECT p.patientCategory, COUNT(p) FROM Patient p GROUP BY p.patientCategory")
    List<Object[]> countByCategory();

    @Query("SELECT COALESCE(p.edgeCaseTag, 'STANDARD'), COUNT(p) FROM Patient p GROUP BY p.edgeCaseTag")
    List<Object[]> countByEdgeCaseTag();
}
