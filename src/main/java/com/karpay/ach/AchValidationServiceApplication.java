package com.karpay.ach;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class AchValidationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AchValidationServiceApplication.class, args);
    }
}
