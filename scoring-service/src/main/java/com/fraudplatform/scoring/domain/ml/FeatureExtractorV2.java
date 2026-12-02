package com.fraudplatform.scoring.domain.ml;

import com.fraudplatform.scoring.domain.AccountActivity;
import com.fraudplatform.scoring.domain.Transaction;
import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a transaction and account activity into the 12-feature v2 vector.
 *
 * <p>Mirrors {@code extract()} in {@code ml/train_v2.py} byte-for-byte; {@code ModelV2ParityTest}
 * enforces parity to prevent training/serving skew.
 */
public class FeatureExtractorV2 {

    public static final List<String> FEATURE_NAMES = List.of(
            "log_amount_usd",
            "hour_sin",
            "hour_cos",
            "high_risk_mcc",
            "card_not_present",
            "log_tx_count_1h",
            "log_tx_count_24h",
            "country_changed",
            "log_small_tx_5m",
            "log_structuring_24h",
            "threshold_proximity",
            "velocity_ratio_1h_24h");

    private final Map<String, BigDecimal> usdRates;
    private final Set<String> highRiskMccs;
    private final double reportingThresholdUsd;

    public FeatureExtractorV2(Map<String, BigDecimal> usdRates, Set<String> highRiskMccs, double reportingThresholdUsd) {
        this.usdRates = Map.copyOf(usdRates);
        this.highRiskMccs = Set.copyOf(highRiskMccs);
        this.reportingThresholdUsd = reportingThresholdUsd;
    }

    public double[] extract(Transaction tx, AccountActivity activity) {
        double amountUsd = tx.amount().multiply(usdRates.getOrDefault(tx.currency(), BigDecimal.ONE)).doubleValue();
        ZonedDateTime utc = tx.occurredAt().atZone(ZoneOffset.UTC);
        double hour = utc.getHour() + utc.getMinute() / 60.0 + utc.getSecond() / 3600.0;
        double angle = 2 * Math.PI * hour / 24.0;
        boolean countryChanged = activity.previousCountry() != null && !activity.previousCountry().equals(tx.country());

        double ratio = amountUsd / reportingThresholdUsd;
        double thresholdProximity = ratio < 1.05
                ? Math.max(0.0, 1.0 - Math.abs(0.92 - Math.min(ratio, 1.25)) / 0.25)
                : 0.0;
        double velocityRatio = Math.min(1.0, (double) activity.txCountLast1h() / Math.max(1.0, activity.txCountLast24h()));

        return new double[] {
            Math.log1p(amountUsd),
            Math.sin(angle),
            Math.cos(angle),
            flag(highRiskMccs.contains(tx.merchantCategoryCode())),
            flag("CARD_NOT_PRESENT".equals(tx.channel())),
            Math.log1p(activity.txCountLast1h()),
            Math.log1p(activity.txCountLast24h()),
            flag(countryChanged),
            Math.log1p(activity.smallTxCountLast5m()),
            Math.log1p(activity.structuringTxCountLast24h()),
            thresholdProximity,
            velocityRatio,
        };
    }

    private static double flag(boolean value) {
        return value ? 1.0 : 0.0;
    }
}
