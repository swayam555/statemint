package app.statemint;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class StatemintApplication {
    public static void main(String[] args) {
        SpringApplication.run(StatemintApplication.class, args);
    }
}
