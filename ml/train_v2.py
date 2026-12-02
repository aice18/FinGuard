#!/usr/bin/env python3
"""
Train the v2 fraud & AML ensemble model served by scoring-service.

    python ml/train_v2.py   # writes scoring-service/src/main/resources/ml/model-v2.json

Architecture:
  1. 12-feature vector (aligned 1:1 with FeatureExtractorV2.java) covering amount, cyclical UTC
     hour, MCC risk, CNP channel, multi-window velocity, geo-change, card-testing probes,
     AML structuring counts, reporting-threshold proximity, and short-term velocity burst ratio.
  2. Calibrated Ensemble:
       - L2-regularised Logistic Regression (IRLS)
       - Gradient-Boosted Decision Trees (sklearn GradientBoostingClassifier, depth=3, 24 trees)
       p_ensemble = alpha * p_lr + (1 - alpha) * p_gbdt
  3. Exact Saabas / path-attribution feature contributions exported per reference case and
     reproduced identically in Java (`GradientBoostedEnsembleModel.java`).
"""
import json
import math
from pathlib import Path

import numpy as np
from sklearn.ensemble import GradientBoostingClassifier

SEED = 42
N_SAMPLES = 80_000
FRAUD_RATE = 0.06
L2 = 1e-3
MODEL_VERSION = "ensemble-v2"
BLEND_ALPHA = 0.35
REPORTING_THRESHOLD_USD = 10_000.0
OUT = Path(__file__).resolve().parent.parent / "scoring-service/src/main/resources/ml/model-v2.json"

FEATURES = [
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
    "velocity_ratio_1h_24h",
]


def extract(
    amount_usd: float,
    hour: float,
    high_risk_mcc: bool,
    cnp: bool,
    c1h: int,
    c24h: int,
    country_changed: bool,
    small5m: int,
    structuring24h: int,
) -> list[float]:
    """Feature definitions: mirrored byte-for-byte by FeatureExtractorV2.java."""
    angle = 2 * math.pi * hour / 24.0
    ratio = amount_usd / REPORTING_THRESHOLD_USD
    # Peaks sharply at 1.0 when amount is just below the $10k reporting threshold (0.80..0.999)
    threshold_proximity = max(0.0, 1.0 - abs(0.92 - min(ratio, 1.25)) / 0.25) if ratio < 1.05 else 0.0
    velocity_ratio = min(1.0, float(c1h) / max(1.0, float(c24h)))
    return [
        math.log1p(amount_usd),
        math.sin(angle),
        math.cos(angle),
        float(high_risk_mcc),
        float(cnp),
        math.log1p(c1h),
        math.log1p(c24h),
        float(country_changed),
        math.log1p(small5m),
        math.log1p(structuring24h),
        threshold_proximity,
        velocity_ratio,
    ]


def synthesize(rng: np.random.Generator, n: int) -> tuple[np.ndarray, np.ndarray]:
    """Synthesize realistic card-fraud, card-testing probe, and AML structuring behaviour."""
    y = (rng.random(n) < FRAUD_RATE).astype(float)
    fraud = y == 1
    probe = fraud & (rng.random(n) < 0.28)
    structuring = fraud & (~probe) & (rng.random(n) < 0.30)

    amount = rng.lognormal(math.log(65), 1.0, n)
    amount[fraud] = rng.lognormal(math.log(900), 1.05, fraud.sum())
    amount[probe] = rng.uniform(0.5, 2.0, probe.sum())
    amount[structuring] = rng.uniform(8_100.0, 9_950.0, structuring.sum())

    hour = np.mod(rng.normal(14, 4, n), 24)
    night = fraud & (~structuring) & (rng.random(n) < 0.55)
    hour[night] = np.mod(rng.normal(3, 2.5, night.sum()), 24)

    mcc = rng.random(n) < np.where(fraud, 0.32, 0.02)
    cnp = rng.random(n) < np.where(fraud, 0.80, 0.35)
    c1h = rng.poisson(np.where(fraud, 3.6, 0.4)) + 1
    c24h = c1h + rng.poisson(np.where(structuring, 5.0, np.where(fraud, 6.0, 3.0)))
    country = rng.random(n) < np.where(fraud, 0.30, 0.02)
    small = rng.poisson(np.where(probe, 3.0, np.where(fraud, 0.25, 0.05)))
    struct24h = rng.poisson(np.where(structuring, 3.4, np.where(fraud, 0.2, 0.03)))

    flip = rng.random(n) < 0.01
    y[flip] = 1 - y[flip]

    rows = zip(amount, hour, mcc, cnp, c1h, c24h, country, small, struct24h)
    X = np.array([extract(*row) for row in rows], dtype=float)
    return X, y


def fit_irls(X: np.ndarray, y: np.ndarray, l2: float = L2, iters: int = 30) -> tuple[np.ndarray, float]:
    Xb = np.hstack([X, np.ones((X.shape[0], 1))])
    w = np.zeros(Xb.shape[1])
    reg = l2 * np.eye(Xb.shape[1])
    reg[-1, -1] = 0.0
    for _ in range(iters):
        p = 1.0 / (1.0 + np.exp(-np.clip(Xb @ w, -30, 30)))
        grad = Xb.T @ (p - y) + reg @ w
        hess = (Xb * (p * (1.0 - p))[:, None]).T @ Xb + reg
        step = np.linalg.solve(hess, grad)
        w -= step
        if np.abs(step).max() < 1e-10:
            break
    return w[:-1], float(w[-1])


def export_trees(gbdt: GradientBoostingClassifier) -> tuple[float, float, list[dict]]:
    init_log_odds = float(gbdt.init_.class_prior_[1])
    init_margin = math.log(init_log_odds / (1.0 - init_log_odds))
    lr = float(gbdt.learning_rate)
    trees = []
    for stage in gbdt.estimators_:
        t = stage[0].tree_
        nodes = []
        for idx in range(t.node_count):
            left = int(t.children_left[idx])
            right = int(t.children_right[idx])
            val = float(t.value[idx][0][0])
            feat = int(t.feature[idx]) if left != -1 else -1
            thresh = float(t.threshold[idx]) if left != -1 else 0.0
            nodes.append(
                {
                    "feature": feat,
                    "threshold": thresh,
                    "left": left,
                    "right": right,
                    "value": val,
                }
            )
        trees.append({"nodes": nodes})
    return init_margin, lr, trees


def predict_tree_and_contrib(
    features: list[float],
    init_margin: float,
    tree_lr: float,
    trees: list[dict],
) -> tuple[float, list[float]]:
    raw = init_margin
    contrib = [0.0] * len(features)
    for tree in trees:
        nodes = tree["nodes"]
        idx = 0
        while nodes[idx]["left"] != -1:
            node = nodes[idx]
            f = node["feature"]
            nxt = node["left"] if features[f] <= node["threshold"] else node["right"]
            delta = tree_lr * (nodes[nxt]["value"] - node["value"])
            contrib[f] += delta
            idx = nxt
        raw += tree_lr * nodes[idx]["value"]
    prob = 1.0 / (1.0 + math.exp(-raw))
    return prob, contrib


def auc(scores: np.ndarray, y: np.ndarray) -> float:
    order = np.argsort(scores)
    ranks = np.empty(len(scores))
    ranks[order] = np.arange(1, len(scores) + 1)
    pos = y == 1
    n_pos, n_neg = pos.sum(), (~pos).sum()
    return float((ranks[pos].sum() - n_pos * (n_pos + 1) / 2) / (n_pos * n_neg))


def pr_auc(scores: np.ndarray, y: np.ndarray) -> float:
    order = np.argsort(-scores)
    y_sorted = y[order]
    tp = np.cumsum(y_sorted)
    prec = tp / np.arange(1, len(y_sorted) + 1)
    total_pos = float(y.sum())
    rec_step = y_sorted / total_pos
    return float(np.sum(prec * rec_step))


def main() -> None:
    rng = np.random.default_rng(SEED)
    X, y = synthesize(rng, N_SAMPLES)
    split = int(0.8 * len(y))
    Xtr, ytr, Xte, yte = X[:split], y[:split], X[split:], y[split:]

    mean = Xtr.mean(axis=0)
    std = Xtr.std(axis=0)
    std[std == 0] = 1.0
    w, b = fit_irls((Xtr - mean) / std, ytr)

    gbdt = GradientBoostingClassifier(
        n_estimators=24,
        max_depth=3,
        learning_rate=0.12,
        subsample=0.8,
        random_state=SEED,
    )
    gbdt.fit(Xtr, ytr)
    init_margin, tree_lr, trees = export_trees(gbdt)

    def predict_one(feats: list[float]) -> tuple[float, list[dict]]:
        z_lr = sum(w[i] * (feats[i] - mean[i]) / std[i] for i in range(len(feats))) + b
        p_lr = 1.0 / (1.0 + math.exp(-z_lr))
        p_gbdt, tree_contrib = predict_tree_and_contrib(feats, init_margin, tree_lr, trees)
        p_final = BLEND_ALPHA * p_lr + (1.0 - BLEND_ALPHA) * p_gbdt
        combined_contrib = []
        for i, name in enumerate(FEATURES):
            lr_c = w[i] * (feats[i] - mean[i]) / std[i]
            c = BLEND_ALPHA * lr_c + (1.0 - BLEND_ALPHA) * tree_contrib[i]
            combined_contrib.append({"feature": name, "contribution": round(float(c), 6)})
        combined_contrib.sort(key=lambda item: -abs(item["contribution"]))
        return p_final, combined_contrib[:5]

    p_te = np.array([predict_one(row.tolist())[0] for row in Xte])
    pred = p_te >= 0.5
    tp = float((pred & (yte == 1)).sum())
    brier = float(np.mean((p_te - yte) ** 2))
    metrics = {
        "auc": round(auc(p_te, yte), 4),
        "pr_auc": round(pr_auc(p_te, yte), 4),
        "brier_score": round(brier, 4),
        "precision_at_0_5": round(tp / max(1.0, float(pred.sum())), 4),
        "recall_at_0_5": round(tp / max(1.0, float((yte == 1).sum())), 4),
        "train_size": int(split),
        "test_size": int(len(yte)),
        "fraud_rate": round(float(y.mean()), 4),
    }

    reference_inputs = [
        dict(amountUsd=42.0, hourUtc=14.0, highRiskMcc=False, cardNotPresent=False, txCount1h=1, txCount24h=3, countryChanged=False, smallTx5m=0, structuring24h=0),
        dict(amountUsd=1.10, hourUtc=3.0, highRiskMcc=False, cardNotPresent=True, txCount1h=5, txCount24h=7, countryChanged=False, smallTx5m=4, structuring24h=0),
        dict(amountUsd=7500.0, hourUtc=2.5, highRiskMcc=True, cardNotPresent=True, txCount1h=2, txCount24h=4, countryChanged=True, smallTx5m=0, structuring24h=0),
        dict(amountUsd=9450.0, hourUtc=16.0, highRiskMcc=False, cardNotPresent=False, txCount1h=3, txCount24h=6, countryChanged=False, smallTx5m=0, structuring24h=4),
        dict(amountUsd=9850.0, hourUtc=11.0, highRiskMcc=True, cardNotPresent=True, txCount1h=8, txCount24h=10, countryChanged=True, smallTx5m=0, structuring24h=3),
        dict(amountUsd=0.75, hourUtc=23.75, highRiskMcc=False, cardNotPresent=True, txCount1h=3, txCount24h=3, countryChanged=False, smallTx5m=2, structuring24h=0),
    ]
    references = []
    for r in reference_inputs:
        feats = extract(
            r["amountUsd"], r["hourUtc"], r["highRiskMcc"], r["cardNotPresent"],
            r["txCount1h"], r["txCount24h"], r["countryChanged"], r["smallTx5m"], r["structuring24h"],
        )
        p_val, top_c = predict_one(feats)
        references.append({
            **r,
            "expectedFeatures": feats,
            "expectedProbability": float(p_val),
            "expectedTopContributions": top_c,
        })

    artifact = {
        "modelVersion": MODEL_VERSION,
        "algorithm": "gbdt-lr-calibrated-ensemble",
        "blendAlpha": BLEND_ALPHA,
        "reportingThresholdUsd": REPORTING_THRESHOLD_USD,
        "features": FEATURES,
        "logisticRegression": {
            "means": mean.tolist(),
            "stds": std.tolist(),
            "weights": w.tolist(),
            "intercept": b,
        },
        "gbdt": {
            "initMargin": init_margin,
            "learningRate": tree_lr,
            "trees": trees,
        },
        "metrics": metrics,
        "referenceCases": references,
    }

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(artifact, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {OUT}")
    print("metrics:", json.dumps(metrics))
    for r in references:
        print(f"  ref amount={r['amountUsd']:>8} struct={r['structuring24h']} -> p={r['expectedProbability']:.4f} top={r['expectedTopContributions'][0]}")


if __name__ == "__main__":
    with np.errstate(over="ignore", divide="ignore", invalid="ignore"):
        main()
