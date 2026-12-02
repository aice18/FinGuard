package com.fraudplatform.scoring.domain.ml;

/** Single feature's additive log-odds contribution to an ML prediction. */
public record FeatureContribution(String feature, double contribution) {}
