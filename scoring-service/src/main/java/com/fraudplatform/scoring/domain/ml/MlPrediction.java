package com.fraudplatform.scoring.domain.ml;

import java.util.List;

/** Model output: fraud probability in [0, 1], model version, and top local feature contributions. */
public record MlPrediction(double probability, String modelVersion, List<FeatureContribution> topContributions) {

    public MlPrediction(double probability, String modelVersion) {
        this(probability, modelVersion, List.of());
    }

    public MlPrediction {
        if (probability < 0 || probability > 1 || Double.isNaN(probability)) {
            throw new IllegalArgumentException("probability must be in [0, 1]: " + probability);
        }
        topContributions = topContributions == null ? List.of() : List.copyOf(topContributions);
    }
}
