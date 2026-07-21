package com.movie.userservice.config;

import com.movie.userservice.enums.PaymentStatus;
import com.movie.userservice.enums.SubscriptionStatus;
import com.movie.userservice.repository.CommentRepository;
import com.movie.userservice.repository.MovieRatingRepository;
import com.movie.userservice.repository.MovieReactionRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.PaymentTransactionRepository;
import com.movie.userservice.repository.UserSubscriptionRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Registers LauPhim business KPIs as Micrometer gauges. They are scraped from
 * /actuator/prometheus by Prometheus and rendered on the "LauPhim · Business"
 * Grafana dashboard. Gauges poll the repositories, so they always reflect the
 * current state and survive restarts.
 */
@Component
@RequiredArgsConstructor
public class BusinessMetrics {

    private final MeterRegistry registry;
    private final MovieRepository movieRepository;
    private final UserSubscriptionRepository subscriptionRepository;
    private final MovieRatingRepository ratingRepository;
    private final CommentRepository commentRepository;
    private final MovieReactionRepository reactionRepository;
    private final PaymentTransactionRepository paymentRepository;

    @PostConstruct
    public void registerMetrics() {
        Gauge.builder("lauphim_movies_total", movieRepository, r -> (double) r.count())
                .description("Total movies in the catalog")
                .register(registry);

        Gauge.builder("lauphim_subscriptions_active", subscriptionRepository,
                        r -> (double) r.countByStatus(SubscriptionStatus.ACTIVE))
                .description("Active subscriptions")
                .register(registry);

        Gauge.builder("lauphim_ratings_total", ratingRepository, r -> (double) r.count())
                .description("Total movie ratings")
                .register(registry);

        Gauge.builder("lauphim_comments_total", commentRepository, r -> (double) r.count())
                .description("Total comments")
                .register(registry);

        Gauge.builder("lauphim_reactions_total", reactionRepository, r -> (double) r.count())
                .description("Total movie like/dislike reactions")
                .register(registry);

        Gauge.builder("lauphim_payments_success_total", paymentRepository,
                        r -> (double) r.countByStatus(PaymentStatus.SUCCESS))
                .description("Successful payment transactions")
                .register(registry);

        Gauge.builder("lauphim_revenue_vnd_total", paymentRepository,
                        r -> r.sumAmountByStatus(PaymentStatus.SUCCESS).doubleValue())
                .description("Total revenue in VND from successful payments")
                .register(registry);
    }
}
