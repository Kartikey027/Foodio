package food.identity;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users/me/addresses")
class AddressController {
    private final JdbcTemplate db;

    AddressController(JdbcTemplate db) {
        this.db = db;
    }

    record Input(@NotBlank @Size(max=40) String label,
                 @NotBlank @Size(max=200) String street,
                 @NotBlank @Size(max=80) String city,
                 @NotBlank @Size(max=12) String postalCode) {}
    record Address(UUID id, String label, String street, String city, String postalCode) {}

    @GetMapping
    List<Address> list(@AuthenticationPrincipal Jwt jwt) {
        return db.query("""
            select id, label, street, city, postal_code from address
            where account_id = ? order by label, id
            """, (rs, row) -> new Address(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getString(5)), UUID.fromString(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Address add(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Input input) {
        UUID id = UUID.randomUUID();
        db.update("""
            insert into address (id, account_id, label, street, city, postal_code)
            values (?, ?, ?, ?, ?, ?)
            """, id, UUID.fromString(jwt.getSubject()), input.label(), input.street(), input.city(), input.postalCode());
        return new Address(id, input.label(), input.street(), input.city(), input.postalCode());
    }

    @PatchMapping("/{id}")
    Address edit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody Input input) {
        requireFound(db.update("""
            update address set label=?, street=?, city=?, postal_code=?
            where id=? and account_id=?
            """, input.label(), input.street(), input.city(), input.postalCode(), id, UUID.fromString(jwt.getSubject())));
        return new Address(id, input.label(), input.street(), input.city(), input.postalCode());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        requireFound(db.update("delete from address where id=? and account_id=?", id, UUID.fromString(jwt.getSubject())));
    }

    private void requireFound(int count) {
        if (count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
