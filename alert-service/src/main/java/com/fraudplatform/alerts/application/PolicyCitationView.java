package com.fraudplatform.alerts.application;

/** Grounded policy chunk cited by the RAG explainer. */
public record PolicyCitationView(String policyId, String title, String section, String excerpt, double score) {}
