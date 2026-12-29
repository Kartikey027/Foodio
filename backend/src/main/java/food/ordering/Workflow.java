package food.ordering;

import static food.market.Store.*;

import food.market.Store;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/work")
@Transactional
class Workflow {
  final Store store;
  final JdbcTemplate db;
  final DemoGateway gateway;
  final AuditFailure failures;

  Workflow(Store store, DemoGateway gateway, AuditFailure failures) {
    this.failures = failures;
    this.store = store;
    db = store.db;
    this.gateway = gateway;
  }

  @GetMapping
  Object queue(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "") String search,
      @RequestParam(defaultValue = "All") String group) {
    check(page >= 0 && page < 100000, "Invalid page");
    String filter =
        switch (store.role()) {
          case "CUSTOMER" -> "p.customer=?";
          case "ADMIN" -> "? is not null";
          case "RESTAURANT_OWNER" ->
              "r.owner_id=? and p.status not in ('PAYMENT_PENDING','PAYMENT_FAILED')";
          case "DELIVERY_PARTNER" -> "p.driver=?";
          default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        };
    String scope =
        switch (group) {
          case "Incoming" -> " and p.status='PLACED'";
          case "Kitchen" -> " and p.status in ('RESTAURANT_ACCEPTED','PREPARING')";
          case "Delivery" ->
              " and p.status in ('READY_FOR_PICKUP','ASSIGNED','DRIVER_ACCEPTED','PICKED_UP')";
          case "History" -> " and p.status in ('DELIVERED','CANCELLED','PAYMENT_FAILED')";
          default -> "";
        };
    String query = "%" + search.strip().toLowerCase(Locale.ROOT) + "%";
    var rows =
        db.queryForList(
            """
select p.id,p.created,p.restaurant_name,p.status,p.destination,p.total,p.subtotal,p.discount,p.fee,
m.status as payment,r.street as pickup,r.city as city,v.stars
from purchase p join payment m on p.id=m.order_id join restaurant r on r.id=p.restaurant_id
left join review v on v.order_id=p.id where
"""
                + filter
                + scope
                + " and (lower(cast(p.id as varchar)) like ? or lower(p.restaurant_name) like ?)"
                + " order by p.created desc,p.id limit 20 offset ?",
            store.me(),
            query,
            query,
            page * 20);
    if (rows.isEmpty()) return rows;
    var ids = rows.stream().map(row -> row.get("id")).toArray();
    String marks = String.join(",", Collections.nCopies(ids.length, "?"));
    var items =
        db.queryForList(
            "select order_id,name,price,qty from order_line where order_id in (" + marks + ")",
            ids);
    var history =
        db.queryForList(
            "select order_id,state,occurred,reason from history where order_id in ("
                + marks
                + ") order by id",
            ids);
    for (var row : rows) {
      if (store.role().equals("RESTAURANT_OWNER")
          || store.role().equals("DELIVERY_PARTNER") && !"PICKED_UP".equals(row.get("status")))
        row.remove("destination");
      row.put(
          "items", items.stream().filter(i -> row.get("id").equals(i.get("order_id"))).toList());
      row.put(
          "history",
          history.stream().filter(i -> row.get("id").equals(i.get("order_id"))).toList());
    }
    return rows;
  }

  @GetMapping("/daily")
  Object daily() {
    var start =
        java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"))
            .atStartOfDay(java.time.ZoneId.of("Asia/Kolkata"))
            .toOffsetDateTime();
    return store.one(
        "select count(*) as orders,coalesce(sum(case when p.status='DELIVERED' then"
            + " subtotal-discount else 0 end),0) as revenue from purchase p join restaurant r on"
            + " r.id=p.restaurant_id where r.owner_id=? and p.created>=? and p.status not in"
            + " ('PAYMENT_PENDING','PAYMENT_FAILED')",
        store.me(),
        start);
  }

  @PostMapping("/{id}/demo/{result}")
  void simulate(@PathVariable UUID id, @PathVariable String result) {
    var p =
        store.one(
            "select m.* from payment m join purchase p on m.order_id=p.id where p.id=? and"
                + " p.customer=? for update",
            id,
            store.me());
    gateway.simulate(
        new DemoGateway.Event(
            id, (UUID) p.get("reference_id"), (BigDecimal) p.get("amount"), "INR", result),
        this::callback);
  }

  void callback(DemoGateway.Event e, byte[] signature) {
    gateway.verify(e, signature);
    var p =
        store.one(
            "select m.*,p.total,p.status as stage from payment m join purchase p on m.order_id=p.id"
                + " where p.id=? and m.reference_id=? for update",
            e.order(),
            e.reference());
    check(
        e.amount().compareTo((BigDecimal) p.get("total")) == 0
            && e.amount().compareTo((BigDecimal) p.get("amount")) == 0
            && e.currency().equals(p.get("currency")),
        "Payment mismatch");
    if (e.result().equals(p.get("status"))) return;
    if (!"PENDING".equals(p.get("status")) || !"PAYMENT_PENDING".equals(p.get("stage"))) {
      failures.denied(e.order(), "PAYMENT");
      check(false, "Payment finalized");
    }
    db.update("update payment set status=? where order_id=?", e.result(), e.order());
    transition(e.order(), e.result().equals("SUCCEEDED") ? "PLACED" : "PAYMENT_FAILED", null);
  }

  void transition(UUID id, String next, String reason) {
    db.update("update purchase set status=? where id=?", next, id);
    db.update("insert into history(order_id,state,reason) values(?,?,?)", id, next, reason);
    store.audit(id, next);
  }

  @GetMapping("/drivers")
  Object drivers() {
    if (!"ADMIN".equals(store.role())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return db.queryForList(
        "select id,name from account a where enabled and role='DELIVERY_PARTNER' and not exists"
            + " (select 1 from purchase where driver=a.id and status<>'DELIVERED') order by name");
  }

  enum Action {
    ACCEPT,
    REJECT,
    PREPARE,
    READY,
    ASSIGN,
    TAKE,
    DECLINE,
    PICKUP,
    DELIVER,
    CANCEL,
    REFUND
  }

  record Request(UUID driver, String reason) {}

  @PostMapping("/{id}/{action}")
  void progress(@PathVariable UUID id, @PathVariable Action action, @RequestBody Request request) {
    var p =
        store.one(
            "select p.*,r.owner_id from purchase p join restaurant r on p.restaurant_id=r.id where"
                + " p.id=? for update",
            id);
    var me = store.me();
    String role = store.role();
    boolean allowed =
        switch (action) {
          case ACCEPT, REJECT, PREPARE, READY ->
              role.equals("RESTAURANT_OWNER") && me.equals(p.get("owner_id"));
          case ASSIGN, REFUND -> role.equals("ADMIN");
          case CANCEL -> role.equals("CUSTOMER") && me.equals(p.get("customer"));
          default -> role.equals("DELIVERY_PARTNER") && me.equals(p.get("driver"));
        };
    if (!allowed) {
      failures.denied(id, action.name());
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not assigned to this order");
    }
    String current = p.get("status").toString();
    String expected =
        switch (action) {
          case ACCEPT, REJECT, CANCEL -> "PLACED";
          case PREPARE -> "RESTAURANT_ACCEPTED";
          case READY -> "PREPARING";
          case ASSIGN ->
              Set.of("ASSIGNED", "DRIVER_ACCEPTED").contains(current)
                  ? current
                  : "READY_FOR_PICKUP";
          case TAKE, DECLINE -> "ASSIGNED";
          case PICKUP -> "DRIVER_ACCEPTED";
          case DELIVER -> "PICKED_UP";
          case REFUND -> "CANCELLED";
        };
    if (!current.equals(expected)) {
      failures.denied(id, action.name());
      check(false, "Order has moved on. Refresh and try again.");
    }
    String reason = null;
    if (action == Action.REJECT || action == Action.DECLINE) {
      check(
          request.reason != null && !request.reason.isBlank() && request.reason.length() <= 180,
          "Provide a reason (1–180 characters)");
      reason = request.reason.strip();
    }
    if (action == Action.ASSIGN) {
      store.one(
          "select id from account where id=? and enabled and role='DELIVERY_PARTNER' for update",
          request.driver);
      check(
          db.queryForObject(
                  "select count(*) from purchase where driver=? and status<>'DELIVERED'",
                  Integer.class,
                  request.driver)
              == 0,
          "Driver already assigned");
      db.update("update purchase set driver=? where id=?", request.driver, id);
      store.audit(id, "ASSIGN " + request.driver);
    }
    if (action == Action.DECLINE) {
      db.update("update purchase set driver=null where id=?", id);
      store.audit(id, "DECLINE");
    }
    if (action == Action.REJECT || action == Action.CANCEL) {
      db.update("update payment set status='REFUND_PENDING' where order_id=?", id);
      if (action == Action.CANCEL) reason = "Cancelled by customer";
    }
    if (action == Action.REFUND) {
      if (db.update(
              "update payment set status='REFUNDED' where order_id=? and status='REFUND_PENDING'",
              id)
          == 1) {
        db.update("insert into history(order_id,state) values(?,'REFUNDED')", id);
        store.audit(id, "SIMULATED REFUND");
      }
      return;
    }
    transition(
        id,
        switch (action) {
          case ACCEPT -> "RESTAURANT_ACCEPTED";
          case PREPARE -> "PREPARING";
          case READY, DECLINE -> "READY_FOR_PICKUP";
          case ASSIGN -> "ASSIGNED";
          case TAKE -> "DRIVER_ACCEPTED";
          case PICKUP -> "PICKED_UP";
          case DELIVER -> "DELIVERED";
          case REJECT, CANCEL -> "CANCELLED";
          case REFUND -> throw new IllegalStateException();
        },
        reason);
  }
}
