package fr.stock;

import static fr.stock.StockModels.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=${STOCK_TEST_DB_URL:jdbc:h2:mem:inventory;MODE=PostgreSQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${STOCK_TEST_DB_USER:sa}",
        "spring.datasource.password=${STOCK_TEST_DB_PASSWORD:}",
        "app.demo=false"
})
@AutoConfigureMockMvc
class InventoryIntegrationTest {
    @Autowired
    Inventory inventory;

    @Autowired
    MockMvc mvc;

    @LocalServerPort
    int port;

    @Test
    void simultaneousSalesCannotOversell() throws Exception {
        var product = createProduct();
        inventory.move(product.id(), new MovementInput(Direction.IN, 10, ""));
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var sale = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port +
                        "/api/products/" + product.id() + "/movements"))
                .timeout(Duration.ofSeconds(30)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"direction\":\"OUT\",\"quantity\":1}")).build();

        var requests = new ArrayList<CompletableFuture<HttpResponse<Void>>>();
        for (int index = 0; index < 30; index++) {
            requests.add(client.sendAsync(sale, HttpResponse.BodyHandlers.discarding()));
        }
        CompletableFuture.allOf(requests.toArray(CompletableFuture[]::new)).get(35, TimeUnit.SECONDS);
        var statuses = requests.stream().map(CompletableFuture::join).map(HttpResponse::statusCode).toList();
        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses.stream().filter(status -> status == 201)).hasSize(10);
        assertThat(statuses.stream().filter(status -> status == 409)).hasSize(20);
        assertThat(inventory.product(product.id()).stock()).isZero();
        var movements = inventory.movements(product.id(), 0, 30).items();
        assertThat(movements.stream().filter(item -> item.direction() == Direction.OUT)
                .map(Movement::resultingStock)).containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertThat(movements).hasSize(11);
    }

    @Test
    void stockChangeRollsBackWhenHistoryCannotBeStored() {
        var product = createProduct();
        assertThatThrownBy(() -> inventory.move(product.id(), new MovementInput(Direction.IN, 4, "x".repeat(181))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(inventory.product(product.id()).stock()).isZero();
        assertThat(inventory.movements(product.id(), 0, 12).items()).isEmpty();
    }

    @Test
    void validatesRequestsAndRejectsDuplicateReferences() throws Exception {
        String sku = sku();
        String body = productJson(sku, "Tasse");
        mvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.stock").value(0));
        mvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(productJson(sku.toLowerCase(), "Autre")))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(productJson(sku(), "")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/products").param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/products/0")).andExpect(status().isNotFound());
        mvc.perform(post("/api/products/0/movements").contentType(APPLICATION_JSON)
                .content("{\"direction\":\"OUT\",\"quantity\":0}")).andExpect(status().isBadRequest());
    }

    @Test
    void handlesLiteralSearchPaginationAndStockStatus() throws Exception {
        String key = sku();
        Product low = inventory.create(new ProductInput(sku(), key + "% A", "Maison", 2));
        Product out = inventory.create(new ProductInput(sku(), key + "% B", "Maison", 2));
        inventory.create(new ProductInput(sku(), key + " C", "Maison", 2));
        inventory.move(low.id(), new MovementInput(Direction.IN, 2, null));
        inventory.edit(low.id(), new ProductInput(low.sku(), low.name(), "Cuisine", 2));
        assertThat(inventory.product(low.id()).stock()).isEqualTo(2);

        mvc.perform(get("/api/products").param("q", key + "%").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.items[0].id").value(out.id()));
        mvc.perform(get("/api/products").param("q", key + "%").param("status", "LOW"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(low.id()));
        mvc.perform(get("/api/products").param("q", key + "%").param("status", "OUT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(out.id()));
    }

    private Product createProduct() {
        return inventory.create(new ProductInput(sku(), "Tasse", "Maison", 2));
    }

    private String sku() {
        return UUID.randomUUID().toString().substring(0, 12);
    }

    private String productJson(String sku, String name) {
        return """
                {"sku":"%s","name":"%s","category":"Maison","alertThreshold":2}
                """.formatted(sku, name);
    }
}
