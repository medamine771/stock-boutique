package fr.stock;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

final class StockUser extends User {
    private static final long serialVersionUID = 1L;
    static final UUID LEGACY_OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final UUID ownerId;

    StockUser(UUID ownerId, String username, String passwordHash) {
        super(username, passwordHash, List.of(new SimpleGrantedAuthority("ROLE_OWNER")));
        this.ownerId = ownerId;
    }

    UUID ownerId() {
        return ownerId;
    }
}
