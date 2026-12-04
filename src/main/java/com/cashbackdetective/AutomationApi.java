package com.cashbackdetective;

import java.time.LocalTime;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cards/{card}/schedule")
class AutomationApi {
    private final LedgerRepository ledger;
    private final ReconciliationAutomation automation;

    AutomationApi(LedgerRepository ledger, ReconciliationAutomation automation) {
        this.ledger = ledger;
        this.automation = automation;
    }

    record Input(@NotNull Boolean enabled, @NotBlank @Size(max = 64) String zoneId,
                 @NotNull @Min(1) @Max(28) Integer monthlyDay,
                 @NotBlank @Pattern(regexp = "(?:[01][0-9]|2[0-3]):[0-5][0-9]") String localTime) {}

    @GetMapping
    ReconciliationAutomation.View schedule(Authentication user, @PathVariable UUID card) {
        return automation.view(target(user, card));
    }

    @PutMapping
    ReconciliationAutomation.View update(Authentication user, @PathVariable UUID card, @RequestBody @Valid Input input) {
        return automation.update(target(user, card),
                new MonthlySchedule(input.enabled(), input.zoneId(), input.monthlyDay(), LocalTime.parse(input.localTime())));
    }

    private AutomationRepository.Target target(Authentication user, UUID card) {
        return new AutomationRepository.Target(ledger.owner(user.getName()), card);
    }
}
