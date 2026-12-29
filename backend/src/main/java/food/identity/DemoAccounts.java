package food.identity;
import java.util.*;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.beans.factory.annotation.Value;

@Configuration
@org.springframework.context.annotation.Profile("local")
class DemoAccounts {
    @Bean ApplicationRunner seed(Accounts accounts, BCryptPasswordEncoder passwords,
            @Value("${DEMO_PASSWORD:}") String password) {
        return args -> {
            if (password.isEmpty()) return;
            if (password.length()<12 || password.getBytes().length>72)
                throw new IllegalArgumentException("Use a 12–72 byte demo password");
            for (String role : List.of("ADMIN","RESTAURANT_OWNER","DELIVERY_PARTNER","CUSTOMER")) {
                String email = role.toLowerCase(Locale.ROOT)+"@foodio.test";
                if (accounts.findByEmail(email).isPresent()) continue;
                var a = new Account();
                a.name = role.replace('_',' ');
                a.email=email;
                a.passwordHash=passwords.encode(password);
                a.role=role;
                accounts.save(a);
            }
        };
    }
}
