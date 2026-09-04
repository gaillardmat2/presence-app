package fr.clubsportif.presences;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PresencesApplication {

    public static void main(String[] args) {
        SpringApplication.run(PresencesApplication.class, args);
    }
}
