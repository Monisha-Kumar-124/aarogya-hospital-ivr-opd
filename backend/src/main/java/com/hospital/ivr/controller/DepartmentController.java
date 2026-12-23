package com.hospital.ivr.controller;

import com.hospital.ivr.entity.Department;
import com.hospital.ivr.entity.Doctor;
import com.hospital.ivr.exception.NotFoundException;
import com.hospital.ivr.repository.DepartmentRepository;
import com.hospital.ivr.repository.DoctorRepository;
import com.hospital.ivr.repository.OpdSessionRepository;
import com.hospital.ivr.repository.OpdTokenRepository;
import com.hospital.ivr.service.AuditService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api")
public class DepartmentController {

    private final DepartmentRepository departmentRepository;
    private final DoctorRepository doctorRepository;
    private final OpdSessionRepository sessionRepository;
    private final OpdTokenRepository tokenRepository;
    private final AuditService auditService;

    public DepartmentController(DepartmentRepository departmentRepository,
                                DoctorRepository doctorRepository,
                                OpdSessionRepository sessionRepository,
                                OpdTokenRepository tokenRepository,
                                AuditService auditService) {
        this.departmentRepository = departmentRepository;
        this.doctorRepository = doctorRepository;
        this.sessionRepository = sessionRepository;
        this.tokenRepository = tokenRepository;
        this.auditService = auditService;
    }

    @GetMapping("/departments")
    public List<Map<String, Object>> listDepartments() {
        LocalDate today = LocalDate.now();
        return departmentRepository.findAll().stream().map(d -> {
            long booked = tokenRepository.countByBookingDateAndDepartmentIdAndStatusNot(today, d.getId(), "CANCELLED");
            List<Doctor> docs = doctorRepository.findByDepartmentId(d.getId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("code", d.getCode());
            m.put("name", d.getName());
            m.put("tamilName", d.getTamilName());
            m.put("location", d.getLocation());
            m.put("dailyCapacity", d.getDailyCapacity());
            m.put("bookedToday", booked);
            m.put("remainingToday", Math.max(0, d.getDailyCapacity() - booked));
            m.put("description", d.getDescription());
            m.put("active", d.isActive());
            m.put("doctorCount", docs.size());
            m.put("availableDoctors", docs.stream().filter(Doctor::isAvailable).count());
            return m;
        }).toList();
    }

    @PatchMapping("/departments/{id}/capacity")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN')")
    public Map<String, Object> updateCapacity(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        Department d = departmentRepository.findById(id).orElseThrow(() -> new NotFoundException("Department not found"));
        int cap = Integer.parseInt(String.valueOf(req.get("dailyCapacity")));
        if (cap < 5 || cap > 500) throw new IllegalArgumentException("dailyCapacity must be between 5 and 500");
        d.setDailyCapacity(cap);
        departmentRepository.save(d);
        auditService.logAction("DEPARTMENT_CAPACITY_UPDATED", "DEPARTMENT", d.getCode(), "dailyCapacity -> " + cap);
        return Map.of("id", d.getId(), "code", d.getCode(), "dailyCapacity", d.getDailyCapacity());
    }

    @GetMapping("/doctors")
    public List<Map<String, Object>> listDoctors(@RequestParam(required = false) String deptCode) {
        List<Doctor> doctors;
        if (deptCode != null && !deptCode.isBlank()) {
            Department d = departmentRepository.findByCodeIgnoreCase(deptCode).orElse(null);
            doctors = d != null ? doctorRepository.findByDepartmentId(d.getId()) : List.of();
        } else {
            doctors = doctorRepository.findAll();
        }
        return doctors.stream().map(doc -> {
            var sessions = sessionRepository.findByDoctorIdAndActiveTrue(doc.getId()).stream()
                    .map(s -> Map.<String, Object>of(
                            "sessionCode", s.getSessionCode(),
                            "label", s.getSessionLabel(),
                            "days", s.getDayPattern(),
                            "time", s.getStartTime() + "-" + s.getEndTime(),
                            "maxTokens", s.getMaxTokens()
                    )).toList();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", doc.getId());
            m.put("employeeCode", doc.getEmployeeCode());
            m.put("fullName", doc.getFullName());
            m.put("departmentCode", doc.getDepartment().getCode());
            m.put("departmentName", doc.getDepartment().getName());
            m.put("qualification", doc.getQualification());
            m.put("specialization", doc.getSpecialization());
            m.put("roomNumber", doc.getRoomNumber());
            m.put("consultationFee", doc.getConsultationFee());
            m.put("available", doc.isAvailable());
            m.put("sessions", sessions);
            return m;
        }).toList();
    }

    @PatchMapping("/doctors/{id}/availability")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','HOSPITAL_ADMIN')")
    public Map<String, Object> toggleAvailability(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        Doctor doc = doctorRepository.findById(id).orElseThrow(() -> new NotFoundException("Doctor not found"));
        boolean avail = Boolean.parseBoolean(String.valueOf(req.get("available")));
        doc.setAvailable(avail);
        doctorRepository.save(doc);
        auditService.logAction("DOCTOR_AVAILABILITY_UPDATED", "DOCTOR", doc.getEmployeeCode(), "available -> " + avail);
        return Map.of("id", doc.getId(), "employeeCode", doc.getEmployeeCode(), "available", doc.isAvailable());
    }
}
