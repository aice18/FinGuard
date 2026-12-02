package com.fraudplatform.scoring.domain.rules;

import com.fraudplatform.scoring.domain.AccountActivity;
import com.fraudplatform.scoring.domain.FraudRule;
import com.fraudplatform.scoring.domain.RuleHit;
import com.fraudplatform.scoring.domain.Transaction;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/**
 * Detects AML structuring (smurfing): repeated transactions clustered just below the statutory
 * reporting threshold within a 24-hour window.
 */
public class StructuringRule implements FraudRule {

    static final int WEIGHT = 35;

    private final BigDecimal reportingThresholdUsd;
    private final BigDecimal lowerRatio;
    private final int minCount;
    private final Map<String, BigDecimal> usdRates;

    public StructuringRule(
            BigDecimal reportingThresholdUsd,
            BigDecimal lowerRatio,
            int minCount,
            Map<String, BigDecimal> usdRates) {
        this.reportingThresholdUsd = reportingThresholdUsd;
        this.lowerRatio = lowerRatio;
        this.minCount = minCount;
        this.usdRates = Map.copyOf(usdRates);
    }

    @Override
    public String code() {
        return "STRUCTURING";
    }

    @Override
    public Optional<RuleHit> evaluate(Transaction tx, AccountActivity activity) {
        BigDecimal usd = tx.amount().multiply(usdRates.getOrDefault(tx.currency(), BigDecimal.ONE));
        BigDecimal lowerBound = reportingThresholdUsd.multiply(lowerRatio);
        boolean inBand = usd.compareTo(lowerBound) >= 0 && usd.compareTo(reportingThresholdUsd) < 0;
        if (!inBand || activity.structuringTxCountLast24h() < minCount) {
            return Optional.empty();
        }
        return Optional.of(new RuleHit(
                code(),
                WEIGHT,
                "%d near-threshold transactions in 24h (%.2f USD vs %s USD limit)".formatted(
                        activity.structuringTxCountLast24h(), usd.doubleValue(), reportingThresholdUsd.toPlainString())));
    }
}
