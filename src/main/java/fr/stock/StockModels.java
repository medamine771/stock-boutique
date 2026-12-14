package fr.stock;

import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

final class StockModels {
    private StockModels() {}

    enum Direction { IN, OUT }
    enum StockStatus { ALL, LOW, OUT }

    record ProductInput(
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9_-]{0,31}",
                    message = "Utilisez 1 à 32 lettres, chiffres, tirets ou underscores.") String sku,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 60) String category,
            @NotNull @Min(0) @Max(1_000_000) Integer alertThreshold) {}

    record MovementInput(
            @NotNull Direction direction,
            @NotNull @Min(1) @Max(1_000_000) Integer quantity,
            @Size(max = 180) String note) {}

    record Product(long id, String sku, String name, String category, int stock, int alertThreshold) {}

    record Movement(long id, long productId, String sku, String productName, Direction direction,
                    int quantity, int resultingStock, String note, OffsetDateTime createdAt) {}

    record Summary(long products, long units, long low, long out) {}

    record ResultPage<T>(List<T> items, int page, int size, boolean hasNext) {
        static <T> ResultPage<T> from(List<T> items, int page, int size) {
            boolean hasNext = items.size() > size;
            return new ResultPage<>(List.copyOf(hasNext ? items.subList(0, size) : items), page, size, hasNext);
        }
    }
}
