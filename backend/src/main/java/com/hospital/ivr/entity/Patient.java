package com.hospital.ivr.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "patients")
public class Patient {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_code", nullable = false, unique = true, length = 32)
    private String patientCode;

    @Column(name = "full_name", nullable = false, length = 140)
    private String fullName;

    @Column(nullable = false)
    private int age;

    @Column(nullable = false, length = 16)
    private String gender;

    @Column(name = "mobile_number", length = 24)
    private String mobileNumber;

    @Column(name = "previous_mobile", length = 24)
    private String previousMobile;

    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified = false;

    @Column(name = "registration_status", nullable = false, length = 32)
    private String registrationStatus = "ACTIVE";

    @Column(name = "abha_linked", nullable = false)
    private boolean abhaLinked = false;

    @Column(name = "abha_id", length = 48)
    private String abhaId;

    @Column(name = "patient_category", nullable = false, length = 32)
    private String patientCategory = "GENERAL";

    @Column(name = "preferred_language", nullable = false, length = 16)
    private String preferredLanguage = "en";

    @Column(length = 80)
    private String city;

    @Column(name = "blood_group", length = 12)
    private String bloodGroup;

    @Column(length = 255)
    private String address;

    @Column(name = "edge_case_tag", length = 48)
    private String edgeCaseTag;

    @Column(name = "registered_at", nullable = false)
    private LocalDateTime registeredAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPatientCode() { return patientCode; }
    public void setPatientCode(String patientCode) { this.patientCode = patientCode; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public int getAge() { return age; }
    public void setAge(int age) { this.age = age; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getMobileNumber() { return mobileNumber; }
    public void setMobileNumber(String mobileNumber) { this.mobileNumber = mobileNumber; }
    public String getPreviousMobile() { return previousMobile; }
    public void setPreviousMobile(String previousMobile) { this.previousMobile = previousMobile; }
    public boolean isMobileVerified() { return mobileVerified; }
    public void setMobileVerified(boolean mobileVerified) { this.mobileVerified = mobileVerified; }
    public String getRegistrationStatus() { return registrationStatus; }
    public void setRegistrationStatus(String registrationStatus) { this.registrationStatus = registrationStatus; }
    public boolean isAbhaLinked() { return abhaLinked; }
    public void setAbhaLinked(boolean abhaLinked) { this.abhaLinked = abhaLinked; }
    public String getAbhaId() { return abhaId; }
    public void setAbhaId(String abhaId) { this.abhaId = abhaId; }
    public String getPatientCategory() { return patientCategory; }
    public void setPatientCategory(String patientCategory) { this.patientCategory = patientCategory; }
    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getBloodGroup() { return bloodGroup; }
    public void setBloodGroup(String bloodGroup) { this.bloodGroup = bloodGroup; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getEdgeCaseTag() { return edgeCaseTag; }
    public void setEdgeCaseTag(String edgeCaseTag) { this.edgeCaseTag = edgeCaseTag; }
    public LocalDateTime getRegisteredAt() { return registeredAt; }
    public void setRegisteredAt(LocalDateTime registeredAt) { this.registeredAt = registeredAt; }
}
