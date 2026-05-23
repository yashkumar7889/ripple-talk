package com.rippletalk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RippleTalkApplication {

    public static void main(String[] args) {
        SpringApplication.run(RippleTalkApplication.class, args);
    }
}
