package com.example.dbaseproject;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class DbaseProjectApplication {

    public static void main(String[] args) {
        SpringApplication.run(DbaseProjectApplication.class, args);
    }
}