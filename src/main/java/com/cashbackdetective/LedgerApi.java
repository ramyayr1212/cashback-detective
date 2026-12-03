package com.cashbackdetective;

import static com.cashbackdetective.LedgerModels.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
class LedgerApi {
    private final LedgerRepository ledger;
    private final StatementService statements;

    private final org.springframework.security.authentication.AuthenticationManager authentication;

    LedgerApi(LedgerRepository ledger, StatementService statements,
              org.springframework.security.authentication.AuthenticationManager authentication) {
        this.ledger = ledger;
        this.statements = statements;
        this.authentication = authentication;
    }

    record NewCard(@NotBlank @Pattern(regexp = "FLIPKART_AXIS|SYNTHETIC") String productKey,
                   @NotBlank @Size(max = 80) String nickname,
                   @Pattern(regexp = "[0-9]{4}") String lastFour) {}

    record RowInput(@NotBlank @Size(max = 10) String postedOn, @Size(max = 10) String purchaseOn,
                    @NotBlank @Size(max = 200) String description,
                    @NotBlank @Size(max = 21) String signedAmount,
                    @NotBlank @Size(max = 20) String kind, @Size(max = 80) String issuerReference) {
        Entry normalized() {
            try {
                return StatementParser.normalize(postedOn, purchaseOn, description, signedAmount, kind, issuerReference);
            } catch (IllegalArgumentException | DateTimeParseException error) {
                throw ApiError.invalid("INVALID_TRANSACTION");
            }
        }
    }

    record Reauthentication(@NotBlank @Size(max = 72) String password) {}
    record Review(@NotNull @Min(0) Integer revision, @Valid RowInput entry, boolean exclude) {}
    record Confirm(@NotNull @Min(0) Integer revision, boolean coverageComplete,
                   @Size(max = 1000) List<@NotNull UUID> distinctRows) {}
    record Correction(@NotNull @Min(1) Integer revision, @NotNull @Valid RowInput entry,
                      @NotBlank @Size(max = 200) String reason) {}

    @GetMapping("/cards")
    Page<Card> cards(Authentication user, @RequestParam(required = false) UUID cursor,
                     @RequestParam(defaultValue = "25") int size) {
        size(size);
        return page(ledger.cards(owner(user), cursor, size + 1), size, Card::id);
    }

    @PostMapping("/cards")
    ResponseEntity<Card> card(Authentication user, @RequestBody @Valid NewCard input) {
        var nickname = StatementParser.mask(input.nickname());
        if (nickname.isEmpty()) {
            throw ApiError.invalid("INVALID_NICKNAME");
        }
        var card = ledger.createCard(owner(user), input.productKey(), nickname, input.lastFour());
        return ResponseEntity.created(URI.create("/api/v1/cards/" + card.id())).body(card);
    }

    @GetMapping("/cards/{card}")
    Card card(Authentication user, @PathVariable UUID card) {
        return ledger.card(owner(user), card);
    }

    @PostMapping(value = "/cards/{card}/statements", consumes = "multipart/form-data")
    ResponseEntity<Statement> upload(Authentication user, @PathVariable UUID card,
            @RequestPart MultipartFile file, @RequestParam(required = false) LocalDate startDate,
            @RequestParam(required = false) LocalDate endDateExclusive) {
        var result = statements.upload(owner(user), card, file, startDate, endDateExclusive);
        return result.created()
                ? ResponseEntity.accepted().location(URI.create("/api/v1/statements/" + result.statement().id())).body(result.statement())
                : ResponseEntity.ok(result.statement());
    }

    @GetMapping("/cards/{card}/statements")
    Page<Statement> statements(Authentication user, @PathVariable UUID card,
            @RequestParam(required = false) UUID cursor, @RequestParam(defaultValue = "25") int size) {
        size(size);
        var owner = owner(user);
        ledger.requireCard(owner, card, false);
        return page(ledger.statements(owner, card, cursor, size + 1), size, Statement::id);
    }

    @GetMapping("/statements/{id}")
    Statement statement(Authentication user, @PathVariable UUID id) {
        return ledger.statement(owner(user), id, false);
    }

    @GetMapping("/statements/{id}/rows")
    Page<ReviewRow> rows(Authentication user, @PathVariable UUID id,
            @RequestParam(required = false) UUID cursor, @RequestParam(defaultValue = "25") int size) {
        size(size);
        var owner = owner(user);
        ledger.statement(owner, id, false);
        return page(ledger.rows(owner, id, cursor, size + 1), size, ReviewRow::id);
    }

    @PatchMapping("/statements/{id}/rows/{row}")
    Statement review(Authentication user, @PathVariable UUID id, @PathVariable UUID row,
            @RequestBody @Valid Review review) {
        if (review.exclude() == (review.entry() != null)) {
            throw ApiError.invalid("REVIEW_ACTION_REQUIRED");
        }
        return statements.review(owner(user), id, row, review.revision(),
                review.entry() == null ? null : review.entry().normalized(), review.exclude());
    }

    @PostMapping("/statements/{id}/confirm")
    Statement confirm(Authentication user, @PathVariable UUID id, @RequestBody @Valid Confirm confirm) {
        return statements.confirm(owner(user), id, confirm.revision(), confirm.coverageComplete(),
                confirm.distinctRows() == null ? List.of() : List.copyOf(confirm.distinctRows()));
    }

    @DeleteMapping("/statements/{id}")
    ResponseEntity<Void> discard(Authentication user, @PathVariable UUID id,
            @RequestBody(required = false) @Valid Reauthentication credentials) {
        statements.discard(owner(user), id, () -> reauthenticate(user, credentials));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/cards/{card}")
    ResponseEntity<Void> deleteCard(Authentication user, @PathVariable UUID card,
                                    @RequestBody @Valid Reauthentication credentials) {
        statements.deleteCard(owner(user), card, () -> reauthenticate(user, credentials));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/cards/{card}/transactions")
    Page<Transaction> transactions(Authentication user, @PathVariable UUID card,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID cursor, @RequestParam(defaultValue = "25") int size) {
        size(size);
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiError.invalid("INVALID_PERIOD");
        }
        var owner = owner(user);
        ledger.requireCard(owner, card, false);
        return page(ledger.transactions(owner, card, cursor, from, to, size + 1), size, Transaction::id);
    }

    @PatchMapping("/transactions/{id}")
    Transaction correction(Authentication user, @PathVariable UUID id, @RequestBody @Valid Correction correction) {
        return statements.amend(owner(user), id, correction.revision(), correction.entry().normalized(), StatementParser.mask(correction.reason()));
    }

    private void reauthenticate(Authentication user, Reauthentication credentials) {
        if (credentials == null || credentials.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new ApiError(org.springframework.http.HttpStatus.FORBIDDEN, "REAUTHENTICATION_REQUIRED");
        }
        try {
            authentication.authenticate(org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                    .unauthenticated(user.getName(), credentials.password()));
        } catch (org.springframework.security.core.AuthenticationException error) {
            throw new ApiError(org.springframework.http.HttpStatus.FORBIDDEN, "REAUTHENTICATION_REQUIRED");
        }
    }

    private UUID owner(Authentication user) { return ledger.owner(user.getName()); }

    private static void size(int size) {
        if (size < 1 || size > 100) {
            throw ApiError.invalid("INVALID_PAGE_SIZE");
        }
    }

    private static <T> Page<T> page(List<T> items, int size, Function<T, UUID> id) {
        return items.size() > size
                ? new Page<>(items.subList(0, size), id.apply(items.get(size - 1)).toString())
                : new Page<>(items, null);
    }
}
