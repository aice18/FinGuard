package com.fraudplatform.alerts.application;

/** One model feature's contribution toward an alert's ML score. */
public record FeatureContributionView(String feature, double contribution) {}
