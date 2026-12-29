package food.ordering;

import food.market.Store;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
class AuditFailure {
  private final Store store;

  AuditFailure(Store store) {
    this.store = store;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void denied(UUID id, String action) {
    store.audit(id, "DENIED " + action);
  }
}
