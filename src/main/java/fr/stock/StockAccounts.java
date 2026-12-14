package fr.stock;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@DependsOnDatabaseInitialization
class StockAccounts implements UserDetailsService {
    static final String USERNAME_PATTERN = "[A-Za-z0-9][A-Za-z0-9_.-]{0,63}";

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final String adminName;
    private final String adminPasswordHash;

    StockAccounts(JdbcClient jdbc, PasswordEncoder encoder,
                  @Value("${app.admin.username}") String username,
                  @Value("${app.admin.password}") String configuredPassword) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        if (!username.matches(USERNAME_PATTERN)) {
            throw new IllegalArgumentException("STOCK_ADMIN_USERNAME doit contenir de 1 à 64 caractères autorisés.");
        }
        this.adminName = normalize(username);
        if (jdbc.sql("SELECT 1 FROM stock_account WHERE username = :name")
                .param("name", adminName).query(Integer.class).optional().isPresent()) {
            throw new IllegalStateException("STOCK_ADMIN_USERNAME correspond déjà à un compte inscrit.");
        }

        String password = configuredPassword;
        if (password.isEmpty()) {
            password = UUID.randomUUID().toString();
            LoggerFactory.getLogger(StockAccounts.class)
                    .warn("Mot de passe local temporaire pour {} : {}", adminName, password);
        } else if (!validPassword(password)) {
            throw new IllegalArgumentException("STOCK_ADMIN_PASSWORD doit contenir au moins 12 caractères et au plus 72 octets UTF-8.");
        }
        adminPasswordHash = encoder.encode(password);
    }

    @Override
    public StockUser loadUserByUsername(String username) {
        String normalized = normalize(username);
        if (normalized.equals(adminName)) {
            return new StockUser(StockUser.LEGACY_OWNER, adminName, adminPasswordHash);
        }
        return jdbc.sql("SELECT id, username, password_hash FROM stock_account WHERE username = :name")
                .param("name", normalized)
                .query((row, number) -> new StockUser(row.getObject("id", UUID.class),
                        row.getString("username"), row.getString("password_hash")))
                .optional().orElseThrow(() -> new UsernameNotFoundException("Compte introuvable."));
    }

    void register(String username, String password) {
        String normalized = normalize(username);
        if (normalized.equals(adminName)) {
            throw new DuplicateKeyException("Identifiant indisponible.");
        }
        jdbc.sql("INSERT INTO stock_account (id, username, password_hash) VALUES (:id, :name, :hash)")
                .param("id", UUID.randomUUID()).param("name", normalized).param("hash", encoder.encode(password)).update();
    }

    static boolean validPassword(String password) {
        return password != null && !password.isBlank() && password.length() >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static String normalize(String username) {
        return username.toLowerCase(Locale.ROOT);
    }
}
