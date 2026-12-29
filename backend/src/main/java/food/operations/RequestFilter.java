package food.operations;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.time.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class RequestFilter extends OncePerRequestFilter {
  private final StringRedisTemplate redis;
  private final Logger log = LoggerFactory.getLogger(RequestFilter.class);
  private final Map<String, Integer> fallback = new HashMap<>();
  private long window;

  RequestFilter(StringRedisTemplate redis) {
    this.redis = redis;
  }

  private boolean limited(HttpServletRequest req) {
    String path = req.getRequestURI();
    if (!req.getMethod().equals("POST")) return false;
    int limit =
        switch (path) {
          case "/api/v1/auth/login" -> 30;
          case "/api/v1/auth/register" -> 15;
          case "/api/v1/orders", "/api/v1/checkout" -> 60;
          default -> 120;
        };
    long minute = Instant.now().getEpochSecond() / 60;
    String key = "foodio:rate:" + minute + ":" + limit + ":" + req.getRemoteAddr();
    try {
      Long count = redis.opsForValue().increment(key);
      if (count == 1) redis.expire(key, Duration.ofMinutes(2));
      return count > limit;
    } catch (org.springframework.dao.DataAccessException unavailable) {
      synchronized (fallback) {
        if (window != minute) {
          fallback.clear();
          window = minute;
        }
        return fallback.merge(key, 1, Integer::sum) > limit;
      }
    }
  }

  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws java.io.IOException, ServletException {
    var id = UUID.randomUUID().toString();
    res.setHeader("X-Request-ID", id);
    long start = System.nanoTime();
    try (var context = MDC.putCloseable("requestId", id)) {
      try {
        if (limited(req)) {
          res.setStatus(429);
          res.setHeader("Retry-After", "60");
          res.setContentType("application/problem+json");
          res.getWriter().print("{\"detail\":\"Too many attempts. Try again in a minute.\"}");
          return;
        }
        chain.doFilter(req, res);
      } finally {
        log.atInfo()
            .addKeyValue("method", req.getMethod())
            .addKeyValue("status", res.getStatus())
            .addKeyValue("durationMs", (System.nanoTime() - start) / 1000000)
            .log("HTTP request");
      }
    }
  }
}
