package edu.college.advisor.security;

import edu.college.advisor.entity.AppUser;
import edu.college.advisor.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the demo student logins (with BCrypt hashes) if they do not exist yet. */
@Component
public class DemoUserSeeder implements CommandLineRunner {

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final String demoPassword;

    public DemoUserSeeder(AppUserRepository users, PasswordEncoder encoder,
                          @Value("${advisor.demo-password}") String demoPassword) {
        this.users = users;
        this.encoder = encoder;
        this.demoPassword = demoPassword;
    }

    @Override
    public void run(String... args) {
        seed("arun", "22CS101");
        seed("divya", "22CS114");
    }

    private void seed(String username, String studentId) {
        if (users.findByUsername(username).isEmpty()) {
            users.save(new AppUser(username, encoder.encode(demoPassword), "STUDENT", studentId));
        }
    }
}
