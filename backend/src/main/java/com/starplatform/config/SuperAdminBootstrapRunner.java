package com.starplatform.config;

import com.starplatform.modules.auth.entity.PlatformUserRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.repository.PlatformUserRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Optional, idempotent bootstrapper that creates the initial SUPER_ADMIN account
 * ONLY when STAR_BOOTSTRAP_SUPER_ADMIN_EMAIL and STAR_BOOTSTRAP_SUPER_ADMIN_PASSWORD
 * are explicitly supplied via environment variables (no hardcoded credentials in source).
 */
@Component
public class SuperAdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SuperAdminBootstrapRunner.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PlatformUserRoleRepository platformUserRoleRepository;
    private final PasswordEncoder passwordEncoder;

    private final String bootstrapEmail;
    private final String bootstrapPassword;
    private final String bootstrapFirstName;
    private final String bootstrapLastName;

    public SuperAdminBootstrapRunner(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PlatformUserRoleRepository platformUserRoleRepository,
            PasswordEncoder passwordEncoder,
            @Value("${star.bootstrap.super-admin-email:}") String bootstrapEmail,
            @Value("${star.bootstrap.super-admin-password:}") String bootstrapPassword,
            @Value("${star.bootstrap.super-admin-first-name:Simon}") String bootstrapFirstName,
            @Value("${star.bootstrap.super-admin-last-name:Ssewakiryanga}") String bootstrapLastName
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.platformUserRoleRepository = platformUserRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.bootstrapEmail = bootstrapEmail;
        this.bootstrapPassword = bootstrapPassword;
        this.bootstrapFirstName = bootstrapFirstName;
        this.bootstrapLastName = bootstrapLastName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(bootstrapEmail) || !StringUtils.hasText(bootstrapPassword)) {
            return;
        }
        if (platformUserRoleRepository.existsByRoleRoleName("SUPER_ADMIN")) {
            return;
        }

        Role superAdminRole = roleRepository.findByRoleName("SUPER_ADMIN")
                .orElseThrow(() -> new IllegalStateException("SUPER_ADMIN seed role missing from database"));

        User user = userRepository.findByEmailIgnoreCase(bootstrapEmail.trim()).orElseGet(() -> {
            User created = new User();
            created.setFirstName(bootstrapFirstName);
            created.setLastName(bootstrapLastName);
            created.setEmail(bootstrapEmail.trim().toLowerCase());
            created.setUsername("superadmin");
            created.setPasswordHash(passwordEncoder.encode(bootstrapPassword));
            created.setAccountStatus(User.AccountStatus.ACTIVE);
            created.setEmailVerified(true);
            return userRepository.save(created);
        });

        PlatformUserRole assignment = new PlatformUserRole();
        assignment.setUser(user);
        assignment.setRole(superAdminRole);
        platformUserRoleRepository.save(assignment);

        log.info("Bootstrapped initial SUPER_ADMIN account for {}", user.getEmail());
    }
}
