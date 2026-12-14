package fr.stock;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@DependsOnDatabaseInitialization
class StockAccounts implements UserDetailsService {
    private static final String USERNAME_PATTERN = "[A-Za-z0-9][A-Za-z0-9_.-]{0,63}";

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final Validator validator;
    private final String adminName;
    private final String adminPasswordHash;

    StockAccounts(JdbcClient jdbc, PasswordEncoder encoder, Validator validator,
                  @Value("${app.admin.username}") String username,
                  @Value("${app.admin.password}") String configuredPassword) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.validator = validator;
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
            throw new IllegalArgumentException("STOCK_ADMIN_PASSWORD doit contenir au moins 8 caractères et au plus 72 octets UTF-8.");
        }
        adminPasswordHash = encoder.encode(password);
    }

    @Override
    public StockUser loadUserByUsername(String login) {
        String normalized = normalize(login.strip());
        if (normalized.equals(adminName)) {
            return new StockUser(StockUser.LEGACY_OWNER, adminName, adminPasswordHash);
        }
        String lookup = normalized.contains("@") ? "email = :login" : "username = :login AND email IS NULL";
        return jdbc.sql("SELECT id, password_hash FROM stock_account WHERE " + lookup)
                .param("login", normalized)
                .query((row, number) -> {
                    UUID id = row.getObject("id", UUID.class);
                    String passwordHash = id.equals(StockUser.LEGACY_OWNER) ? adminPasswordHash : row.getString("password_hash");
                    return new StockUser(id, normalized, passwordHash);
                })
                .optional().orElseThrow(() -> new UsernameNotFoundException("Compte introuvable."));
    }

    void register(String email, String password) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO stock_account (id, username, email, password_hash)
                VALUES (:id, :name, :email, :hash)
                """).param("id", id).param("name", ":" + id).param("email", normalize(email))
                .param("hash", encoder.encode(password)).update();
    }

    Optional<String> email(UUID ownerId) {
        return jdbc.sql("SELECT email FROM stock_account WHERE id = :id AND email IS NOT NULL")
                .param("id", ownerId).query(String.class).optional();
    }

    void addEmail(UUID ownerId, String email) {
        jdbc.sql("UPDATE stock_account SET email = :email WHERE id = :id AND email IS NULL")
                .param("id", ownerId).param("email", normalize(email)).update();
    }

    boolean matchesPassword(UUID ownerId, String password) {
        if (!validPassword(password)) {
            return false;
        }
        if (ownerId.equals(StockUser.LEGACY_OWNER)) {
            return encoder.matches(password, adminPasswordHash);
        }
        return jdbc.sql("SELECT password_hash FROM stock_account WHERE id = :id")
                .param("id", ownerId).query(String.class).optional().filter(hash -> encoder.matches(password, hash)).isPresent();
    }

    boolean validEmail(String email) {
        return validator.validate(new EmailAddress(normalize(email))).isEmpty();
    }

    static boolean validPassword(String password) {
        return password != null && !password.isBlank() && password.length() >= 8
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    private record EmailAddress(@NotBlank @Size(max = 254) @Email String value) {}
}
