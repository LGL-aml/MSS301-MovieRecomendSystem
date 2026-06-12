package com.movie.userservice.config;

import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.enums.Gender;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class UserProfileSeeder implements CommandLineRunner {

    private final UserProfileRepository userProfileRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (userProfileRepository.count() > 0) {
            return;
        }

        List<UserProfile> users = List.of(
                buildUser(
                        "6a5d6b2e-1111-4c1a-8d20-111111111111",
                        "admin@lauphim.local",
                        "LauPhim Admin",
                        "https://i.pravatar.cc/240?img=12",
                        "Administrator account for dashboard management.",
                        "+84901234567",
                        LocalDate.of(1995, 5, 12),
                        Gender.OTHER,
                        UserStatus.ACTIVE
                ),
                buildUser(
                        "6a5d6b2e-2222-4c1a-8d20-222222222222",
                        "linh.tran@lauphim.local",
                        "Linh Tran",
                        "https://i.pravatar.cc/240?img=5",
                        "Enjoys Korean romance and thriller series.",
                        "+84901111222",
                        LocalDate.of(1998, 8, 20),
                        Gender.FEMALE,
                        UserStatus.ACTIVE
                ),
                buildUser(
                        "6a5d6b2e-3333-4c1a-8d20-333333333333",
                        "minh.nguyen@lauphim.local",
                        "Minh Nguyen",
                        "https://i.pravatar.cc/240?img=15",
                        "Anime fan and weekend movie marathon regular.",
                        "+84903334455",
                        LocalDate.of(1997, 3, 4),
                        Gender.MALE,
                        UserStatus.ACTIVE
                ),
                buildUser(
                        "6a5d6b2e-4444-4c1a-8d20-444444444444",
                        "an.pham@lauphim.local",
                        "An Pham",
                        null,
                        "Prefers quick updates and short descriptions.",
                        "+84907778899",
                        LocalDate.of(2000, 1, 15),
                        Gender.FEMALE,
                        UserStatus.INACTIVE
                ),
                buildUser(
                        "6a5d6b2e-5555-4c1a-8d20-555555555555",
                        "bao.le@lauphim.local",
                        "Bao Le",
                        "https://i.pravatar.cc/240?img=21",
                        "Suspended demo account for moderation testing.",
                        "+84905556677",
                        LocalDate.of(1993, 11, 2),
                        Gender.MALE,
                        UserStatus.BANNED
                ),
                buildUser(
                        "6a5d6b2e-6666-4c1a-8d20-666666666666",
                        "ha.do@lauphim.local",
                        "Ha Do",
                        null,
                        "Likes Vietnamese drama and family titles.",
                        "+84909990011",
                        LocalDate.of(1999, 6, 30),
                        Gender.OTHER,
                        UserStatus.ACTIVE
                )
        );

        userProfileRepository.saveAll(users);
        log.info("Seeded {} demo user profiles.", users.size());
    }

    private UserProfile buildUser(
            String accountId,
            String email,
            String fullName,
            String avatarUrl,
            String bio,
            String phone,
            LocalDate dateOfBirth,
            Gender gender,
            UserStatus status
    ) {
        return UserProfile.builder()
                .accountId(UUID.fromString(accountId))
                .email(email)
                .fullName(fullName)
                .avatarUrl(avatarUrl)
                .bio(bio)
                .phone(phone)
                .dateOfBirth(dateOfBirth)
                .gender(gender)
                .status(status)
                .build();
    }
}
