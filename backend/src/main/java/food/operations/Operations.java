package food.operations;

import static food.market.Store.check;

import food.market.Store;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Operations {
  final Store s;
  final JdbcTemplate db;

  Operations(Store s) {
    this.s = s;
    db = s.db;
  }

  record Decision(boolean enabled, @NotBlank @Size(max = 200) String reason) {}

  record Review(@Min(1) @Max(5) int stars, @NotBlank @Size(max = 500) String comment) {}

  record Label(@NotBlank @Size(max = 60) String name) {}

  record Coupon(
      @Pattern(regexp = "[A-Z0-9_-]{2,32}") @NotNull String code,
      @Min(1) @Max(100) int percent,
      @Min(0) @Max(99999999) int minimum,
      @Min(1) @Max(99999999) int cap,
      @NotNull LocalDate starts,
      @NotNull LocalDate ends,
      @Positive int totalLimit,
      @Positive int userLimit) {}

  int offset(int page) {
    check(page >= 0 && page <= 100000, "Invalid page");
    return page * 20;
  }

  void audit(UUID id, String action, String reason) {
    db.update(
        "insert into audit(id,actor,target,action,reason) values(?,?,?,?,?)",
        UUID.randomUUID(),
        s.me(),
        id,
        action,
        reason);
  }

  @GetMapping("/admin/users")
  Object users(
      @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
    String like = "%" + q.strip().toLowerCase(Locale.ROOT) + "%";
    return db.queryForList(
        "select id,name,email,role,enabled from account where lower(name) like ? or email like ?"
            + " order by email limit 20 offset ?",
        like,
        like,
        offset(page));
  }

  @PostMapping("/admin/users/{id}")
  void user(@PathVariable UUID id, @RequestBody @Valid Decision d) {
    check(!id.equals(s.me()), "You cannot disable yourself");
    s.one("select id from account where id=? for update", id);
    check(
        d.enabled
            || db.queryForObject(
                    "select count(*) from purchase where driver=? and status='PICKED_UP'",
                    Integer.class,
                    id)
                == 0,
        "Driver has an order in transit");
    db.update("update account set enabled=?,revision=revision+1 where id=?", d.enabled, id);
    audit(id, d.enabled ? "ENABLE" : "DISABLE", d.reason);
  }

  @GetMapping("/admin/audit")
  Object log(@RequestParam(defaultValue = "0") int page) {
    return db.queryForList(
        "select a.id,a.occurred,a.action,a.reason,a.target,a.actor,u.name from audit a left join"
            + " account u on u.id=a.actor order by occurred desc,a.id limit 20 offset ?",
        offset(page));
  }

  @GetMapping("/admin/coupons")
  Object coupons(@RequestParam(defaultValue = "0") int page) {
    return db.queryForList("select * from coupon order by code limit 20 offset ?", offset(page));
  }

  @PostMapping("/admin/coupons")
  void create(@RequestBody @Valid Coupon c) {
    check(
        !c.ends.isBefore(c.starts) && c.userLimit <= c.totalLimit,
        "Check dates and redemption limits");
    db.update(
        "insert into coupon values(?,?,?,?,?,?,?,?,true)",
        c.code,
        c.percent,
        c.minimum,
        c.cap,
        c.starts,
        c.ends,
        c.totalLimit,
        c.userLimit);
    s.audit(null, "CREATE COUPON " + c.code);
  }

  @PostMapping("/admin/coupons/{code}")
  void change(@PathVariable String code, @Valid @RequestBody Decision d) {
    check(
        db.update("update coupon set enabled=? where code=?", d.enabled, code) == 1,
        "Coupon not found");
    audit(null, (d.enabled ? "ENABLE " : "DISABLE ") + "COUPON " + code, d.reason);
  }

  @GetMapping("/admin/categories")
  Object labels(@RequestParam(defaultValue = "0") int page) {
    return db.queryForList(
        "select r.id,r.name,r.cuisine,c.id as category_id,c.name as category from restaurant r left"
            + " join category c on r.id=c.restaurant_id where r.status<>'ARCHIVED' order by"
            + " r.name,r.id,c.id limit 20 offset ?",
        offset(page));
  }

  @PutMapping("/admin/categories/{id}")
  void category(
      @PathVariable UUID id,
      @RequestParam(required = false) UUID category,
      @RequestBody @Valid Label label) {
    s.one("select id from restaurant where id=? for update", id);
    if (category == null)
      db.update("update restaurant set cuisine=? where id=?", label.name.strip(), id);
    else
      check(
          db.update(
                  "update category set name=? where restaurant_id=? and id=?",
                  label.name.strip(),
                  id,
                  category)
              == 1,
          "Category not found");
    db.update("update restaurant set version=version+1 where id=?", id);
    s.audit(id, category == null ? "EDIT CUISINE" : "EDIT CATEGORY " + category);
  }

  @PostMapping("/reviews/{order}")
  void review(@PathVariable UUID order, @Valid @RequestBody Review r) {
    var restaurant =
        (UUID)
            s.one(
                    "select restaurant_id from purchase where id=? and customer=? and"
                        + " status='DELIVERED'",
                    order,
                    s.me())
                .get("restaurant_id");
    lock(restaurant);
    check(
        db.queryForObject("select count(*) from review where order_id=?", Integer.class, order)
            == 0,
        "Order already reviewed");
    db.update(
        "insert into review(order_id,restaurant_id,stars,comment_text) values(?,?,?,?)",
        order,
        restaurant,
        r.stars,
        r.comment.strip());
    refresh(restaurant);
    s.audit(order, "REVIEW");
  }

  void lock(UUID restaurant) {
    s.one("select id from restaurant where id=? for update", restaurant);
  }

  void refresh(UUID id) {
    var stats =
        s.one(
            "select count(*) as n,coalesce(avg(cast(stars as decimal(4,2))),0) as score from review"
                + " where restaurant_id=? and visible",
            id);
    db.update(
        "update restaurant set rating=?,reviews=? where id=?",
        stats.get("score"),
        stats.get("n"),
        id);
  }

  @GetMapping("/restaurants/{id}/reviews")
  Object visible(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page) {
    return db.queryForList(
        "select v.stars,v.comment_text,v.created from review v join restaurant r on"
            + " v.restaurant_id=r.id where r.id=? and r.status='ACTIVE' and v.visible order by"
            + " v.created desc,v.order_id limit 20 offset ?",
        id,
        offset(page));
  }

  @GetMapping("/admin/reviews")
  Object reviews(@RequestParam(defaultValue = "0") int page) {
    return db.queryForList(
        "select v.*,r.name from review v join restaurant r on r.id=v.restaurant_id order by"
            + " v.created desc,v.order_id limit 20 offset ?",
        offset(page));
  }

  @PostMapping("/admin/reviews/{id}")
  void moderate(@PathVariable UUID id, @RequestBody @Valid Decision d) {
    UUID restaurant =
        (UUID) s.one("select restaurant_id from review where order_id=?", id).get("restaurant_id");
    lock(restaurant);
    db.update("update review set visible=? where order_id=?", d.enabled, id);
    refresh(restaurant);
    audit(id, d.enabled ? "RESTORE REVIEW" : "HIDE REVIEW", d.reason);
  }

  @GetMapping("/admin/summary")
  Object summary() {
    return db.queryForList(
        "select status,count(*) as n from purchase group by status order by status");
  }
}
