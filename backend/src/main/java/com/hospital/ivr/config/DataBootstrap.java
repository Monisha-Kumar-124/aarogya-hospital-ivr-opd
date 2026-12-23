package com.hospital.ivr.config;

import com.hospital.ivr.entity.UserAccount;
import com.hospital.ivr.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Bootstraps development/demo staff accounts using Spring Security's BCryptPasswordEncoder
 * to ensure guaranteed password-hash compatibility and zero hardcoded DB dump mismatches.
 * Replace or disable these accounts before any production deployment.
 */
@Component
public class DataBootstrap implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataBootstrap.class);
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DataBootstrap(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        seedUser("admin", "Admin@123", "Dr. Kavitha Subramanian", "admin@aarogya-demo.local", "SUPER_ADMIN");
        seedUser("ops_admin", "OpsAdmin@123", "Suresh Natarajan", "ops@aarogya-demo.local", "HOSPITAL_ADMIN");
        seedUser("reception", "Reception@123", "Lakshmi Narayanan", "reception@aarogya-demo.local", "RECEPTIONIST");
        seedUser("auditor", "Auditor@123", "Rajesh Venkat", "auditor@aarogya-demo.local", "SECURITY_AUDITOR");
    }

    private void seedUser(String username, String rawPassword, String fullName, String email, String role) {
        if (!userRepository.existsByUsername(username)) {
            UserAccount u = new UserAccount();
            u.setUsername(username);
            u.setPasswordHash(passwordEncoder.encode(rawPassword));
            u.setFullName(fullName);
            u.setEmail(email);
            u.setRole(role);
            u.setActive(true);
            userRepository.save(u);
            log.info("Seeded demo user '{}' with role {}", username, role);
        }
    }
}
