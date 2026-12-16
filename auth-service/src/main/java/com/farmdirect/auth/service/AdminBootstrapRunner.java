package com.farmdirect.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    @Value("${ADMIN_EMAIL}")
    private String email;

    @Value("${ADMIN_PASSWORD}")
    private String password;

    private final AdminBootstrapService bootstrap;

    @Override
    public void run(ApplicationArguments args) {
        bootstrap.initialize(email, password);
    }
}
