package com.fraudplatform.scoring.infrastructure.ml;

import com.fraudplatform.scoring.domain.ml.GradientBoostedEnsembleModel;
import com.fraudplatform.scoring.domain.ml.GradientBoostedEnsembleModel.DecisionTree;
import com.fraudplatform.scoring.domain.ml.GradientBoostedEnsembleModel.TreeNode;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.io.Resource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the v2 GBDT + LR ensemble JSON artifact written by {@code ml/train_v2.py}. */
public class ModelV2Loader {

    public record LoadedEnsemble(GradientBoostedEnsembleModel model, double auc, double prAuc, double reportingThresholdUsd) {}

    private final JsonMapper mapper;

    public ModelV2Loader(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public LoadedEnsemble load(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            JsonNode root = mapper.readTree(in);
            JsonNode lr = root.required("logisticRegression");
            JsonNode gbdt = root.required("gbdt");

            List<String> features = mapper.convertValue(
                    root.required("features"),
                    mapper.getTypeFactory().constructCollectionType(List.class, String.class));

            List<DecisionTree> trees = new ArrayList<>();
            for (JsonNode treeNode : gbdt.required("trees")) {
                List<TreeNode> nodes = new ArrayList<>();
                for (JsonNode n : treeNode.required("nodes")) {
                    nodes.add(new TreeNode(
                            n.required("feature").asInt(),
                            n.required("threshold").asDouble(),
                            n.required("left").asInt(),
                            n.required("right").asInt(),
                            n.required("value").asDouble()));
                }
                trees.add(new DecisionTree(nodes));
            }

            GradientBoostedEnsembleModel model = new GradientBoostedEnsembleModel(
                    root.required("modelVersion").asString(),
                    features,
                    root.required("blendAlpha").asDouble(),
                    doubles(lr.required("means")),
                    doubles(lr.required("stds")),
                    doubles(lr.required("weights")),
                    lr.required("intercept").asDouble(),
                    gbdt.required("initMargin").asDouble(),
                    gbdt.required("learningRate").asDouble(),
                    trees);

            JsonNode metrics = root.path("metrics");
            return new LoadedEnsemble(
                    model,
                    metrics.path("auc").asDouble(Double.NaN),
                    metrics.path("pr_auc").asDouble(Double.NaN),
                    root.path("reportingThresholdUsd").asDouble(10_000.0));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load v2 ML ensemble from " + resource, e);
        }
    }

    private static double[] doubles(JsonNode array) {
        double[] values = new double[array.size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = array.get(i).asDouble();
        }
        return values;
    }
}
