package in.smartpark;

import static org.springframework.http.HttpStatus.*;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Configuration
class Security {
  @Bean
  BCryptPasswordEncoder encoder() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  SecurityFilterChain chain(HttpSecurity http) throws Exception {
    return http.authorizeHttpRequests(
            a ->
                a.requestMatchers("/api/auth/**", "/error")
                    .permitAll()
                    .requestMatchers("/api/admin/**", "/api/ai/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .exceptionHandling(h -> h.authenticationEntryPoint((r, s, e) -> s.sendError(401)))
        .logout(
            l ->
                l.logoutUrl("/api/auth/logout").logoutSuccessHandler((r, s, a) -> s.setStatus(204)))
        .build();
  }

  @Bean
  CommandLineRunner firstAdmin(
      Accounts repo,
      BCryptPasswordEncoder enc,
      @Value("${app.admin-email}") String email,
      @Value("${app.admin-password}") String password) {
    return args -> {
      String key = email.strip().toLowerCase(Locale.ROOT);
      if (password.length() < 12
          || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
        throw new IllegalArgumentException("Choose a 12–72 byte admin password");
      if (repo.findByEmail(key).filter(a -> !a.admin()).isPresent())
        throw new IllegalArgumentException("Admin email already belongs to a driver");
      if (repo.findByEmail(key).isEmpty())
        repo.save(new Account("Administrator", key, enc.encode(password), "ADMIN"));
    };
  }
}

@RestController
@RequestMapping("/api")
class Identity {
  final Accounts repo;
  final BCryptPasswordEncoder encoder;

  Identity(Accounts repo, BCryptPasswordEncoder encoder) {
    this.repo = repo;
    this.encoder = encoder;
  }

  Account user(Principal p) {
    return repo.findByEmail(p.getName())
        .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
  }

  record Register(
      @NotBlank @Size(max = 100) String name,
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank @Size(min = 8, max = 72) String password) {}

  record Login(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {}

  record Profile(@NotBlank @Size(max = 100) String name) {}

  @GetMapping("/auth/csrf")
  Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken());
  }

  @PostMapping("/auth/register")
  @ResponseStatus(CREATED)
  Object register(@Valid @RequestBody Register r) {
    if (r.password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
      throw new IllegalArgumentException("Password exceeds 72 bytes");
    return repo.save(
            new Account(
                r.name, r.email.toLowerCase(Locale.ROOT), encoder.encode(r.password), "USER"))
        .view();
  }

  @PostMapping("/auth/login")
  Object login(@Valid @RequestBody Login l, HttpServletRequest req, HttpServletResponse res) {
    var account =
        repo.findByEmail(l.email.toLowerCase(Locale.ROOT))
            .filter(a -> encoder.matches(l.password, a.passwordHash))
            .orElseThrow(
                () -> new ResponseStatusException(UNAUTHORIZED, "Invalid email or password"));
    if (req.getSession(false) != null) req.changeSessionId();
    var auth =
        new UsernamePasswordAuthenticationToken(
            account.email, null, List.of(new SimpleGrantedAuthority("ROLE_" + account.role)));
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(auth);
    SecurityContextHolder.setContext(context);
    new HttpSessionSecurityContextRepository().saveContext(context, req, res);
    return account.view();
  }

  @GetMapping("/profile")
  Object profile(Principal p) {
    return user(p).view();
  }

  @PatchMapping("/profile")
  Object rename(Principal p, @Valid @RequestBody Profile r) {
    var a = user(p);
    a.name = r.name.strip();
    return repo.save(a).view();
  }
}

@RestControllerAdvice
class Errors {
  @ExceptionHandler({DataIntegrityViolationException.class, ConcurrencyFailureException.class})
  ResponseEntity<?> conflict(Exception e) {
    return message(CONFLICT, "Duplicate record, invalid reference or concurrent change");
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<?> validation(MethodArgumentNotValidException e) {
    var field = e.getBindingResult().getFieldError();
    return message(
        BAD_REQUEST,
        field == null ? "Invalid request" : field.getField() + " " + field.getDefaultMessage());
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<?> invalid(IllegalArgumentException e) {
    return message(BAD_REQUEST, e.getMessage());
  }

  @ExceptionHandler(ResponseStatusException.class)
  ResponseEntity<?> failure(ResponseStatusException e) {
    return message(e.getStatusCode(), e.getReason());
  }

  private ResponseEntity<?> message(HttpStatusCode status, String text) {
    return ResponseEntity.status(status)
        .body(Map.of("message", text == null ? "Request failed" : text, "status", status.value()));
  }
}
