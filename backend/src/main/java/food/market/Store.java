package food.market;

import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class Store {
  public final JdbcTemplate db;

  public Store(JdbcTemplate db) {
    this.db = db;
  }

  private Jwt jwt() {
    return (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
  }

  public UUID me() {
    return UUID.fromString(jwt().getSubject());
  }

  public String role() {
    return jwt().getClaimAsString("role");
  }

  public void audit(UUID target, String action) {
    db.update(
        "insert into audit(id,actor,target,action) values(?,?,?,?)",
        UUID.randomUUID(),
        me(),
        target,
        action);
  }

  public static void check(boolean ok, String error) {
    if (!ok) throw new ResponseStatusException(HttpStatus.CONFLICT, error);
  }

  public Map<String, Object> one(String sql, Object... args) {
    return db.queryForList(sql, args).stream()
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Record not found"));
  }

  public static LocalTime now() {
    return LocalTime.now(ZoneId.of("Asia/Kolkata"));
  }

  public static final String OPEN =
      "(accepting and ((opens<closes and opens<=? and closes>?) or (opens>=closes and (opens<=? or"
          + " closes>?))))";
}
