package com.movie.userservice.config;

import com.movie.userservice.entity.AdCampaign;
import com.movie.userservice.enums.AdType;
import com.movie.userservice.repository.AdCampaignRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.stereotype.Component;

/** Seeds a demo pre-roll ad campaign so the ad flow is demonstrable out of the box. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AdSeeder implements ApplicationRunner {

    private final AdCampaignRepository adCampaignRepository;

    @Override
    public void run(ApplicationArguments args) {
        if (adCampaignRepository.count() > 0) {
            return;
        }
        adCampaignRepository.save(AdCampaign.builder()
                .name("LauPhim VIP — Pre-roll demo")
                .adType(AdType.PRE_ROLL)
                .mediaUrl("https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4")
                .clickUrl("/premium")
                .active(true)
                .weight(1)
                .skipAfterSeconds(5)
                .build());
        log.info("Seeded demo pre-roll ad campaign.");
    }
}
