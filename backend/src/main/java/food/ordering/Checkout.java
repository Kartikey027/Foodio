package food.ordering;

import static food.market.Store.*;

import food.market.Store;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Checkout {
  final Store store;
  final JdbcTemplate db;

  Checkout(Store s) {
    store = s;
    db = s.db;
  }

  record Change(@NotNull UUID dish, @Min(1) @Max(20) int quantity, boolean replace) {}

  record Selection(UUID address, String coupon, BigDecimal expected) {}

  record Quote(
      List<Map<String, Object>> items,
      BigDecimal subtotal,
      BigDecimal discount,
      BigDecimal fee,
      BigDecimal total,
      String coupon,
      String city) {}

  void lock() {
    store.one("select id from account where id=? for update", store.me());
  }

  @PutMapping("/cart")
  void change(@RequestBody @Valid Change input) {
    lock();
    var dish =
        store.one(
            "select d.restaurant_id from dish d join restaurant r on r.id=d.restaurant_id where"
                + " d.id=? and d.available and not d.archived and r.status='ACTIVE'",
            input.dish);
    if (input.replace) clear();
    check(
        db.queryForObject(
                "select count(*) from cart_line l join dish d on l.dish_id=d.id where customer=?"
                    + " and d.restaurant_id<>?",
                Integer.class,
                store.me(),
                dish.get("restaurant_id"))
            == 0,
        "Switch restaurants? Your current cart will be cleared.");
    int updated =
        db.update(
            "update cart_line set qty=? where customer=? and dish_id=?",
            input.quantity,
            store.me(),
            input.dish);
    if (updated == 0)
      db.update("insert into cart_line values(?,?,?)", store.me(), input.dish, input.quantity);
  }

  @DeleteMapping("/cart/{id}")
  void remove(@PathVariable UUID id) {
    lock();
    db.update("delete from cart_line where customer=? and dish_id=?", store.me(), id);
  }

  @DeleteMapping("/cart")
  void clear() {
    lock();
    db.update("delete from cart_line where customer=?", store.me());
  }

  @GetMapping("/cart")
  Quote cart() {
    lock();
    return quote("", false);
  }

  @PostMapping("/checkout")
  Quote preview(@RequestBody Selection request) {
    lock();
    var q = quote(request.coupon, true);
    if (request.address != null) address(request.address, q.city);
    return q;
  }

  String address(UUID id, String city) {
    check(id != null, "Choose a delivery address");
    var a =
        store.one("select * from address where account_id=? and id=? for update", store.me(), id);
    check(
        city.strip().equalsIgnoreCase(a.get("city").toString().strip()),
        "Delivery is limited to " + city);
    return a.get("street") + ", " + a.get("city") + " " + a.get("postal_code");
  }

  Quote quote(String raw, boolean strict) {
    var restaurants =
        db.queryForList(
            "select distinct restaurant_id from cart_line l join dish d on d.id=l.dish_id where"
                + " customer=?",
            UUID.class,
            store.me());
    check(!strict || restaurants.size() == 1, "Your cart is empty");
    String city = "";
    if (!restaurants.isEmpty()) {
      var t = now();
      var r =
          store.one(
              "select city,status," + OPEN + " as is_open from restaurant where id=? for update",
              t,
              t,
              t,
              t,
              restaurants.get(0));
      city = (String) r.get("city");
      check(
          !strict || ("ACTIVE".equals(r.get("status")) && Boolean.TRUE.equals(r.get("is_open"))),
          "Restaurant is closed");
    }
    var items =
        db.queryForList(
            "select d.id,d.name,d.price,d.restaurant_id,r.name as"
                + " restaurant_name,l.qty,(d.available and not d.archived) as available from"
                + " cart_line l join dish d on d.id=l.dish_id join restaurant r on"
                + " r.id=d.restaurant_id where customer=? order by d.name",
            store.me());
    BigDecimal sub = BigDecimal.ZERO,
        discount = BigDecimal.ZERO,
        fee = BigDecimal.valueOf(items.isEmpty() ? 0 : 35);
    for (var i : items) {
      check(
          !strict || Boolean.TRUE.equals(i.get("available")),
          i.get("name") + " unavailable. Remove it to continue.");
      sub =
          sub.add(
              ((BigDecimal) i.get("price")).multiply(BigDecimal.valueOf((Integer) i.get("qty"))));
    }
    String code = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
    if (!code.isEmpty()) {
      var coupons =
          db.queryForList(
              "select * from coupon where code=? and enabled and current_date between starts and"
                  + " ends for update",
              code);
      check(!coupons.isEmpty(), "Coupon invalid or expired");
      var c = coupons.get(0);
      check(
          sub.compareTo((BigDecimal) c.get("minimum")) >= 0,
          "Minimum subtotal ₹" + c.get("minimum"));
      check(
          db.queryForObject("select count(*) from purchase where coupon=?", Integer.class, code)
                  < (Integer) c.get("total_limit")
              && db.queryForObject(
                      "select count(*) from purchase where coupon=? and customer=?",
                      Integer.class,
                      code,
                      store.me())
                  < (Integer) c.get("user_limit"),
          "Coupon usage limit reached");
      discount =
          sub.multiply((BigDecimal) c.get("percent_off"))
              .movePointLeft(2)
              .setScale(2, RoundingMode.HALF_UP)
              .min((BigDecimal) c.get("cap"));
    }
    return new Quote(
        items,
        sub,
        discount,
        fee,
        sub.add(fee).subtract(discount),
        code.isEmpty() ? null : code,
        city);
  }

  @PostMapping("/orders")
  Object place(@RequestHeader("Idempotency-Key") String key, @RequestBody Selection request) {
    check(!key.isBlank() && key.length() <= 100, "Invalid request key");
    lock();
    var existing =
        db.queryForList(
            "select id from purchase where customer=? and request_key=?", store.me(), key);
    if (!existing.isEmpty()) return existing.get(0);
    var q = quote(request.coupon, true);
    String destination = address(request.address, q.city);
    check(
        request.expected != null && q.total.compareTo(request.expected) == 0,
        "Prices changed. Review your total again.");
    UUID id = UUID.randomUUID();
    var first = q.items.get(0);
    db.update(
        "insert into"
            + " purchase(id,customer,restaurant_id,request_key,status,destination,restaurant_name,subtotal,discount,fee,total,coupon)"
            + " values(?,?,?,?,'PAYMENT_PENDING',?,?,?,?,?,?,?)",
        id,
        store.me(),
        first.get("restaurant_id"),
        key,
        destination,
        first.get("restaurant_name"),
        q.subtotal,
        q.discount,
        q.fee,
        q.total,
        q.coupon);
    for (var i : q.items)
      db.update(
          "insert into order_line values(?,?,?,?,?)",
          id,
          i.get("id"),
          i.get("name"),
          i.get("price"),
          i.get("qty"));
    db.update("insert into payment values(?,?,?,'INR','PENDING')", id, UUID.randomUUID(), q.total);
    db.update(
        "insert into history(order_id,state) values(?,'CREATED'),(?,'PAYMENT_PENDING')", id, id);
    store.audit(id, "CHECKOUT");
    clear();
    return Map.of("id", id);
  }
}
