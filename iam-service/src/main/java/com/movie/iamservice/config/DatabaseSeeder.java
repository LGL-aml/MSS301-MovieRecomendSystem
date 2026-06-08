package com.movie.iamservice.config;

import com.movie.iamservice.dto.request.RegisterRequest;
import com.movie.iamservice.entity.Account;
import com.movie.iamservice.entity.Role;
import com.movie.iamservice.enums.RoleName;
import com.movie.iamservice.repository.AccountRepository;
import com.movie.iamservice.repository.RoleRepository;
import com.movie.iamservice.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class DatabaseSeeder implements CommandLineRunner {

    private final AccountRepository accountRepository;
    private final RoleRepository roleRepository;
    private final AuthService authService;

    @Override
    @Transactional
    public void run(String... args) throws Exception {
        seedRoles();
        seedAccounts();
    }

    private void seedRoles() {
        if (roleRepository.count() == 0) {
            log.info("Seeding roles...");
            roleRepository.saveAll(List.of(
                    Role.builder().name(RoleName.USER).build(),
                    Role.builder().name(RoleName.ADMIN).build()
            ));
        }
    }

    private void seedAccounts() {
        if (accountRepository.count() == 0) {
            log.info("Seeding accounts...");
            
            // Seed Admin Account
            authService.register(new RegisterRequest("admin@lauphim.com", "admin123", "System Administrator"));
            
            // Promote to Admin
            Account adminAccount = accountRepository.findByEmail("admin@lauphim.com").orElseThrow();
            Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
            adminAccount.getRoles().add(adminRole);
            accountRepository.save(adminAccount);

            // Seed User Accounts
            authService.register(new RegisterRequest("user1@lauphim.com", "password", "John Doe"));
            authService.register(new RegisterRequest("user2@lauphim.com", "password", "Jane Smith"));
            authService.register(new RegisterRequest("user3@lauphim.com", "password", "Bob Wilson"));
            
            log.info("Accounts seeded successfully.");
        }
    }
}
