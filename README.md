# FinGuard — Event-Driven Fraud, AML & Explainable AI Platform

[![CI](https://github.com/aice18/FinGuard/actions/workflows/ci.yml/badge.svg)](https://github.com/aice18/FinGuard/actions/workflows/ci.yml)
![Java 25](https://img.shields.io/badge/Java-25-blue) ![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-brightgreen) ![Kafka 4.1](https://img.shields.io/badge/Kafka-4.1-black) ![Python 3.12](https://img.shields.io/badge/Python-3.12-yellow) ![FAISS RAG](https://img.shields.io/badge/GenAI-FAISS%20RAG%20%2B%20Guardrails-purple) ![React 19](https://img.shields.io/badge/React-19-61dafb)

> **One-line pitch:** An event-driven financial crime platform that scores transactions in real time with configurable fraud/AML rules and a calibrated ML ensemble, stores alerts with tamper-evident audit logs, and gives analysts a policy-grounded RAG AI explanation protected by prompt-injection and PII guardrails.

---

## 1. Problem Statement

Banks and payment processors monitor high-volume transaction streams for fraud and anti-money-laundering (AML) patterns, yet compliance analysts waste critical investigation time piecing together *why* an alert fired across raw logs and policy PDFs. **FinGuard** ingests transactions as Kafka events, scores them deterministically and statistically in real time, persists immutable hash-chained audit trails in PostgreSQL, and equips analysts with an AI Policy Copilot that explains every alert with explicit policy citations and defense-in-depth guardrails. **A human analyst or supervisor always makes the final decision.**

> **Disclaimer:** All accounts, transactions, models, and compliance policies (`POL-001`–`POL-010`) in this repository are **100% synthetic** for educational and portfolio demonstration purposes. Never use real customer or bank data.

---

## 2. Architecture & Event Flow

```mermaid
flowchart LR
    GW([Payment gateway / txn-generator]) --> LB[NGINX :8080]
    LB --> ING[ingestion-service :8081<br/>rate limit · idempotency]
    ING -->|transactions.received.v1| K[(Kafka 4.1)]
    K --> SC[scoring-service :8082<br/>7 rules + GBDT/LR ensemble-v2]
    SC <--> R[(Redis 7.4<br/>velocity · structuring · risk cache)]
    SC -->|JDBC batch + Outbox| PG[(PostgreSQL 17)]
    SC -->|fraud.alerts.v1| K
    K --> AL[alert-service :8083<br/>REST + SSE · tamper-evident audit_log]
    AL <--> PG
    AL -->|CircuitBreaker REST| EX[explainer-service :8084<br/>FAISS + BM25 RAG · Guardrails]
    EX -.-> POL[(10 Synthetic Policies)]
    AL --> UI[React 19 AI Copilot Dashboard]
```

**Dead-letter & retry topology:** Transient consumer failures retry with jittered exponential backoff (`platform-messaging`); poison messages route to `*.DLT` topics (`transactions.received.v1.DLT`, `fraud.alerts.v1.DLT`) with operator replay endpoints.

**Full architecture & concept deep dives:**
- C4, sequence, ER & deployment diagrams: **[docs/architecture](docs/architecture/README.md)**
- Engineering constitution & ADRs: **[docs/constitution.md](docs/constitution.md)** · **[docs/adr/](docs/adr/README.md)**
- Concept guides + interview Q&A: **[docs/concepts/](docs/concepts/)** (Kafka, Redis, N+1 & composite indexing, JDBC batch, optimistic locking, rate limiting, virtual threads, Gatling, CI/CD, resilience, observability, ML parity)

---

## 3. Event Contract (`common`)

Inbound transaction events (`transactions.received.v1`, keyed by `accountId`):

```json
{
  "schemaVersion": 1,
  "eventId": "0b8e5a0e-6f4c-4c1e-9d55-3f0e2b1a7c11",
  "transactionId": "txn-0001",
  "accountId": "acc-1001",
  "amount": 9450.00,
  "currency": "USD",
  "merchantId": "m-4829",
  "merchantCategoryCode": "4829",
  "country": "AE",
  "channel": "CARD_NOT_PRESENT",
  "occurredAt": "2026-10-09T18:15:30Z",
  "receivedAt": "2026-10-09T18:15:30.120Z"
}
```

Scored alert events (`fraud.alerts.v1`, additive schema evolution) append `ruleScore`, `riskScore` (0–100), `decision` (`APPROVE | REVIEW | DECLINE`), `ruleHits`, `mlProbability`, `modelVersion` (`ensemble-v2`), and `mlFeatureContributions`.

---

## 4. Tech Stack

| Layer | Technologies |
|---|---|
| **Backend Microservices** | Java 25 LTS, Spring Boot 4.1.1, Spring Security (OAuth2 Resource Server / JWT), Spring Kafka, Spring Data JPA / JDBC, Flyway, Resilience4j, OpenAPI / Swagger (`springdoc-openapi` 3.0) |
| **GenAI & ML** | Python 3.12, FastAPI, FAISS (`IndexFlatIP`), `rank-bm25`, `scikit-learn` (GBDT + L2 Logistic Regression), NumPy |
| **Data & Messaging** | Apache Kafka 4.1 (KRaft), PostgreSQL 17, Redis 7.4 (Lua sliding windows, distributed locks, high-risk cache) |
| **Frontend** | React 19, TypeScript, TanStack Query, Server-Sent Events (SSE), Vitest, React Testing Library, MSW |
| **Security & Auth** | Keycloak 26 (OIDC / RS256 / JWKS), RBAC (`INGEST`, `ANALYST`, `SUPERVISOR`, `ADMIN`, `OPS`), PII masking, CodeQL, Trivy, Gitleaks |
| **Observability & Ops** | OpenTelemetry, Jaeger, Prometheus, Grafana, Structured ECS JSON logs, Docker Compose, NGINX, Kustomize (`k8s/`), Gatling |
| **Quality Gates & CI** | JUnit 5, Mockito, Testcontainers, WireMock, ArchUnit, Checkstyle, Google Error Prone, JaCoCo (80% domain/application gate), Pytest, GitHub Actions |

---

## 5. AI, ML & Risk Engine Differentiators

### Deterministic Fraud & AML Rules (`scoring-service`)
Seven configurable, unit-tested rules (`fraud.scoring.rules.*` in `application.yml`):
1. `VELOCITY` — burst count exceeding per-minute threshold (60s Redis ZSET window)
2. `STRUCTURING` — AML smurfing: repeated transactions clustered below the \$10,000 USD CTR threshold (`[80%, 100%)` over 24h)
3. `GEO_VELOCITY` — cross-border country change within the geo-velocity window
4. `HIGH_RISK_MCC` — gambling, quasi-cash/crypto, wire transfers, securities brokers (`7995`, `6051`, `4829`, `6211`)
5. `CARD_TESTING` — micro-authorization probes (`<$2` in 5m)
6. `HIGH_AMOUNT` — single-transaction USD-equivalent threshold (`>= $5,000`)
7. `KNOWN_HIGH_RISK` — repeat activity on recently declined accounts (Redis risk cache)

### Calibrated ML Ensemble v2 (`ml/train_v2.py` ↔ `GradientBoostedEnsembleModel.java`)
- **Model:** Calibrated blend of L2 Logistic Regression (IRLS) + 24-tree Gradient-Boosted Decision Trees (`ensemble-v2`) across **12 features** including `log_structuring_24h`, `threshold_proximity`, and `velocity_ratio_1h_24h`.
- **Hold-out Metrics (16,000 test transactions):** **ROC-AUC `0.919`**, **PR-AUC `0.8562`**, **Brier score `0.0162`**, **Precision@0.5 `97.67%`**, **Recall@0.5 `75.95%`**.
- **Training/Serving Parity & Explainability:** Java computes exact Saabas/path-attribution feature contributions (`mlFeatureContributions`), guarded to `1e-6` against Python reference outputs in [`ModelV2ParityTest`](scoring-service/src/test/java/com/fraudplatform/scoring/infrastructure/ml/ModelV2ParityTest.java).
- **Score Blending:** `final = max(ruleScore, round(0.6 * ruleScore + 0.4 * 100 * p_ml))` — ML can escalate latent anomalies while deterministic rules keep floor authority.

### RAG Policy Copilot & Guardrails (`explainer-service`)
- **Hybrid Retrieval:** Decomposed per-signal queries across **FAISS (`IndexFlatIP`)** + **BM25 (`BM25Okapi`)** with Reciprocal Rank Fusion over **10 synthetic AML/fraud policies** ([`docs/policies/`](docs/policies/)). FAISS currently indexes deterministic token/character-hash vectors; it is lexical retrieval, not a trained semantic embedding model.
- **Honest generation mode:** `local-grounded` is the default deterministic response generator for offline use and CI. Gemini/OpenAI are optional providers. The response identifies the provider that actually produced it; provider failures are logged and surfaced as a local fallback.
- **Grounded Abstention:** Returns `INSUFFICIENT_POLICY_EVIDENCE` instead of guessing when no policy chunk meets the similarity floor.
- **Guardrails:**
  - **Prompt-Injection Detection:** Scans untrusted fields (`merchantId`, `analystContext`, rule reasons) for override/role-hijack/ChatML/exfiltration attacks and neutralizes directives before prompt construction.
  - **PII Redaction:** Masks PANs, emails, SSNs, IBANs, phones, and `accountId` values (`ACC****1042`) prior to LLM calls and structured audit logs.
  - **Output Verification:** Enforces output length caps, strips unverified `[POL-XXX]` citations, and withholds model text that directs an approve/dismiss/close decision. The explainer has no alert-status mutation capability.
- **20-Alert Evaluation Benchmark:** [`explainer-service/eval/evaluate.py`](explainer-service/eval/evaluate.py) validates expected policy IDs in both the structured citations and the explanation text; run it to generate current results rather than treating a source-code claim as a measured score.

---

## 6. Quick Start

**Prerequisites:** JDK 25 LTS+, Docker Desktop, Node 22+ (for dashboard dev), Python 3.12 (for generator/AI scripts).

```bash
# 1. Build all Java microservices
./mvnw -DskipTests package

# 2. Start the platform on a laptop (1 replica/service, 512 MB JVM cap; add --build on first run)
docker compose -f infra/docker-compose.yml -f infra/docker-compose.local.yml --profile app up -d --build
#    (For full multi-replica load-balanced mode: omit `-f infra/docker-compose.local.yml`)

# 3. Generate synthetic fraud, AML structuring, velocity, geo & prompt-injection traffic
python tools/txn-generator/generate.py --count 25 --scenario mixed
```

### Live Traffic and Load-Balancing Demo

Run one-shot or sustained synthetic traffic through NGINX to exercise the replicated ingestion tier:

```bash
# Reproducible 60-second, 50-request/second mixed traffic run
python tools/txn-generator/generate.py \
  --duration 60 --rate 50 --concurrency 24 \
  --scenario mixed --seed 2026 --json-summary

# Ramp to 200 req/s and export every request for an incident or capacity review
python tools/txn-generator/generate.py \
  --duration 60 --rate 25 --ramp-duration 60 --ramp-end-rate 200 \
  --concurrency 64 --scenario mixed --seed 2026 \
  --csv-results traffic-results.csv --json-summary

# Dry-run every payload without OAuth or HTTP
python tools/txn-generator/generate.py --count 25 --scenario mixed --dry-run

# Start a continuous demo generator inside Compose
docker compose -f infra/docker-compose.yml --profile app --profile demo up -d --build
docker compose -f infra/docker-compose.yml logs -f traffic-generator
```

The generator emits latency p50/p95/p99, HTTP status distribution, scenario distribution, success
percentage, throughput, and the ingestion replica that handled each successful request. Transactions
carry unique idempotency keys and correlation IDs. The `X-Upstream-Addr` response header makes replica
distribution visible without reading container logs.

- **React Dashboard:** `http://localhost:8080` — sign in via Keycloak as `analyst` / `analyst` or `supervisor` / `supervisor` ([Keycloak users](infra/keycloak/README.md))
- **Observability:** Grafana `http://localhost:3000` · Prometheus `http://localhost:9090` · Jaeger `http://localhost:16686`
- **Optional LLM keys:** Copy [`.env.example`](.env.example) to `.env` and set `GEMINI_API_KEY` or `OPENAI_API_KEY` (defaults to deterministic `local-grounded` synthesis with no secrets required).
**Optional semantic retrieval:** Set `FINGUARD_EMBEDDING_MODEL=sentence-transformers/all-MiniLM-L6-v2` before starting
the explainer service. It uses a real embedding model when that model is available; the service logs
`deterministic-lexical` and safely falls back if the model cannot be loaded.

---

## 7. API Overview & OpenAPI Docs

Swagger UI is available per service when running locally (`/swagger-ui.html`, `/v3/api-docs`):

| Service | Endpoint | Role | Purpose |
|---|---|---|---|
| `ingestion-service` | `POST /api/v1/transactions` | `INGEST` | Validate & publish transaction (`Idempotency-Key`, Redis rate-limited) |
| `scoring-service` | `GET /api/v1/accounts/{id}/transactions` | `ANALYST`, `SUPERVISOR` | Account transaction history |
| `scoring-service` | `GET /api/v1/accounts/{id}/risk` | `ANALYST`, `SUPERVISOR` | High-risk watchlist status |
| `alert-service` | `GET /api/v1/alerts?status=&severity=&minScore=&page=` | `ANALYST`, `SUPERVISOR` | Offset-paginated alert queue with `minScore` filter |
| `alert-service` | `GET /api/v1/alerts/feed?status=&minScore=&after=` | `ANALYST`, `SUPERVISOR` | Keyset-paginated live queue |
| `alert-service` | `GET /api/v1/alerts/{id}` | `ANALYST`, `SUPERVISOR` | Alert detail, rule hits, ML attributions, history & cached AI explanation |
| `alert-service` | `POST /api/v1/alerts/{id}/explain` | `ANALYST`, `SUPERVISOR` | Generate/refresh RAG policy explanation (`Resilience4j` + WireMock-tested fallback) |
| `alert-service` | `PATCH /api/v1/alerts/{id}` | `ANALYST` / `SUPERVISOR` | Transition status (`@Version` + Redis lock; terminal closures require `SUPERVISOR` + rationale comment) |
| `alert-service` | `GET /api/v1/audit?alertId=` | `ADMIN`, `SUPERVISOR` | Query SHA-256 hash-chained, DB-immutable `audit_log` |
| `explainer-service` | `POST /v1/explain` | Internal | Hybrid FAISS + BM25 RAG explanation with guardrails |

---

## 8. Testing & Verification

| Suite | Command | Verified Result |
|---|---|---|
| **Java Full Build & Unit/Slice/Arch/WireMock Tests** | `./mvnw verify -DskipITs` | Checkstyle (0 violations), Error Prone, ArchUnit, Security RBAC, WireMock timeout/fallback, ML parity, **93.2% JaCoCo domain/application line coverage** (`ingestion` 98.0%, `scoring` 94.5%, `alert` 87.7%; 80% CI gate) |
| **Java Integration Tests (Testcontainers)** | `./mvnw verify` | Real Kafka + PostgreSQL + Redis containers (requires Docker) |
| **Explainer Service (`pytest`)** | `PYTHONPATH=explainer-service pytest explainer-service/tests -v` | **8 / 8 passed** |
| **20-Alert RAG & Adversarial Eval** | `PYTHONPATH=explainer-service python explainer-service/eval/evaluate.py --output-json explainer-service/eval/latest-report.json` | **20 / 20 passed (100%)**, 0 PII leaks |
| **React Dashboard** | `cd dashboard && npm run lint && npm run typecheck && npm test && npm run build` | ESLint clean, `tsc` clean, **27 / 27 Vitest tests passed**, production build clean |
| **PIT Mutation Testing** | `./mvnw -Pmutation -pl scoring-service pitest:mutationCoverage` | **213 mutations**, **173 killed**, **81% mutation score**; 94% mutated-line coverage |
| **Load Testing (Gatling)** | `./mvnw -pl load-tests gatling:test -Dgatling.simulationClass=com.fraudplatform.load.BaselineSimulation -Drate=500` | Run against live Docker Compose stack ([concept 09](docs/concepts/09-load-testing-gatling.md)) |

### Live Local Performance Evidence

Measured against the running Docker Compose stack on 2026-12-02:

- **299 / 299 transactions accepted** — 100% HTTP 202 success over 30.055 seconds
- **Throughput:** 9.95 requests/second
- **Latency:** p50 31.16 ms, p95 47.51 ms, p99 170.16 ms, maximum 473.01 ms
- **Live velocity burst:** 8 / 8 accepted at 142.63 requests/second
- **Security:** missing token 401; `INGEST` role on analyst endpoint 403
- **Live alert flow:** `acc-vel-901` appeared in the OPEN alert queue
- **Observability:** Prometheus reported 1 ingestion replica up
- Full request telemetry: [`traffic-results.csv`](traffic-results.csv)
- RAG evaluation artifact: [`explainer-service/eval/latest-report.json`](explainer-service/eval/latest-report.json)

These are laptop-sized local benchmark measurements, not universal production throughput claims.

---

## 9. Security & Governance

- **Authentication & RBAC:** Stateless OAuth2 JWT validation against Keycloak JWKS; endpoints enforce least-privilege roles (`INGEST`, `ANALYST`, `SUPERVISOR`, `ADMIN`, `OPS`), verified via Spring Security `MockMvc` tests (`401` on missing token, `403` on insufficient role).
- **Tamper-Evident Audit Trail:** PostgreSQL trigger (`trg_audit_log_immutable`) raises an exception on any `UPDATE` or `DELETE` against `audit_log`, backed by SHA-256 `prev_hash` → `payload_hash` chaining.
- **No Sensitive Leaks:** Global RFC 9457 `ProblemDetail` handlers suppress stack traces; PII is masked in logs (`platform-security`) and before any LLM prompt (`explainer-service`).
- **CI/CD Supply Chain:** GitHub Actions runs Java build/coverage/Checkstyle/Error Prone, React lint/typecheck/tests, Python pytest + 20-alert RAG eval ([`ci.yml`](.github/workflows/ci.yml)), plus CodeQL, Trivy, and Gitleaks ([`security.yml`](.github/workflows/security.yml)).

---

## 10. Key Design Decisions & Tradeoffs

- **At-Least-Once Kafka + Idempotent Consumers + Outbox vs. Exactly-Once (Flink / Kafka Transactions):** FinGuard uses transactional outbox tables (`platform-messaging`), Redis deduplication keys, and PostgreSQL `ON CONFLICT DO NOTHING` / deterministic UUIDs so Kafka + DB state commit atomically without distributed two-phase commit overhead across microservices. Multi-minute stateful stream joins at massive scale would justify moving scoring into Apache Flink with checkpointed state.
- **Cached + Circuit-Broken RAG vs. Inline Synchronous LLM Calls:** Keeping `alert-service` decoupled from LLM tail latency via `alert_explanation` caching, strict read timeouts, and a Resilience4j rules-only fallback ensures analyst triage never stalls during AI provider degradation.
- **Two-Layer Concurrency Control:** A short-lease Redis lock prevents wasted contention on hot alerts while JPA `@Version` optimistic locking guarantees correctness even if a lock lease expires.

---

## 11. Known Limitations & Next Steps

- The default explanation mode is deterministic; configure an external provider to demonstrate generated text, and keep the provider label visible in any demo.
- Current FAISS vectors are deterministic hash projections rather than learned semantic embeddings. A production-grade retrieval experiment should compare a real embedding model against this lexical baseline on a held-out policy-question set.
- The ML hold-out set is synthetic and generated from the same simulator family as training. Report its metrics as a synthetic benchmark, not as evidence of real-world fraud performance.
- Run Gatling against the composed stack and publish the measured throughput, p95/p99 latency, hardware, and test profile. The repository provides simulations, not a universal performance claim.
- The Kubernetes profile is a portfolio deployment path, not a production banking deployment; real data, identity, key management, and operational controls are intentionally out of scope.

## 12. Repository Layout

```
├── common/                 Shared Kafka event contracts (records only)
├── platform-messaging/     Transactional outbox, jittered backoff, DLT replay
├── platform-security/      Keycloak JWT role mapping, SSE token resolver, PII masking
├── test-support/           Shared Testcontainers fixtures
├── ingestion-service/      REST → Kafka, Redis rate limiting, idempotency, Swagger UI
├── scoring-service/        Kafka → 7 fraud/AML rules → GBDT/LR ensemble-v2 → Postgres + Outbox
├── alert-service/          Analyst queue, hash-chained audit_log, Resilience4j Explainer client
├── explainer-service/      Python FastAPI + FAISS + BM25 hybrid RAG, guardrails, 20-alert eval
├── ml/                     Model training (lr-v1 + ensemble-v2 with feature attribution)
├── tools/txn-generator/    Synthetic transaction & attack-scenario generator
├── docs/policies/          10 synthetic AML & fraud compliance policy documents (POL-001..POL-010)
├── dashboard/              React 19 + TS analyst console (SSE queue, ML bars, AI Copilot, Min score)
├── concurrency-lab/        Executable JDK 25 virtual-thread & lock benchmarks
├── load-tests/             Gatling simulations (baseline, spike, soak, failover, smoke)
├── k8s/                    Kustomize manifests (base + CI overlay)
└── infra/                  Docker Compose (infra + app profile), NGINX gateway, Grafana/Prometheus/Jaeger
```

## License
MIT
