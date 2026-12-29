package food.identity;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=${TEST_DATABASE_URL:jdbc:h2:mem:test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE}",
      "spring.datasource.password=${TEST_DATABASE_PASSWORD:test}"
    })
@AutoConfigureMockMvc
class JourneyTest {
  @Autowired MockMvc api;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate db;
  String key = "test-order";

  JsonNode call(String token, String method, String path, Object body, int status)
      throws Exception {
    var req =
        request(HttpMethod.valueOf(method), "/api/v1/" + path)
            .contentType("application/json")
            .header("Idempotency-Key", key);
    if (token != null) req.header("Authorization", "Bearer " + token);
    if (body != null) req.content(json.writeValueAsBytes(body));
    var res = api.perform(req).andReturn().getResponse();
    assertEquals(status, res.getStatus(), path + " " + res.getContentAsString());
    return json.readTree(res.getContentAsByteArray());
  }

  String actor(String role) throws Exception {
    String email = UUID.randomUUID() + "@example.com";
    var data = Map.of("name", "Demo", "email", email, "password", "testpassword");
    call(null, "POST", "auth/register", data, 201);
    db.update("update account set role=? where email=?", role, email);
    return call(null, "POST", "auth/login", data, 200).get("token").asText();
  }

  @Test
  void journey() throws Exception {
    call("bad.token", "GET", "users/me", null, 401);
    String owner = actor("RESTAURANT_OWNER"),
        admin = actor("ADMIN"),
        other = actor("RESTAURANT_OWNER");
    var profile =
        Map.of(
            "name",
            "Oven",
            "cuisine",
            "Italian",
            "city",
            "Delhi",
            "street",
            "Market",
            "opens",
            "00:00",
            "closes",
            "00:00",
            "accepting",
            true);
    String id = call(owner, "POST", "owner/restaurants", profile, 200).get("id").asText();
    String root = "owner/restaurants/" + id;
    call(other, "PUT", root, profile, 404);
    call(owner, "POST", root + "/submit", null, 200);
    call(null, "GET", "restaurants/" + id, null, 404);
    call(admin, "POST", "admin/restaurants/" + id + "/ACTIVE", null, 200);
    call(owner, "POST", root + "/categories", Map.of("name", "Lunch"), 200);
    String cat =
        call(owner, "GET", root + "/menu", null, 200).get("categories").get(0).get("id").asText();
    var dish =
        new HashMap<String, Object>(
            Map.of("category", cat, "name", "Pizza", "price", 300, "available", true, "veg", true));
    call(owner, "POST", root + "/dishes", dish, 200);
    assertTrue(call(null, "GET", "restaurants?q=pizza&veg=true&open=true", null, 200).size() > 0);
    String item =
        call(null, "GET", "restaurants/" + id, null, 200).get("items").get(0).get("id").asText();
    dish.put("price", 350);
    call(owner, "PUT", root + "/dishes/" + item, dish, 200);
    assertEquals(
        350,
        call(null, "GET", "restaurants/" + id, null, 200).get("items").get(0).get("price").asInt());
    String buyer = actor("CUSTOMER");
    String address =
        call(
                buyer,
                "POST",
                "users/me/addresses",
                Map.of("label", "Home", "street", "Park", "city", "Delhi", "postalCode", "110001"),
                201)
            .get("id")
            .asText();
    call(buyer, "PUT", "cart", Map.of("dish", item, "quantity", 2, "price", 1), 200);
    var selection =
        new HashMap<String, Object>(Map.of("address", address, "coupon", "WELCOME", "expected", 1));
    assertEquals(635, call(buyer, "POST", "checkout", selection, 200).get("total").asInt());
    call(buyer, "POST", "orders", selection, 409);
    assertEquals(0, call(buyer, "GET", "work", null, 200).size());
    dish.put("available", false);
    call(owner, "PUT", root + "/dishes/" + item, dish, 200);
    selection.put("expected", 635);
    call(buyer, "POST", "orders", selection, 409);
    dish.put("available", true);
    call(owner, "PUT", root + "/dishes/" + item, dish, 200);
    var order = call(buyer, "POST", "orders", selection, 200);
    assertEquals(order, call(buyer, "POST", "orders", selection, 200));
    assertEquals(1, call(buyer, "GET", "work", null, 200).size());
    call(buyer, "PUT", "cart", Map.of("dish", item, "quantity", 2), 200);
    call(buyer, "POST", "checkout", selection, 409);
    String path = "work/" + order.get("id").asText();
    call(other, "POST", path + "/demo/SUCCEEDED", null, 404);
    call(buyer, "POST", path + "/demo/SUCCEEDED", null, 200);
    call(buyer, "POST", path + "/demo/SUCCEEDED", null, 200);
    assertEquals(3, call(buyer, "GET", "work", null, 200).get(0).get("history").size());
    call(other, "POST", path + "/ACCEPT", Map.of(), 403);
    call(owner, "POST", path + "/READY", Map.of(), 409);
    for (String action : List.of("ACCEPT", "PREPARE", "READY"))
      call(owner, "POST", path + "/" + action, Map.of(), 200);
    String driver = actor("DELIVERY_PARTNER"), stranger = actor("DELIVERY_PARTNER");
    String driverId = call(driver, "GET", "users/me", null, 200).get("id").asText();
    call(admin, "GET", "work", null, 200);
    call(admin, "GET", "work/drivers", null, 200);
    call(admin, "POST", path + "/ASSIGN", Map.of("driver", driverId), 200);
    assertEquals(0, call(stranger, "GET", "work", null, 200).size());
    call(stranger, "POST", path + "/TAKE", Map.of(), 403);
    call(driver, "POST", path + "/DECLINE", Map.of("reason", "Unavailable"), 200);
    call(admin, "POST", path + "/ASSIGN", Map.of("driver", driverId), 200);
    for (String action : List.of("TAKE", "PICKUP", "DELIVER"))
      call(driver, "POST", path + "/" + action, Map.of(), 200);
    call(driver, "POST", path + "/PICKUP", Map.of(), 409);
    assertEquals("DELIVERED", call(buyer, "GET", "work", null, 200).get(0).get("status").asText());
    assertTrue(
        db.queryForObject("select count(*) from audit where action like 'DENIED%'", Integer.class)
            >= 4);
    String review = "reviews/" + order.get("id").asText();
    var rating = Map.of("stars", 5, "comment", "Great pizza");
    call(stranger, "POST", review, rating, 403);
    call(buyer, "POST", review, Map.of("stars", 6, "comment", "Bad rating"), 400);
    call(buyer, "POST", review, rating, 200);
    call(buyer, "POST", review, rating, 409);
    assertEquals(
        5, call(null, "GET", "restaurants?q=pizza", null, 200).get(0).get("rating").asInt());
    call(admin, "POST", "admin/" + review, Map.of("enabled", false, "reason", "Spam"), 200);
    assertEquals(0, call(null, "GET", "restaurants/" + id + "/reviews", null, 200).size());
    assertEquals(
        0, call(null, "GET", "restaurants?q=pizza", null, 200).get(0).get("rating").asInt());
    call(admin, "POST", "admin/" + review, Map.of("enabled", true, "reason", "Verified"), 200);
    call(admin, "GET", "admin/audit", null, 200);
    call(admin, "GET", "admin/users", null, 200);
    call(admin, "GET", "admin/summary", null, 200);
    call(admin, "GET", "admin/restaurants", null, 200);
    call(owner, "GET", "owner/restaurants", null, 200);
    assertEquals(0, call(owner, "GET", root + "/menu?page=1", null, 200).get("items").size());
    call(admin, "GET", "admin/diagnostics", null, 200);
    call(buyer, "GET", "admin/diagnostics", null, 403);
    call(admin, "GET", "admin/categories", null, 200);
    call(admin, "PUT", "admin/categories/" + id, Map.of("name", "Italian"), 200);
    call(
        admin,
        "POST",
        "admin/coupons",
        Map.of(
            "code",
            "SPRING",
            "percent",
            10,
            "minimum",
            100,
            "cap",
            50,
            "starts",
            "2025-01-01",
            "ends",
            "2030-01-01",
            "totalLimit",
            5,
            "userLimit",
            1),
        200);
    call(admin, "POST", "admin/coupons/SPRING", Map.of("enabled", false, "reason", "Expired"), 200);
    call(buyer, "POST", "checkout", Map.of("coupon", "SPRING"), 409);
    assertEquals(0, call(buyer, "GET", "work?page=1", null, 200).size());
    call(owner, "GET", "work/daily", null, 200);
    call(admin, "POST", "admin/users/" + driverId, Map.of("enabled", false, "reason", "Test"), 200);
    call(driver, "GET", "users/me", null, 401);
    call(
        admin,
        "POST",
        "admin/users/" + driverId,
        Map.of("enabled", true, "reason", "Restored"),
        200);
    call(driver, "GET", "users/me", null, 401);
    selection.remove("coupon");
    selection.put("expected", 735);
    key = "failed-attempt";
    String failed = "work/" + call(buyer, "POST", "orders", selection, 200).get("id").asText();
    call(buyer, "POST", failed + "/demo/FAILED", null, 200);
    call(buyer, "POST", failed + "/demo/FAILED", null, 200);
    call(buyer, "POST", failed + "/demo/SUCCEEDED", null, 409);
    assertEquals(
        "PAYMENT_FAILED", call(buyer, "GET", "work", null, 200).get(0).get("status").asText());
    call(buyer, "PUT", "cart", Map.of("dish", item, "quantity", 2), 200);
    key = "refund";
    String refund = "work/" + call(buyer, "POST", "orders", selection, 200).get("id").asText();
    call(buyer, "POST", refund + "/demo/SUCCEEDED", null, 200);
    call(owner, "POST", refund + "/REJECT", Map.of("reason", "No stock"), 200);
    call(admin, "POST", refund + "/REFUND", Map.of(), 200);
    assertEquals("REFUNDED", call(buyer, "GET", "work", null, 200).get(0).get("payment").asText());
  }
}
