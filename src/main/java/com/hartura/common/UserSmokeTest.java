package com.hartura.common;

import java.time.Instant;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.hartura.auth.User;
import com.hartura.auth.UserRepository;

@Component
@Profile("local")
public class UserSmokeTest implements CommandLineRunner {

    private final UserRepository repository;

    public UserSmokeTest(UserRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(String... args) {
        User user = new User();
        user.setEmail("smoke-" + Instant.now().toEpochMilli() + "@teste.local");
        user.setName("Smoke Test");
        user.setGoogleId("smoke-google-id");

       // User saved = repository.save(user);
        //System.out.println("SALVO: " + saved.getId() + " em " +
       //         saved.getCreatedAt());

        // repository.deleteById(saved.getId());
        // System.out.println("REMOVIDO. Total restante: " + repository.count());
    }
}