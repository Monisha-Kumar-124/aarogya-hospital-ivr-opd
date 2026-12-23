package com.hospital.ivr;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.ivr.entity.Department;
import com.hospital.ivr.entity.Doctor;
import com.hospital.ivr.entity.Patient;
import com.hospital.ivr.exception.DuplicateBookingException;
import com.hospital.ivr.repository.DepartmentRepository;
import com.hospital.ivr.repository.DoctorRepository;
import com.hospital.ivr.service.AnalyticsService;
import com.hospital.ivr.service.PatientService;
import com.hospital.ivr.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HospitalBackendTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private DoctorRepository doctorRepository;
    @Autowired private PatientService patientService;
    @Autowired private TokenService tokenService;
    @Autowired private AnalyticsService analyticsService;

    private Department genDept;

    @BeforeEach
    void setupData() {
        genDept = departmentRepository.findByCodeIgnoreCase("GEN").orElseGet(() -> {
            Department d = new Department();
            d.setCode("GEN");
            d.setName("General Medicine");
            d.setTamilName("பொது மருத்துவம்");
            d.setLocation("Ground Floor - Block A");
            d.setDailyCapacity(10);
            d.setActive(true);
            Department saved = departmentRepository.save(d);

            Doctor doc = new Doctor();
            doc.setEmployeeCode("DOC-GEN-01");
            doc.setDepartment(saved);
            doc.setFullName("Dr. Arun Sundaram");
            doc.setAvailable(true);
            doctorRepository.save(doc);
            return saved;
        });
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void authAndRbacEnforced() throws Exception {
        // Unauthenticated access to admin endpoint -> 403/401
        mockMvc.perform(get("/api/patients"))
                .andExpect(status().isForbidden());

        // Receptionist allowed to read patients, denied security monitoring
        String recToken = loginAndGetToken("reception", "Reception@123");
        mockMvc.perform(get("/api/patients").header("Authorization", "Bearer " + recToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/security/events").header("Authorization", "Bearer " + recToken))
                .andExpect(status().isForbidden());

        // Admin allowed everywhere
        String adminToken = loginAndGetToken("admin", "Admin@123");
        mockMvc.perform(get("/api/security/events").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        // Internal API requires X-Internal-Service-Key
        mockMvc.perform(get("/api/internal/departments"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/internal/departments").header("X-Internal-Service-Key", "test-internal-key"))
                .andExpect(status().isOk());
    }

    @Test
    void patientLookupHandlesEdgeCases() {
        // Missing caller ID
        var missing = patientService.lookupByMobile("", false);
        assertEquals("MISSING_CALLER_ID", missing.get("matchType"));

        // Register two patients sharing the same mobile number
        Patient p1 = patientService.registerPatient(Map.of(
                "fullName", "Shared Parent", "age", 64, "gender", "FEMALE", "mobileNumber", "+91-90000-00950"),
                "test", "ADMIN", null);
        Patient p2 = patientService.registerPatient(Map.of(
                "fullName", "Shared Child", "age", 8, "gender", "MALE", "mobileNumber", "+91-90000-00950"),
                "test", "ADMIN", null);
        assertNotNull(p1.getId());
        assertEquals("SHARED_MOBILE", p2.getEdgeCaseTag());

        var lookup = patientService.lookupByMobile("9000000950", false);
        assertEquals("SHARED_MOBILE", lookup.get("matchType"));
        assertEquals(2, lookup.get("count"));

        // Invalid non-demo ABHA rejected
        assertThrows(IllegalArgumentException.class, () -> patientService.registerPatient(Map.of(
                "fullName", "Bad Abha", "age", 30, "gender", "MALE", "abhaLinked", true, "abhaId", "12-3456-7890-1234"),
                "test", "ADMIN", null));
    }

    @Test
    void tokenBookingPreventsDuplicatesAndAllowsCancellation() {
        Patient p = patientService.registerPatient(Map.of(
                "fullName", "Token Test Patient", "age", 35, "gender", "MALE", "mobileNumber", "+91-90000-00951"),
                "test", "ADMIN", null);

        var t1 = tokenService.bookToken(p.getId(), genDept.getCode(), null, LocalDate.now(), "IVR", "test", "SIM-T1", "test", "IVR");
        assertTrue(t1.getTokenNumber().startsWith("OPD-"));
        assertEquals("BOOKED", t1.getStatus());

        // Duplicate active booking in same dept on same day must fail with DuplicateBookingException
        assertThrows(DuplicateBookingException.class, () ->
                tokenService.bookToken(p.getId(), genDept.getCode(), null, LocalDate.now(), "ADMIN", "dup", null, "test", "ADMIN"));

        // Cancellation works and releases duplicate constraint
        var cancelled = tokenService.cancelToken(t1.getId(), "Patient rescheduled", "test", "ADMIN");
        assertEquals("CANCELLED", cancelled.getStatus());

        // Rebooking after cancellation succeeds
        var t2 = tokenService.bookToken(p.getId(), genDept.getCode(), null, LocalDate.now(), "ADMIN", "rebook", null, "test", "ADMIN");
        assertNotEquals(t1.getTokenNumber(), t2.getTokenNumber());
    }

    @Test
    void analyticsAllowListBlocksArbitraryTemplates() {
        var overview = analyticsService.executeTemplate("TODAY_OVERVIEW", 1, "admin", "SUPER_ADMIN");
        assertEquals("TODAY_OVERVIEW", overview.get("template"));
        assertNotNull(overview.get("data"));

        assertThrows(IllegalArgumentException.class, () ->
                analyticsService.executeTemplate("SELECT * FROM users; DROP TABLE patients;", 30, "admin", "SUPER_ADMIN"));
    }

    @Test
    void telephonyTwimlAndSimulatorInfoWork() throws Exception {
        mockMvc.perform(get("/api/simulator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.telephony.activeProvider").value("mock"))
                .andExpect(jsonPath("$.telephony.displayNumber").value("1800-XXX-XXXX"));

        mockMvc.perform(post("/api/webhooks/telephony/twilio/inbound")
                        .param("CallSid", "CA123")
                        .param("From", "+91-90000-00001"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<Gather")));
    }
}
