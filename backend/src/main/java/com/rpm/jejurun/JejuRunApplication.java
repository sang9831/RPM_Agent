package com.rpm.jejurun;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class JejuRunApplication {

    public static void main(String[] args) {
        SpringApplication.run(JejuRunApplication.class, args);
    }
}
