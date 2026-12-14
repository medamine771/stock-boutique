package fr.stock;

import static fr.stock.StockModels.*;
import static fr.stock.StockUser.LEGACY_OWNER;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "app.demo", havingValue = "true")
class DemoData implements ApplicationRunner {
    private final Inventory inventory;

    DemoData(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (inventory.summary(LEGACY_OWNER).products() > 0) {
            return;
        }

        add("PAP-005", "Bloc-notes quadrillé", "Papeterie", 5, 32);
        add("MAI-003", "Bougie fleur d’oranger", "Maison", 6, 4);
        add("PAP-002", "Carnet kraft A5", "Papeterie", 8, 24);
        add("MAI-002", "Gourde inox 500 ml", "Maison", 5, 0);
        add("MAI-001", "Mug en grès sable", "Maison", 8, 6);
        add("ACC-001", "Sac coton écru", "Accessoires", 10, 41);
    }

    private void add(String sku, String name, String category, int threshold, int quantity) {
        Product product = inventory.create(LEGACY_OWNER, new ProductInput(sku, name, category, threshold));
        if (quantity > 0) {
            inventory.move(LEGACY_OWNER, product.id(), new MovementInput(Direction.IN, quantity, "Stock de démonstration"));
        }
    }
}
