package fr.stock;

import static fr.stock.StockModels.*;
import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class InventoryController {
    private final Inventory inventory;

    InventoryController(Inventory inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/summary")
    Summary summary() {
        return inventory.summary();
    }

    @GetMapping("/products")
    ResultPage<Product> products(@RequestParam(defaultValue = "") @Size(max = 100) String q,
                                 @RequestParam(defaultValue = "ALL") StockStatus status,
                                 @RequestParam(defaultValue = "0") @Min(0) int page,
                                 @RequestParam(defaultValue = "12") @Min(1) @Max(100) int size) {
        return inventory.products(q, status, page, size);
    }

    @GetMapping("/products/{id}")
    Product product(@PathVariable long id) {
        return inventory.product(id);
    }

    @PostMapping(value = "/products", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Product create(@RequestBody @Valid ProductInput input) {
        return inventory.create(input);
    }

    @PutMapping(value = "/products/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    Product edit(@PathVariable long id, @RequestBody @Valid ProductInput input) {
        return inventory.edit(id, input);
    }

    @PostMapping(value = "/products/{id}/movements", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(CREATED)
    Movement move(@PathVariable long id, @RequestBody @Valid MovementInput input) {
        return inventory.move(id, input);
    }

    @GetMapping("/movements")
    ResultPage<Movement> movements(@RequestParam(required = false) @Min(1) Long productId,
                                   @RequestParam(defaultValue = "0") @Min(0) int page,
                                   @RequestParam(defaultValue = "12") @Min(1) @Max(100) int size) {
        return inventory.movements(productId, page, size);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail stockError(ResponseStatusException exception) {
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ProblemDetail duplicateSku() {
        return ProblemDetail.forStatusAndDetail(CONFLICT, "Cette référence existe déjà.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidInput(MethodArgumentNotValidException exception) {
        var field = exception.getBindingResult().getFieldError();
        String message = field != null && field.getField().equals("sku")
                ? "La référence doit contenir 1 à 32 caractères parmi les lettres, chiffres, tirets et underscores."
                : "Vérifiez les champs obligatoires et les limites de quantité ou de longueur.";
        return ProblemDetail.forStatusAndDetail(BAD_REQUEST, message);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HandlerMethodValidationException.class,
            MethodArgumentTypeMismatchException.class})
    ProblemDetail badRequest() {
        return ProblemDetail.forStatusAndDetail(BAD_REQUEST, "Les données envoyées sont invalides.");
    }
}
