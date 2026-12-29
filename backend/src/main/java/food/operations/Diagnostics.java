package food.operations;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
class Diagnostics {
  private final JdbcTemplate db;
  private final MeterRegistry meters;

  Diagnostics(JdbcTemplate db, MeterRegistry meters) {
    this.db = db;
    this.meters = meters;
  }

  @GetMapping("/api/v1/admin/diagnostics")
  Object report() {
    var requests = meters.find("http.server.requests").timers();
    long n = requests.stream().mapToLong(t -> t.count()).sum();
    long errors =
        requests.stream()
            .filter(t -> String.valueOf(t.getId().getTag("status")).matches("[45].."))
            .mapToLong(t -> t.count())
            .sum();
    double elapsed = requests.stream().mapToDouble(t -> t.totalTime(TimeUnit.MILLISECONDS)).sum();
    var times =
        db.query(
            "select occurred,lag(occurred) over(partition by order_id order by id) as previous_time"
                + " from history order by id desc limit 500",
            (rs, i) -> {
              var previous = rs.getObject("previous_time", OffsetDateTime.class);
              return previous == null
                  ? -1L
                  : Duration.between(previous, rs.getObject("occurred", OffsetDateTime.class))
                      .toSeconds();
            });
    return Map.of(
        "requests",
        n,
        "errors",
        errors,
        "meanMs",
        Math.round(elapsed / Math.max(1, n)),
        "stepSeconds",
        Math.round(times.stream().filter(v -> v >= 0).mapToLong(v -> v).average().orElse(0)),
        "placed",
        db.queryForObject("select count(*) from history where state='PLACED'", Long.class));
  }
}
