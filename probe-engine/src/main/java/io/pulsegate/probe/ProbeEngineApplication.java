package io.pulsegate.probe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ProbeEngineApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProbeEngineApplication.class, args);
    }
}
