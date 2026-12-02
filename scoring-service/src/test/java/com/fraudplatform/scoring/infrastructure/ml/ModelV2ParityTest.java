package com.fraudplatform.scoring.infrastructure.ml;

import static com.fraudplatform.scoring.domain.TransactionBuilder.aTransaction;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fraudplatform.scoring.domain.AccountActivity;
import com.fraudplatform.scoring.domain.Transaction;
import com.fraudplatform.scoring.domain.ml.FeatureExtractorV2;
import com.fraudplatform.scoring.domain.ml.GradientBoostedEnsembleModel;
import com.fraudplatform.scoring.domain.ml.MlPrediction;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Guards against training/serving skew for the v2 GBDT + LR ensemble model ({@code ml/train_v2.py}).
 */
class ModelV2ParityTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final Instant MIDNIGHT = Instant.parse("2026-10-09T00:00:00Z");

    private static final ModelV2Loader.LoadedEnsemble LOADED =
            new ModelV2Loader(MAPPER).load(new ClassPathResource("ml/model-v2.json"));
    private static final FeatureExtractorV2 EXTRACTOR =
            new FeatureExtractorV2(Map.of(), Set.of("7995"), LOADED.reportingThresholdUsd());

    static Stream<JsonNode> referenceCases() {
        JsonNode root = MAPPER.readTree(read());
        return root.get("referenceCases").valueStream();
    }

    @ParameterizedTest(name = "[{index}] amount={0}")
    @MethodSource("referenceCases")
    @DisplayName("Java v2 features, ensemble probability, and top contributions match Python ml/train_v2.py")
    void javaMatchesPythonV2(JsonNode ref) {
        Transaction tx = aTransaction()
                .amount(ref.get("amountUsd").asString())
                .currency("USD")
                .mcc(ref.get("highRiskMcc").asBoolean() ? "7995" : "5411")
                .channel(ref.get("cardNotPresent").asBoolean() ? "CARD_NOT_PRESENT" : "CARD_PRESENT")
                .country("US")
                .occurredAt(MIDNIGHT.plus(Duration.ofSeconds(Math.round(ref.get("hourUtc").asDouble() * 3600))))
                .build();
        AccountActivity activity = new AccountActivity(
                1,
                ref.get("txCount1h").asInt(),
                ref.get("txCount24h").asInt(),
                ref.get("smallTx5m").asInt(),
                ref.get("countryChanged").asBoolean() ? "GB" : null,
                ref.get("countryChanged").asBoolean() ? MIDNIGHT : null,
                false,
                ref.get("structuring24h").asInt());

        double[] features = EXTRACTOR.extract(tx, activity);
        GradientBoostedEnsembleModel model = LOADED.model();

        for (int i = 0; i < features.length; i++) {
            assertThat(features[i]).as(FeatureExtractorV2.FEATURE_NAMES.get(i))
                    .isCloseTo(ref.get("expectedFeatures").get(i).asDouble(), within(1e-9));
        }
        MlPrediction prediction = model.score(features);
        assertThat(prediction.probability()).isCloseTo(ref.get("expectedProbability").asDouble(), within(1e-6));
        assertThat(prediction.topContributions()).isNotEmpty();
        JsonNode expectedTop = ref.get("expectedTopContributions").get(0);
        assertThat(prediction.topContributions().get(0).feature()).isEqualTo(expectedTop.get("feature").asString());
        assertThat(prediction.topContributions().get(0).contribution())
                .isCloseTo(expectedTop.get("contribution").asDouble(), within(1e-4));
    }

    @Test
    @DisplayName("v2 ensemble metadata and quality metrics meet thresholds")
    void modelMetadataAndMetrics() {
        assertThat(LOADED.model().featureNames()).isEqualTo(FeatureExtractorV2.FEATURE_NAMES);
        assertThat(LOADED.model().version()).isEqualTo("ensemble-v2");
        assertThat(LOADED.auc()).isGreaterThan(0.90);
        assertThat(LOADED.prAuc()).isGreaterThan(0.80);
    }

    private static String read() {
        try (var in = new ClassPathResource("ml/model-v2.json").getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
