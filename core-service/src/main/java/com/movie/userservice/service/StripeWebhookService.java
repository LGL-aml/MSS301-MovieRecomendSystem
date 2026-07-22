package com.movie.userservice.service;

public interface StripeWebhookService {

    void process(String payload, String signature);
}
