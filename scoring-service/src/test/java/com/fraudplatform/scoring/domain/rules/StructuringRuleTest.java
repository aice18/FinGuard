package com.fraudplatform.scoring.domain.rules;

import static com.fraudplatform.scoring.domain.TransactionBuilder.aTransaction;
import static org.assertj.core.api.Assertions.assertThat;

import com.fraudplatform.scoring.domain.AccountActivity;
import com.fraudplatform.scoring.domain.RuleHit;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StructuringRuleTest {

    private final StructuringRule rule = new StructuringRule(
            new BigDecimal("10000"),
            new BigDecimal("0.80"),
            3,
            Map.of("EUR", new BigDecimal("1.10")));

    @Test
    @DisplayName("Fires when transaction is just below reporting threshold and 24h count reaches limit")
    void firesOnRepeatedNearThresholdTransactions() {
        var tx = aTransaction().amount("9500.00").currency("USD").build();
        var activity = new AccountActivity(1, 3, 4, 0, "US", null, false, 3);

        Optional<RuleHit> hit = rule.evaluate(tx, activity);

        assertThat(hit).isPresent();
        assertThat(hit.get().code()).isEqualTo("STRUCTURING");
        assertThat(hit.get().weight()).isEqualTo(35);
    }

    @Test
    @DisplayName("Converts foreign currency to USD before checking structuring band")
    void convertsCurrencyBeforeCheckingBand() {
        // 8,000 EUR * 1.10 = 8,800 USD -> inside [8,000, 10,000)
        var tx = aTransaction().amount("8000.00").currency("EUR").build();
        var activity = new AccountActivity(1, 3, 3, 0, "US", null, false, 3);

        assertThat(rule.evaluate(tx, activity)).isPresent();
    }

    @Test
    @DisplayName("Does not fire when transaction equals or exceeds reporting threshold (HighAmountRule territory)")
    void ignoresTransactionsAtOrAboveThreshold() {
        var tx = aTransaction().amount("10000.00").currency("USD").build();
        var activity = new AccountActivity(1, 3, 4, 0, "US", null, false, 4);

        assertThat(rule.evaluate(tx, activity)).isEmpty();
    }

    @Test
    @DisplayName("Does not fire when transaction is below the lower ratio band")
    void ignoresAmountsBelowLowerRatio() {
        var tx = aTransaction().amount("7999.99").currency("USD").build();
        var activity = new AccountActivity(1, 3, 4, 0, "US", null, false, 4);

        assertThat(rule.evaluate(tx, activity)).isEmpty();
    }

    @Test
    @DisplayName("Does not fire when near-threshold count in 24h is below minCount")
    void ignoresSingleNearThresholdTransaction() {
        var tx = aTransaction().amount("9500.00").currency("USD").build();
        var activity = new AccountActivity(1, 2, 2, 0, "US", null, false, 2);

        assertThat(rule.evaluate(tx, activity)).isEmpty();
    }
}
