package com.hospital.ivr.repository;

import com.hospital.ivr.entity.Doctor;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {
    List<Doctor> findByDepartmentId(Long departmentId);
    List<Doctor> findByDepartmentIdAndAvailableTrue(Long departmentId);
    Optional<Doctor> findByEmployeeCode(String employeeCode);
}
