package food.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;

@RestController
@RequestMapping("/api/v1")
class IdentityController {
    private final Accounts accounts;
    private final BCryptPasswordEncoder passwords;
    private final JwtEncoder encoder;

    IdentityController(Accounts accounts, BCryptPasswordEncoder passwords, JwtEncoder encoder) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.encoder = encoder;
    }

    record Registration(@NotBlank @Size(max=100) String name,
        @NotBlank @Email @Size(max=254) String email,
        @NotBlank @Size(min=8,max=72) String password) {}
    record Login(@NotBlank @Email String email, @NotBlank String password) {}
    record Profile(UUID id, String name, String email, String role) {}
    record Session(String token, Profile user) {}

    record Rename(@NotBlank @Size(max=100) String name) {}

    @PatchMapping("/users/me")
    Session rename(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Rename input) {
        var account = current(jwt);
        account.name = input.name().strip();
        return session(accounts.saveAndFlush(account));
    }

    private final Map<String, Integer> attempts = new HashMap<>();
    private long minute;

    private synchronized void limit(String address) {
        long now = Instant.now().getEpochSecond()/60;
        if (minute != now) {
            attempts.clear();
            minute = now;
        }
        if (attempts.merge(address, 1, Integer::sum)>30)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Try again next minute");
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    Session register(@Valid @RequestBody Registration request) {
        checkLength(request.password());
        var a = new Account();
        a.name = request.name().strip();
        a.email = request.email().toLowerCase(Locale.ROOT);
        a.passwordHash = passwords.encode(request.password());
        return session(accounts.saveAndFlush(a));
    }

    @PostMapping("/auth/login")
    Session login(@Valid @RequestBody Login request, jakarta.servlet.http.HttpServletRequest http) {
        limit(http.getRemoteAddr());
        checkLength(request.password());
        return accounts.findByEmail(request.email().toLowerCase(Locale.ROOT))
            .filter(a -> passwords.matches(request.password(), a.passwordHash))
            .map(this::session).orElseThrow(InvalidLogin::new);
    }

    @GetMapping("/users/me")
    Profile me(@AuthenticationPrincipal Jwt jwt) {
        return profile(current(jwt));
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Jwt jwt) {
        var a = current(jwt);
        // Explicit bulk update invalidates all sessions for this user.
        accounts.revoke(a.id);
    }

    private Account current(Jwt jwt) {
        return accounts.findById(UUID.fromString(jwt.getSubject())).orElseThrow(InvalidLogin::new);
    }

    private Profile profile(Account a) {
        return new Profile(a.id, a.name, a.email, a.role);
    }

    private Session session(Account a) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().subject(a.id.toString()).issuedAt(now)
            .expiresAt(now.plusSeconds(900)).claim("revision", a.revision).claim("role", a.role).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new Session(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), profile(a));
    }

    private void checkLength(String value) {
        if (value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new IllegalArgumentException();
    }

    static class InvalidLogin extends RuntimeException {}
}

@RestControllerAdvice
class Errors {
    @ExceptionHandler(IdentityController.InvalidLogin.class)
    ProblemDetail denied() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Incorrect email or password.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail duplicate() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Email already registered.");
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, IllegalArgumentException.class})
    ProblemDetail invalid() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Check the required fields and their lengths.");
    }
}
