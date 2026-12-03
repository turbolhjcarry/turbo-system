package com.turbo.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@EnableCaching
@SpringBootApplication
public class TurboSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(TurboSystemApplication.class, args);
    }
}
