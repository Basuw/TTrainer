package fr.ttrainer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import java.time.ZoneId;

@SpringBootApplication
public class TTrainerApplication {
    public static void main(String[] args) { SpringApplication.run(TTrainerApplication.class, args); }

    /** Fuseau qui définit « aujourd'hui » pour tous les utilisateurs. */
    @Bean
    Clock clock(@Value("${ttrainer.timezone}") String zone) { return Clock.system(ZoneId.of(zone)); }
}
