package com.fraudplatform.scoring.infrastructure.ml;

import com.fraudplatform.scoring.application.MlScorer;
import com.fraudplatform.scoring.domain.AccountActivity;
import com.fraudplatform.scoring.domain.Transaction;
import com.fraudplatform.scoring.domain.ml.FeatureExtractorV2;
import com.fraudplatform.scoring.domain.ml.GradientBoostedEnsembleModel;
import com.fraudplatform.scoring.domain.ml.MlPrediction;
import java.util.Optional;

/** In-process GBDT + LR ensemble scorer returning probability and top local feature contributions. */
public class EnsembleMlScorer implements MlScorer {

    private final FeatureExtractorV2 extractor;
    private final GradientBoostedEnsembleModel model;

    public EnsembleMlScorer(FeatureExtractorV2 extractor, GradientBoostedEnsembleModel model) {
        this.extractor = extractor;
        this.model = model;
    }

    @Override
    public Optional<MlPrediction> score(Transaction transaction, AccountActivity activity) {
        return Optional.of(model.score(extractor.extract(transaction, activity)));
    }
}
