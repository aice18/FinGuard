package com.fraudplatform.scoring.domain.ml;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Calibrated GBDT + L2 Logistic Regression ensemble with exact Saabas/path-attribution feature
 * contributions. Pure Java and thread-safe for concurrent virtual-thread inference.
 */
public final class GradientBoostedEnsembleModel {

    public record TreeNode(int feature, double threshold, int left, int right, double value) {}

    public record DecisionTree(List<TreeNode> nodes) {
        public DecisionTree {
            nodes = List.copyOf(nodes);
        }
    }

    private static final int TOP_CONTRIBUTIONS = 5;

    private final String version;
    private final List<String> featureNames;
    private final double blendAlpha;
    private final LogisticRegressionModel lr;
    private final double[] means;
    private final double[] stds;
    private final double[] weights;
    private final double initMargin;
    private final double treeLearningRate;
    private final List<DecisionTree> trees;

    public GradientBoostedEnsembleModel(
            String version,
            List<String> featureNames,
            double blendAlpha,
            double[] means,
            double[] stds,
            double[] weights,
            double intercept,
            double initMargin,
            double treeLearningRate,
            List<DecisionTree> trees) {
        this.version = version;
        this.featureNames = List.copyOf(featureNames);
        this.blendAlpha = blendAlpha;
        this.lr = new LogisticRegressionModel(version, featureNames, means, stds, weights, intercept);
        this.means = means.clone();
        this.stds = stds.clone();
        this.weights = weights.clone();
        this.initMargin = initMargin;
        this.treeLearningRate = treeLearningRate;
        this.trees = List.copyOf(trees);
    }

    public MlPrediction score(double[] features) {
        if (features.length != featureNames.size()) {
            throw new IllegalArgumentException("expected " + featureNames.size() + " features, got " + features.length);
        }
        double pLr = lr.predict(features);
        double rawTree = initMargin;
        double[] treeContrib = new double[features.length];

        for (DecisionTree tree : trees) {
            List<TreeNode> nodes = tree.nodes();
            int idx = 0;
            while (nodes.get(idx).left() != -1) {
                TreeNode node = nodes.get(idx);
                int f = node.feature();
                int next = features[f] <= node.threshold() ? node.left() : node.right();
                treeContrib[f] += treeLearningRate * (nodes.get(next).value() - node.value());
                idx = next;
            }
            rawTree += treeLearningRate * nodes.get(idx).value();
        }
        double pGbdt = LogisticRegressionModel.sigmoid(rawTree);
        double pFinal = blendAlpha * pLr + (1.0 - blendAlpha) * pGbdt;

        List<FeatureContribution> contributions = new ArrayList<>(features.length);
        for (int i = 0; i < features.length; i++) {
            double lrC = weights[i] * (features[i] - means[i]) / stds[i];
            double combined = blendAlpha * lrC + (1.0 - blendAlpha) * treeContrib[i];
            contributions.add(new FeatureContribution(featureNames.get(i), Math.round(combined * 1_000_000.0) / 1_000_000.0));
        }
        contributions.sort(Comparator.comparingDouble((FeatureContribution c) -> Math.abs(c.contribution())).reversed());
        return new MlPrediction(pFinal, version, contributions.subList(0, Math.min(TOP_CONTRIBUTIONS, contributions.size())));
    }

    public String version() {
        return version;
    }

    public List<String> featureNames() {
        return featureNames;
    }
}
