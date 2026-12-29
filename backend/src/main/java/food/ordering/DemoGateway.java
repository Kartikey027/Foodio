package food.ordering;

import static food.market.Store.check;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.*;
import org.springframework.stereotype.Component;

@Component
public class DemoGateway {
  public record Event(
      UUID order, UUID reference, BigDecimal amount, String currency, String result) {}

  private final SecretKey key;

  DemoGateway() throws Exception {
    key = KeyGenerator.getInstance("HmacSHA256").generateKey();
  }

  private byte[] sign(Event event) {
    try {
      var mac = Mac.getInstance("HmacSHA256");
      mac.init(key);
      return mac.doFinal(event.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    } catch (java.security.GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }

  public void verify(Event event, byte[] signature) {
    check(MessageDigest.isEqual(sign(event), signature), "Invalid demo signature");
    check(
        Set.of("SUCCEEDED", "FAILED").contains(event.result()) && "INR".equals(event.currency()),
        "Invalid provider event");
  }

  void simulate(Event event, java.util.function.BiConsumer<Event, byte[]> callback) {
    callback.accept(event, sign(event));
  }
}
