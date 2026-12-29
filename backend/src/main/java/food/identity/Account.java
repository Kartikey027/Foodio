package food.identity;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

@Entity
class Account {
    @Id UUID id = UUID.randomUUID();
    String name;
    String email;
    String passwordHash;
    String role = "CUSTOMER";
    boolean enabled = true;
    @Version long revision;
}

interface Accounts extends JpaRepository<Account, UUID> {
    Optional<Account> findByEmail(String email);
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Account a set a.revision = a.revision + 1 where a.id = ?1")
    void revoke(UUID id);
}
