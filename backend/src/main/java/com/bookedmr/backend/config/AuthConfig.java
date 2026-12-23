package com.bookedmr.backend.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AuthConfig {
    @Bean
    Clock authClock() {
        return Clock.systemUTC();
    }
}
