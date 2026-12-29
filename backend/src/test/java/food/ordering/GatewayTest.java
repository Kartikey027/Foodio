package food.ordering;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class GatewayTest {
  @Test
  void tamperedEventsFailVerification() throws Exception {
    var gateway = new DemoGateway();
    var event =
        new DemoGateway.Event(
            UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, "INR", "FAILED");
    gateway.simulate(
        event,
        (original, signature) -> {
          gateway.verify(original, signature);
          var forged =
              new DemoGateway.Event(
                  original.order(), original.reference(), original.amount(), "INR", "SUCCEEDED");
          assertThrows(ResponseStatusException.class, () -> gateway.verify(forged, signature));
        });
  }
}
