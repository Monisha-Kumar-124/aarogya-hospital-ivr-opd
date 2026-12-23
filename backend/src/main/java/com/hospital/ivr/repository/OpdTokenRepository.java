package com.hospital.ivr.repository;

import com.hospital.ivr.entity.OpdToken;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OpdTokenRepository extends JpaRepository<OpdToken, Long> {
    Optional<OpdToken> findByTokenNumber(String tokenNumber);
    List<OpdToken> findByPatientIdOrderByBookedAtDesc(Long patientId);
    List<OpdToken> findByBookingDateAndStatusInOrderByQueuePositionAsc(LocalDate date, Collection<String> statuses);

    long countByBookingDate(LocalDate date);
    long countByBookingDateBetween(LocalDate start, LocalDate end);
    long countByBookingDateAndStatus(LocalDate date, String status);
    long countByBookingDateAndDepartmentIdAndStatusNot(LocalDate date, Long deptId, String excludedStatus);
    long countByBookingDateAndDepartmentId(LocalDate date, Long deptId);
    long countByBookingDateAndDepartmentIdAndStatusIn(LocalDate date, Long deptId, Collection<String> statuses);
    List<OpdToken> findByPatientIdAndBookingDateAndStatusInOrderByBookedAtDesc(
            Long patientId, LocalDate bookingDate, Collection<String> statuses);
    boolean existsByPatientIdAndDepartmentIdAndBookingDateAndStatusIn(
            Long patientId, Long departmentId, LocalDate bookingDate, Collection<String> statuses);

    @Query("""
        SELECT t.department.id, COUNT(t) FROM OpdToken t
        WHERE t.bookingDate = :date AND t.status <> 'CANCELLED'
        GROUP BY t.department.id
    """)
    List<Object[]> countActiveByDepartmentOnDate(@Param("date") LocalDate date);

    @Query("""
        SELECT COALESCE(MAX(t.queuePosition), 0) FROM OpdToken t
        WHERE t.bookingDate = :date AND t.department.id = :deptId
    """)
    int findMaxQueuePosition(@Param("date") LocalDate date, @Param("deptId") Long deptId);

    @Query("""
        SELECT t FROM OpdToken t
        WHERE (:search IS NULL OR :search = ''
               OR LOWER(t.tokenNumber) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.patient.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.patient.patientCode) LIKE LOWER(CONCAT('%', :search, '%')))
          AND (:deptCode IS NULL OR :deptCode = '' OR UPPER(t.department.code) = UPPER(:deptCode))
          AND (:status IS NULL OR :status = '' OR t.status = :status)
          AND (:bookingDate IS NULL OR t.bookingDate = :bookingDate)
        ORDER BY t.bookedAt DESC
    """)
    Page<OpdToken> searchTokens(
            @Param("search") String search,
            @Param("deptCode") String deptCode,
            @Param("status") String status,
            @Param("bookingDate") LocalDate bookingDate,
            Pageable pageable);

    @Query("""
        SELECT t.department.code, t.department.name, COUNT(t)
        FROM OpdToken t
        WHERE t.bookingDate BETWEEN :start AND :end AND t.status <> 'CANCELLED'
        GROUP BY t.department.code, t.department.name
        ORDER BY COUNT(t) DESC
    """)
    List<Object[]> countDepartmentLoad(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
        SELECT t.bookingDate, COUNT(t),
               SUM(CASE WHEN t.status = 'CANCELLED' THEN 1 ELSE 0 END)
        FROM OpdToken t
        WHERE t.bookingDate BETWEEN :start AND :end
        GROUP BY t.bookingDate
        ORDER BY t.bookingDate ASC
    """)
    List<Object[]> dailyTokenTrend(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
        SELECT t.department.name, COUNT(t)
        FROM OpdToken t
        WHERE t.bookingDate BETWEEN :start AND :end AND t.status = 'CANCELLED'
        GROUP BY t.department.name
        ORDER BY COUNT(t) DESC
    """)
    List<Object[]> cancellationsByDepartment(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
        SELECT t.department.code, t.department.name,
               SUM(CASE WHEN t.status IN ('BOOKED','CHECKED_IN') THEN 1 ELSE 0 END),
               SUM(CASE WHEN t.status = 'IN_CONSULTATION' THEN 1 ELSE 0 END),
               SUM(CASE WHEN t.status = 'COMPLETED' THEN 1 ELSE 0 END)
        FROM OpdToken t
        WHERE t.bookingDate = :date
        GROUP BY t.department.code, t.department.name
        ORDER BY t.department.name ASC
    """)
    List<Object[]> queueStatusByDepartment(@Param("date") LocalDate date);

    @Query("""
        SELECT t.doctor.fullName, t.department.name, t.doctor.available, COUNT(t)
        FROM OpdToken t
        WHERE t.bookingDate BETWEEN :start AND :end AND t.status <> 'CANCELLED'
        GROUP BY t.doctor.id, t.doctor.fullName, t.department.name, t.doctor.available
        ORDER BY COUNT(t) DESC
    """)
    List<Object[]> doctorWorkload(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
        SELECT t.bookingSource, COUNT(t)
        FROM OpdToken t
        WHERE t.bookingDate BETWEEN :start AND :end AND t.status <> 'CANCELLED'
        GROUP BY t.bookingSource
        ORDER BY COUNT(t) DESC
    """)
    List<Object[]> countByBookingSource(@Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("""
        SELECT t.status, COUNT(t)
        FROM OpdToken t
        WHERE t.bookingDate BETWEEN :start AND :end
        GROUP BY t.status
        ORDER BY COUNT(t) DESC
    """)
    List<Object[]> countByStatusWindow(@Param("start") LocalDate start, @Param("end") LocalDate end);
}
