package com.movie.userservice.service;

import com.movie.userservice.dto.response.PaymentInitResponse;
import com.movie.userservice.entity.PaymentTransaction;

import java.util.Map;


public interface PaymentService {


    PaymentInitResponse createPayment(PaymentTransaction transaction);


    boolean verifyCallback(Map<String, String> params, PaymentTransaction transaction);


    String getPaymentMethod();
}
