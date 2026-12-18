package com.selassies.table;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Instant;

@TestConfiguration
public class TestClockConfig {

    public static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    @Bean
    @Primary
    public TestClock testClock() {
        return new TestClock(NOW);
    }
}
