package com.jobagentic;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class JobAgenticApplication {

    public static void main(String[] args) {
        SpringApplication.run(JobAgenticApplication.class, args);
    }
}
