package food.identity;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.util.UUID;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class Security {
  @Bean
  BCryptPasswordEncoder passwords() {
    return new BCryptPasswordEncoder(12);
  }

  @Bean
  SecretKey key(
      @org.springframework.beans.factory.annotation.Value("${foodio.jwt-key:${JWT_KEY:}}")
          String secret,
      org.springframework.core.env.Environment env)
      throws Exception {
    if (secret.isBlank() && env.matchesProfiles("prod"))
      throw new IllegalStateException("JWT_KEY required");
    if (!secret.isBlank()) {
      byte[] bytes = java.util.Base64.getDecoder().decode(secret);
      if (bytes.length != 32) throw new IllegalArgumentException("Expected 32-byte JWT key");
      return new javax.crypto.spec.SecretKeySpec(bytes, "HmacSHA256");
    }
    return KeyGenerator.getInstance("HmacSHA256").generateKey();
  }

  @Bean
  JwtEncoder encoder(SecretKey key) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(key));
  }

  @Bean
  JwtDecoder decoder(SecretKey key, Accounts accounts) {
    var decoder = NimbusJwtDecoder.withSecretKey(key).build();
    return token -> {
      var jwt = decoder.decode(token);
      accounts
          .findById(UUID.fromString(jwt.getSubject()))
          .filter(
              a ->
                  a.enabled
                      && a.role.equals(jwt.getClaimAsString("role"))
                      && a.revision == ((Number) jwt.getClaim("revision")).longValue())
          .orElseThrow(() -> new BadJwtException("Session expired"));
      return jwt;
    };
  }

  @Bean
  SecurityFilterChain chain(HttpSecurity http) throws Exception {
    var roles = new JwtGrantedAuthoritiesConverter();
    roles.setAuthoritiesClaimName("role");
    roles.setAuthorityPrefix("ROLE_");
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(roles);
    // Only explicit Authorization headers authenticate requests.
    return http.csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/api/v1/auth/register",
                        "/api/v1/auth/login",
                        "/actuator/health",
                        "/actuator/health/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/v3/api-docs/**",
                        "/error")
                    .permitAll()
                    .requestMatchers("/api/v1/users/me/addresses/**")
                    .hasRole("CUSTOMER")
                    .requestMatchers("/api/v1/work/daily")
                    .hasRole("RESTAURANT_OWNER")
                    .requestMatchers("/api/v1/work/**")
                    .authenticated()
                    .requestMatchers(
                        "/api/v1/reviews/**",
                        "/api/v1/cart/**",
                        "/api/v1/checkout",
                        "/api/v1/orders")
                    .hasRole("CUSTOMER")
                    .requestMatchers("/api/v1/owner/**")
                    .hasRole("RESTAURANT_OWNER")
                    .requestMatchers("/api/v1/restaurants/**")
                    .permitAll()
                    .requestMatchers("/api/v1/admin/**")
                    .hasRole("ADMIN")
                    .requestMatchers("/api/v1/users/me", "/api/v1/auth/logout")
                    .authenticated()
                    .anyRequest()
                    .denyAll())
        .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter)))
        .build();
  }
}
