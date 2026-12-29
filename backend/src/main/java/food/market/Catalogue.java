package food.market;

import static food.market.Store.*;

import com.fasterxml.jackson.databind.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class Catalogue {
  final Store store;
  final org.springframework.jdbc.core.JdbcTemplate db;
  final StringRedisTemplate redis;
  final ObjectMapper json;

  Catalogue(Store store, StringRedisTemplate redis, ObjectMapper json) {
    this.store = store;
    this.db = store.db;
    this.redis = redis;
    this.json = json;
  }

  record Details(
      @NotBlank @Size(max = 100) String name,
      @NotBlank @Size(max = 80) String cuisine,
      @NotBlank @Size(max = 80) String city,
      @NotBlank @Size(max = 200) String street,
      @Pattern(regexp = "(https://[^ ]+)?") @Size(max = 500) String image,
      @NotNull LocalTime opens,
      @NotNull LocalTime closes,
      boolean accepting) {}

  record Dish(
      @NotNull UUID category,
      @NotBlank @Size(max = 100) String name,
      @Size(max = 500) String description,
      @Pattern(regexp = "(https://[^ ]+)?") @Size(max = 500) String image,
      @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal price,
      boolean veg,
      boolean available) {}

  record Label(@NotBlank @Size(max = 60) String name) {}

  @GetMapping("/owner/restaurants")
  Object mine(@RequestParam(defaultValue = "0") int page) {
    check(page >= 0 && page < 100000, "Invalid page");
    return db.queryForList(
        "select * from restaurant where owner_id=? and status<>'ARCHIVED' order by name,id limit 20"
            + " offset ?",
        store.me(),
        page * 20);
  }

  @GetMapping("/admin/restaurants")
  Object queue(@RequestParam(defaultValue = "0") int page) {
    check(page >= 0 && page < 100000, "Invalid page");
    return db.queryForList(
        "select * from restaurant where status in ('PENDING_APPROVAL','ACTIVE','SUSPENDED') order"
            + " by status desc,name,id limit 20 offset ?",
        page * 20);
  }

  @PostMapping("/owner/restaurants")
  @Transactional
  Object create(@Valid @RequestBody Details d) {
    UUID id = UUID.randomUUID();
    db.update(
        "insert into"
            + " restaurant(id,owner_id,name,cuisine,city,street,image,opens,closes,accepting,status)"
            + " values(?,?,?,?,?,?,?,?,?,?,'DRAFT')",
        id,
        store.me(),
        d.name,
        d.cuisine,
        d.city,
        d.street,
        d.image,
        d.opens,
        d.closes,
        d.accepting);
    store.audit(id, "CREATE");
    return Map.of("id", id);
  }

  Map<String, Object> owned(UUID id) {
    return store.one(
        "select * from restaurant where id=? and owner_id=? and status<>'ARCHIVED' for update",
        id,
        store.me());
  }

  @PutMapping("/owner/restaurants/{id}")
  @Transactional
  void edit(@PathVariable UUID id, @Valid @RequestBody Details d) {
    var old = owned(id);
    check(!old.get("status").equals("SUSPENDED"), "Restaurant suspended");
    boolean changed =
        !d.name.equals(old.get("name"))
            || !d.city.equals(old.get("city"))
            || !d.street.equals(old.get("street"));
    db.update(
        "update restaurant set name=?, cuisine=?,"
            + " city=?,street=?,image=?,opens=?,closes=?,accepting=?,status=?,version=version+1"
            + " where id=?",
        d.name,
        d.cuisine,
        d.city,
        d.street,
        d.image,
        d.opens,
        d.closes,
        d.accepting,
        changed ? "DRAFT" : old.get("status"),
        id);
    store.audit(id, "EDIT");
  }

  @PostMapping("/owner/restaurants/{id}/{action:submit|archive}")
  @Transactional
  void submit(@PathVariable UUID id, @PathVariable String action) {
    var old = owned(id);
    if (action.equals("submit"))
      check(Set.of("DRAFT", "REJECTED").contains(old.get("status")), "Cannot submit");
    status(id, action.equals("submit") ? "PENDING_APPROVAL" : "ARCHIVED");
  }

  void status(UUID id, String state) {
    db.update("update restaurant set status=?,version=version+1 where id=?", state, id);
    store.audit(id, state);
  }

  @PostMapping("/admin/restaurants/{id}/{state}")
  @Transactional
  void approve(@PathVariable UUID id, @PathVariable String state) {
    var old = store.one("select status from restaurant where id=? for update", id).get("status");
    check(
        switch (state) {
          case "ACTIVE" -> Set.of("PENDING_APPROVAL", "SUSPENDED").contains(old);
          case "REJECTED" -> old.equals("PENDING_APPROVAL");
          case "SUSPENDED" -> old.equals("ACTIVE");
          default -> false;
        },
        "Invalid approval decision");
    status(id, state);
  }

  void touch(UUID id, String action) {
    db.update("update restaurant set version=version+1 where id=?", id);
    store.audit(id, action);
  }

  @PostMapping("/owner/restaurants/{id}/categories")
  @Transactional
  void category(@PathVariable UUID id, @Valid @RequestBody Label label) {
    owned(id);
    db.update("insert into category values(?,?,?)", UUID.randomUUID(), id, label.name.strip());
    touch(id, "CATEGORY");
  }

  @PostMapping("/owner/restaurants/{id}/dishes")
  @Transactional
  void add(@PathVariable UUID id, @Valid @RequestBody Dish d) {
    owned(id);
    validate(id, d);
    db.update(
        "insert into dish(id,restaurant_id,category_id,name,description,image,price,veg,available)"
            + " values(?,?,?,?,?,?,?,?,?)",
        UUID.randomUUID(),
        id,
        d.category,
        d.name,
        d.description,
        d.image,
        d.price,
        d.veg,
        d.available);
    touch(id, "ADD DISH");
  }

  void validate(UUID id, Dish d) {
    store.one("select id from category where restaurant_id=? and id=?", id, d.category);
  }

  @PutMapping("/owner/restaurants/{id}/dishes/{item}")
  @Transactional
  void update(@PathVariable UUID id, @PathVariable UUID item, @Valid @RequestBody Dish d) {
    owned(id);
    validate(id, d);
    check(
        db.update(
                "update dish set"
                    + " category_id=?,name=?,description=?,image=?,price=?,veg=?,available=? where"
                    + " id=? and restaurant_id=? and not archived",
                d.category,
                d.name,
                d.description,
                d.image,
                d.price,
                d.veg,
                d.available,
                item,
                id)
            == 1,
        "Unknown dish");
    touch(id, "EDIT " + item);
  }

  @DeleteMapping("/owner/restaurants/{id}/dishes/{item}")
  @Transactional
  void archive(@PathVariable UUID id, @PathVariable UUID item) {
    owned(id);
    check(
        db.update("update dish set archived=true where id=? and restaurant_id=?", item, id) == 1,
        "Unknown dish");
    touch(id, "ARCHIVE " + item);
  }

  @GetMapping("/restaurants")
  Object discover(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "false") boolean veg,
      @RequestParam(defaultValue = "false") boolean open,
      @RequestParam(defaultValue = "0") int rating,
      @RequestParam(defaultValue = "99999999.99") BigDecimal max,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "rating") String sort) {
    check(page >= 0 && page < 100000, "Invalid page");
    var t = now();
    String like = "%" + q.toLowerCase(Locale.ROOT) + "%";
    return db.queryForList(
        """
select * from (select r.id,r.name,r.city,r.cuisine,r.image,r.rating,r.reviews,min(d.price) as cheapest,max(d.price) as highest,
"""
            + OPEN
            + """
as is_open from restaurant r join dish d on r.id=d.restaurant_id
where status='ACTIVE' and d.available and not d.archived and (not ? or d.veg) and r.rating>=? and d.price<=?
and (lower(r.name) like ? or lower(r.cuisine) like ? or lower(d.name) like ?)
group by r.id,r.name,r.city,r.cuisine,r.image,r.rating,r.reviews,r.opens,r.closes,r.accepting
) results where (not ? or is_open) order by
"""
            + (sort.equals("price") ? " cheapest" : " rating desc")
            + ",id limit 12 offset ?",
        t,
        t,
        t,
        t,
        veg,
        rating,
        max,
        like,
        like,
        like,
        open,
        page * 12);
  }

  @GetMapping("/owner/restaurants/{id}/menu")
  Object manage(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page) {
    check(page >= 0 && page < 100000, "Invalid page");
    var r = owned(id);
    return Map.of(
        "restaurant",
        r,
        "categories",
        db.queryForList("select id,name from category where restaurant_id=? order by name", id),
        "items",
        items(id, "", page, 24, false));
  }

  Object items(UUID id, String q, int page, int size, boolean visible) {
    return db.queryForList(
        "select d.*, c.name as section from dish d join category c on c.id=d.category_id where"
            + " d.restaurant_id=? and not d.archived and (not ? or available) and lower(d.name)"
            + " like ? order by c.name,d.name,d.id limit ? offset ?",
        id,
        visible,
        "%" + q.toLowerCase(Locale.ROOT) + "%",
        size,
        page * size);
  }

  @GetMapping("/restaurants/{id}")
  Object menu(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page)
      throws Exception {
    check(page >= 0 && page < 100000, "Invalid page");
    var t = now();
    var r =
        store.one(
            "select id,name,cuisine,street,city,image,opens,closes,version,"
                + OPEN
                + " as is_open from restaurant where id=? and status='ACTIVE'",
            t,
            t,
            t,
            t,
            id);
    String key = "foodio:menu:" + id + ":" + r.get("version") + ":" + page;
    if (q.isBlank())
      try {
        String cached = redis.opsForValue().get(key);
        if (cached != null) return Map.of("restaurant", r, "items", json.readTree(cached));
      } catch (org.springframework.dao.DataAccessException ignored) {
      }
    var items = items(id, q.isBlank() ? "" : q, page, 24, true);
    if (q.isBlank())
      try {
        redis.opsForValue().set(key, json.writeValueAsString(items), Duration.ofMinutes(5));
      } catch (org.springframework.dao.DataAccessException ignored) {
      }
    return Map.of("restaurant", r, "items", items);
  }
}
