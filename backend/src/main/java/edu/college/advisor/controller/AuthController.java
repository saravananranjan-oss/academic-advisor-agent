package edu.college.advisor.controller;

import edu.college.advisor.dto.LoginRequest;
import edu.college.advisor.dto.LoginResponse;
import edu.college.advisor.entity.AppUser;
import edu.college.advisor.repository.AppUserRepository;
import edu.college.advisor.repository.StudentRepository;
import edu.college.advisor.security.TokenService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AppUserRepository users;
    private final StudentRepository students;
    private final PasswordEncoder encoder;
    private final TokenService tokens;

    public AuthController(AppUserRepository users, StudentRepository students, PasswordEncoder encoder,
                          TokenService tokens) {
        this.users = users;
        this.students = students;
        this.encoder = encoder;
        this.tokens = tokens;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        AppUser user = users.findByUsername(req.username().trim().toLowerCase())
                .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong username or password"));
        String name = user.getStudentId() == null ? user.getUsername()
                : students.findById(user.getStudentId()).map(s -> s.getName()).orElse(user.getUsername());
        return new LoginResponse(tokens.issue(user), user.getRole(), user.getStudentId(), name);
    }
}
