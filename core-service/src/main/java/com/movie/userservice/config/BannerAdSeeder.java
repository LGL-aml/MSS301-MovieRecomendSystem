package com.movie.userservice.config;

import com.movie.userservice.entity.BannerAd;
import com.movie.userservice.repository.BannerAdRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class BannerAdSeeder implements CommandLineRunner {

    private final BannerAdRepository bannerAdRepository;

    @Override
    public void run(String... args) {
        // Kiểm tra nếu bảng banner_ads chưa có data thì mới seed
        if (bannerAdRepository.count() == 0) {
            System.out.println("🌱 Seeding initial Banner Ads...");

            // Banner 1: Dùng cho Popup First (Banner bự giữa màn hình)
            BannerAd popupBanner = BannerAd.builder()
                    .imageUrl("/wc2026.png")
                    .targetUrl("https://www.facebook.com/lawshield.vn")
                    .isActive(true)
                    .startDate(LocalDateTime.now().minusDays(1))
                    .endDate(LocalDateTime.now().plusMonths(1))
                    .build();

            // Banner 2: Dùng cho Sticky Bottom (Góc dưới màn hình)
            BannerAd stickyBanner = BannerAd.builder()
                    .imageUrl("https://ads-cdn.fptplay.net/static/banner/2026/05/04_69f857746b8e9200018b5436.jpg")
                    .targetUrl("https://man88.win/")
                    .isActive(true)
                    .startDate(LocalDateTime.now().minusDays(1))
                    .endDate(LocalDateTime.now().plusMonths(1))
                    .build();

            bannerAdRepository.save(popupBanner);
            bannerAdRepository.save(stickyBanner);
            
            System.out.println("✅ Seeded 2 active banners.");
        }
    }
}
