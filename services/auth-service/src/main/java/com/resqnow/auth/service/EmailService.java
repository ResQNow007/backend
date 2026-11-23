package com.resqnow.auth.service;

public interface EmailService {

    void sendOtp(String email, String code);
}