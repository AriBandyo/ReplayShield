package com.aritro.replayshield;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class ReplayShieldApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReplayShieldApplication.class, args);
    }
}
