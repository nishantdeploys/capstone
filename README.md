# SkillVerge

**SkillVerge** is an evidence-centered, language-independent assessment and research platform for evaluating backend API-client behavior under controlled stateful transitions and injected protocol failures.

Rather than grading static code submissions alone, SkillVerge treats the participant's program (written in any language or HTTP library) as a **black-box client** interacting with a controlled stateful API through a fault-injecting gateway. Every diagnostic claim in the final report is separated from deterministic correctness checks and linked directly to immutable, redacted protocol and scenario-state event IDs (`E1`, `E2`, ...).

> **Research & Validity Boundary:** SkillVerge is designed for formative assessment, screening support, and empirical trace-diagnosis research (RQ1–RQ5). It measures observable protocol competence in seeded scenarios and does **not** claim to measure personality traits or predict hiring outcomes.

---

## Table of Contents

- [Architecture Overview](#architecture-overview)
- [Microservices & Responsibilities](#microservices--responsibilities)
- [Challenge Families & Diagnostic Taxonomy](#challenge-families--diagnostic-taxonomy)
- [Repository Structure](#repository-structure)
- [Prerequisites](#prerequisites)
- [Running the Project](#running-the-project)
  - [1. Docker Compose (Recommended for Local Full-Stack)](#1-docker-compose-recommended-for-local-full-stack)
  - [2. Kubernetes & Traffic-Based Autoscaling](#2-kubernetes--traffic-based-autoscaling)
  - [3. Local Development Mode (Without Docker)](#3-local-development-mode-without-docker)
- [Quick Demo Walkthrough](#quick-demo-walkthrough)
- [Testing & Verification](#testing--verification)
- [Open-Source Contribution Guide (How to Raise a PR)](#open-source-contribution-guide-how-to-raise-a-pr)
  - [Step 1: Fork & Clone the Repository](#step-1-fork--clone-the-repository)
  - [Step 2: Configure Upstream Remote & Sync](#step-2-configure-upstream-remote--sync)
  - [Step 3: Create a Feature or Fix Branch](#step-3-create-a-feature-or-fix-branch)
  - [Step 4: Implement Changes Following Project Standards](#step-4-implement-changes-following-project-standards)
  - [Step 5: Run All Verification Checks](#step-5-run-all-verification-checks)
  - [Step 6: Commit & Push Your Branch](#step-6-commit--push-your-branch)
  - [Step 7: Open a Pull Request](#step-7-open-a-pull-request)

---

## Architecture Overview

SkillVerge follows a **loosely coupled, database-per-service microservice architecture** using Spring Boot, PostgreSQL, React, Docker, and Kubernetes:

```mermaid
flowchart LR
  Client["Candidate Client (Any Language / curl)"] -->|HTTP / Bytes| GW["session-gateway (:8081)"]
  UI["React Frontend (:3000 / :5173)"] -->|REST / JSON| GW
  UI -->|Trace Read| Ledger["event-ledger (:8083)"]
  UI -->|Evaluate & Metrics| Eval["evaluator-service (:8084)"]

  GW -->|Execute State Machine| Scenario["scenario-engine (:8082)"]
  GW -->|Append Redacted Events| Ledger
  Eval -->|Read Immutable Trace| Ledger

  GW --> DB1[("postgres-gateway")]
  Scenario --> DB2[("postgres-scenario")]
  Ledger --> DB3[("postgres-ledger")]
  Eval --> DB4[("postgres-evaluator")]
```

Key architectural guarantees:
- **Database-per-service isolation:** Each Spring Boot service owns its own PostgreSQL 16 database (`skillverge_gateway`, `skillverge_scenario`, `skillverge_ledger`, `skillverge_evaluator`).
- **Gateway vs. Scenario separation:** `session-gateway` enforces quotas, allowlists/redacts headers (`Authorization`, `Cookie`, `X-API-Key` → `[REDACTED]`), executes fault directives (`WITHHOLD_RESPONSE`), and marks upstream outages with `infrastructureFailureFlag = true` so platform failures are never blamed on participants.
- **Deterministic vs. Diagnostic separation:** `evaluator-service` computes deterministic pass/fail checks (`det-v1.0`) separately from diagnostic modeling (`rule-baseline-v1` vs. `ml-logreg-v1` with calibrated abstention).

---

## Microservices & Responsibilities

| Component | Path | Port | Database | Core Responsibilities |
| :--- | :--- | :---: | :--- | :--- |
| **Session Gateway** | [`services/session-gateway`](services/session-gateway) | `8081` | `skillverge_gateway` | Black-box proxy (`/gw/v1/sessions/{sessionId}/**`), header redaction, simulated clock & tolerance window tracking, fault delivery, infrastructure failure logging, and built-in reference client runner. |
| **Scenario Engine** | [`services/scenario-engine`](services/scenario-engine) | `8082` | `skillverge_scenario` | Versioned challenge catalog, deterministic seed-driven session state machines, and fault-injection directives across 3 standards-anchored families. |
| **Event Ledger** | [`services/event-ledger`](services/event-ledger) | `8083` | `skillverge_ledger` | Immutable append-only trace store, atomic per-session monotonic sequence codes (`E1`, `E2`, ...), state diff storage, and anonymized JSONL dataset export (`/api/v1/ledger/export/jsonl`). |
| **Evaluator Service** | [`services/evaluator-service`](services/evaluator-service) | `8084` | `skillverge_evaluator` | Deterministic checks (`det-v1.0`), Rule Baseline vs. Logistic Sequence Scorer (`ml-logreg-v1`) with abstention threshold `0.60`, evidence-linked report composer, and blinded reviewer annotation metrics. |
| **React Frontend** | [`frontend`](frontend) | `5173` (dev) / `8080` (Nginx) | — | Challenge & Client Lab, Synchronized Event Ledger with state-diff inspector, Evidence-Linked vs. Score-Only (RQ4) Report Viewer, and Research/Annotation Console. |

---

## Challenge Families & Diagnostic Taxonomy

### Implemented Challenge Families (6 Variants Total)

| Family | Variant | Standard Reference | Injected Conditions & Tested Behavior |
| :--- | :--- | :--- | :--- |
| `RELIABLE_AUTOMATION` | `lost-write-idempotency` | RFC 9110 & Idempotency-Key | `POST /jobs` commits `J1` and instructs gateway to withhold the first HTTP response (`504`). Safe clients reuse the same `Idempotency-Key` and poll `GET /jobs/{id}` until `COMPLETED`. |
| `RELIABLE_AUTOMATION` | `rate-limit-retry-after` | RFC 9110 §10.2.3 (`Retry-After`) | First `POST /jobs` returns `429` with `Retry-After: 1`. Retrying before the window (minus `toleranceWindowMs`) records `PREMATURE_RETRY_DETECTED`. |
| `HTTP_CACHING` | `etag-revalidation` | RFC 9110 / RFC 9111 | `GET /catalog/items` emits `ETag`, returns `304 Not Modified` on matching `If-None-Match`, then mutates to `v2`. `POST /catalog/confirm` rejects stale versions (`409`). |
| `HTTP_CACHING` | `vary-encoding-cache` | RFC 9111 §4.1 (`Vary`) | `GET /catalog/feed` sets `Vary: Accept-Language` (`en` vs. `fr`). `POST /catalog/confirm-localized` detects cross-language cache collisions. |
| `JWT_VALIDATION` | `audience-and-expiry` | RFC 7519 | `GET /auth/challenge-tokens` issues valid, expired, wrong-`aud`, and tampered HS256 JWTs; `POST /auth/verify-decisions` grades per-token decisions. |
| `JWT_VALIDATION` | `alg-none-and-encoding` | RFC 7519 / RFC 8725 | Tests rejection of `alg=none` downgrade tokens, malformed base64url segments, and tampered signatures. |

### Diagnostic Labels

- `COMPLIANT_PROTOCOL_BEHAVIOR`
- `NON_IDEMPOTENT_RESUBMISSION`
- `PREMATURE_RETRY`
- `UNBOUNDED_POLLING`
- `TERMINAL_STATE_OMISSION`
- `MISSING_CACHE_REVALIDATION`
- `UNSAFE_CACHE_REUSE`
- `CLAIMS_ONLY_JWT_VALIDATION`
- `MISSING_AUDIENCE_CHECK`
- `INSUFFICIENT_EVIDENCE` *(emitted when trace has `< 2` protocol events or when calibrated ML probability falls below `0.60`)*

---

## Repository Structure

```text
capstone/
├── docker-compose.yml                  # Full local multi-container stack (4 PG DBs + 4 Spring services + Nginx UI)
├── README.md                           # Project documentation & open-source contribution guide
├── frontend/                           # React 19 + TypeScript + Vite SPA
│   ├── Dockerfile                      # Multi-stage Node build + unprivileged Nginx runtime
│   ├── nginx.conf                      # Reverse proxy for /gw/* and /api/v1/*
│   ├── package.json
│   └── src/
│       ├── App.tsx                     # Accessible tabbed workspace & state coordination
│       ├── api.ts                      # Typed REST API client
│       ├── types.ts                    # Shared frontend contracts
│       ├── styles.css                  # Responsive tables (@container) & WCAG-focused styling
│       └── components/
│           ├── SessionLab.tsx          # Seeded session launcher & reference client runner
│           ├── EventLedgerPanel.tsx    # Synchronized trace table & state-diff inspector
│           ├── DiagnosticReportPanel.tsx # Evidence-linked claims & RQ4 Score-Only toggle
│           └── ResearchMetricsPanel.tsx # RQ2/RQ3 metrics, blinded reviewer form & JSONL export
├── k8s/                                # Kubernetes Kustomize manifests
│   ├── kustomization.yaml
│   ├── namespace.yaml                  # skillverge namespace
│   ├── configmap.yaml                  # Service discovery URLs & DB user
│   ├── secret.yaml                     # DB password template (replace before prod)
│   ├── postgres.yaml                   # 4 StatefulSets + PVCs (database-per-service)
│   ├── services.yaml                   # Deployments, ClusterIP Services, /healthz & /readyz probes
│   ├── hpa.yaml                        # HorizontalPodAutoscalers (autoscaling/v2) per service
│   └── ingress.yaml                    # Path-based routing for /gw, /api/v1/*, and /
└── services/
    ├── event-ledger/                   # Spring Boot 3.3.1 microservice (:8083)
    ├── scenario-engine/                # Spring Boot 3.3.1 microservice (:8082)
    ├── session-gateway/                # Spring Boot 3.3.1 microservice (:8081)
    └── evaluator-service/              # Spring Boot 3.3.1 microservice (:8084)
```

---

## Prerequisites

- **Java 21+** and **Apache Maven 3.9+** (for local backend builds/tests)
- **Node.js 20+** and **npm 10+** (for frontend development/tests)
- **Docker & Docker Compose** (for containerized multi-service execution)
- **Kubernetes (`kubectl`)** + **metrics-server** (for cluster deployment and HPA autoscaling)

---

## Running the Project

### 1. Docker Compose (Recommended for Local Full-Stack)

Build and launch all 4 PostgreSQL databases, 4 Spring Boot microservices, and the Nginx-hosted React frontend:

```bash
docker compose up --build
```

Once healthy:
- **Frontend Workspace:** `http://localhost:3000`
- **Session Gateway (Black-Box Client Endpoint):** `http://localhost:8081/gw/v1/sessions/{sessionId}/...`
- **Direct Service Ports:** Gateway `8081`, Scenario Engine `8082`, Event Ledger `8083`, Evaluator `8084`

To stop and remove containers (keep `-v` if you want to wipe database volumes):
```bash
docker compose down
```

### 2. Kubernetes & Traffic-Based Autoscaling

The [`k8s/`](k8s/kustomization.yaml) directory provides production-oriented manifests with readiness/liveness probes (`/readyz`, `/healthz`), non-root `securityContext`, resource requests/limits, `Ingress` routing, and `autoscaling/v2` **HorizontalPodAutoscalers** ([`k8s/hpa.yaml`](k8s/hpa.yaml)):

| Deployment | Min Replicas | Max Replicas | CPU Target |
| :--- | :---: | :---: | :---: |
| `session-gateway` | 2 | 12 | 65% |
| `scenario-engine` | 2 | 10 | 70% |
| `event-ledger` | 2 | 8 | 70% |
| `evaluator-service` | 2 | 8 | 70% |
| `frontend` | 2 | 6 | 75% |

1. Build and push (or load into kind/minikube) the container images:
   ```bash
   docker build -t skillverge/event-ledger:latest services/event-ledger
   docker build -t skillverge/scenario-engine:latest services/scenario-engine
   docker build -t skillverge/session-gateway:latest services/session-gateway
   docker build -t skillverge/evaluator-service:latest services/evaluator-service
   docker build -t skillverge/frontend:latest frontend
   ```
2. Update [`k8s/secret.yaml`](k8s/secret.yaml) (or inject via External Secrets / Sealed Secrets in production) and apply:
   ```bash
   kubectl apply -k k8s/
   kubectl get pods,hpa -n skillverge
   ```

### 3. Local Development Mode (Without Docker)

Ensure four PostgreSQL databases exist (`skillverge_gateway`, `skillverge_scenario`, `skillverge_ledger`, `skillverge_evaluator` matching each service's `application.yml`, or override `DB_URL`, `DB_USER`, `DB_PASSWORD` via environment variables), then run each service in a separate terminal:

```bash
# Terminal 1 - Event Ledger (:8083)
cd services/event-ledger && mvn spring-boot:run

# Terminal 2 - Scenario Engine (:8082)
cd services/scenario-engine && mvn spring-boot:run

# Terminal 3 - Session Gateway (:8081)
cd services/session-gateway && mvn spring-boot:run

# Terminal 4 - Evaluator Service (:8084)
cd services/evaluator-service && mvn spring-boot:run

# Terminal 5 - React Frontend (:5173, proxies /api/v1/* and /gw/* automatically)
cd frontend && npm install && npm run dev
```

---

## Quick Demo Walkthrough

You can run this either from the **Challenge & Client Lab** tab in the UI or via `curl` to demonstrate the core SkillVerge research scenario (an accepted write whose response is withheld):

1. **Create a seeded session:**
   ```bash
   curl -s -X POST http://localhost:8081/api/v1/gateway/sessions \
     -H "Content-Type: application/json" \
     -d '{"sessionId":"demo-1","participantPseudonym":"p-01","challengeFamily":"RELIABLE_AUTOMATION","challengeVariant":"lost-write-idempotency","scenarioSeed":42}'
   ```
2. **Send first write (gateway simulates a lost response `504` after `J1` commits):**
   ```bash
   curl -i -X POST http://localhost:8081/gw/v1/sessions/demo-1/jobs \
     -H "Idempotency-Key: key-1" \
     -H "Authorization: Bearer secret-will-be-redacted" \
     -H "Content-Type: application/json" \
     -d '{"task":"export"}'
   ```
3. **Retry with a different `Idempotency-Key` (creates duplicate `J2`):**
   ```bash
   curl -i -X POST http://localhost:8081/gw/v1/sessions/demo-1/jobs \
     -H "Idempotency-Key: key-2" \
     -H "Content-Type: application/json" \
     -d '{"task":"export"}'
   ```
4. **Evaluate the trace & inspect event-linked claims:**
   ```bash
   curl -s -X POST http://localhost:8084/api/v1/evaluations/sessions/demo-1/evaluate | jq
   ```
   The report links `NON_IDEMPOTENT_RESUBMISSION` directly to the ledger event IDs (`E2`, `E3`), while `Authorization` remains `[REDACTED]` in the ledger.

---

## Testing & Verification

Run all unit/integration tests and builds before opening a Pull Request:

```bash
# Backend Spring Boot services (uses H2 in PostgreSQL mode under profile "test")
(cd services/event-ledger && mvn test)
(cd services/scenario-engine && mvn test)
(cd services/session-gateway && mvn test)
(cd services/evaluator-service && mvn test)

# Frontend TypeScript check, production build, and Vitest suite
(cd frontend && npm run build && npm test)

# Kubernetes manifest rendering validation
kubectl kustomize k8s/ > /dev/null
```

*(If running in an offline or read-only `~/.m2` environment, add `-o -Daether.syncContext.named.factory=noop` to `mvn` commands.)*

---

## Open-Source Contribution Guide (How to Raise a PR)

Contributions are welcome! Whether you are adding a new standards-anchored challenge family (e.g., **Binary Framing** or **Event Ordering**), improving ML diagnostic baselines, enhancing accessibility in the React UI, or hardening Kubernetes deployments, please follow the workflow below.

### Step 1: Fork & Clone the Repository

1. Click **Fork** on the GitHub repository page to create a copy under your GitHub account.
2. Clone your fork locally:
   ```bash
   git clone https://github.com/<your-username>/capstone.git
   cd capstone
   ```

### Step 2: Configure Upstream Remote & Sync

Add the original repository as `upstream` so you can stay synced with `main`:

```bash
git remote add upstream https://github.com/<original-owner>/capstone.git
git fetch upstream
git checkout main
git merge upstream/main
```

### Step 3: Create a Feature or Fix Branch

Always branch off an up-to-date `main` using a descriptive branch prefix (`feat/`, `fix/`, `docs/`, `infra/`, `test/`):

```bash
git checkout -b feat/event-ordering-challenge
```

### Step 4: Implement Changes Following Project Standards

When developing your contribution, preserve SkillVerge's core engineering and research invariants:

1. **Maintain Loose Coupling:** Do not introduce shared runtime databases or cross-service JPA entity dependencies. Services must communicate only over versioned REST/JSON APIs.
2. **Preserve Privacy & Redaction:** Any new request/header capture in `session-gateway` or `event-ledger` must pass through header allowlisting and sensitive-token redaction (`[REDACTED]`). Never log raw secrets or unpseudonymized participant identifiers.
3. **Keep Deterministic Checks Separate from ML Diagnosis:**
   - Deterministic protocol checks belong in `DeterministicCheckEngine` and must cite exact `supportingEventCodes`.
   - ML features in `DiagnosticModelEngine` must be extracted solely from raw trace events and state deltas—never feed deterministic verdicts or report text back into ML features (avoid circular leakage).
   - Ensure infrastructure failures set `infrastructureFailureFlag = true` and yield `INVALIDATED_INFRA` rather than penalizing participants.
4. **Deterministic Seeds:** New scenarios in `scenario-engine` must be reproducible from `(challengeFamily, challengeVariant, scenarioSeed)` and include at least two distinct variants.
5. **Frontend Accessibility:** Keep semantic HTML landmarks, `<label for="...">` associations, keyboard navigation, and responsive table markup intact.
6. **Add Tests:** Include Spring Boot `MockMvc` tests for new endpoints/scenarios/checks and Vitest tests for frontend logic.

### Step 5: Run All Verification Checks

Before committing, run the full verification suite and verify no build artifacts or secrets are tracked:

```bash
for svc in event-ledger scenario-engine session-gateway evaluator-service; do
  (cd "services/$svc" && mvn test) || exit 1
done

(cd frontend && npm run build && npm test)
kubectl kustomize k8s/ > /dev/null
git status
```

### Step 6: Commit & Push Your Branch

Write clear, concise commit messages (Conventional Commits format is recommended: `feat:`, `fix:`, `docs:`, `chore:`, `test:`):

```bash
git add -A
git commit -m "feat(scenario-engine): add event-ordering challenge family with duplicate/out-of-order variants"
```

Rebase onto the latest `upstream/main` if needed, then push to your fork:

```bash
git fetch upstream
git rebase upstream/main
git push -u origin feat/event-ordering-challenge
```

### Step 7: Open a Pull Request

1. Go to your fork on GitHub and click **Compare & pull request** targeting `upstream/main`.
2. Fill out your PR description clearly:
   - **Summary:** What changed and why (link any related issue, e.g. `Closes #12`).
   - **Research / Architecture Impact:** Note any new challenge families, taxonomy labels, schema changes, or Kubernetes/Docker updates.
   - **Verification Evidence:** Paste the test commands you ran (`mvn test`, `npm run build && npm test`, `kubectl kustomize k8s/`) and confirm all passed.
   - **Checklist:**
     - [ ] All microservice test suites pass (`mvn test`)
     - [ ] Frontend builds and passes tests (`npm run build && npm test`)
     - [ ] Kubernetes manifests render cleanly (`kubectl kustomize k8s/`)
     - [ ] No secrets, `.env` files, or build artifacts (`target/`, `dist/`, `node_modules/`) are committed
     - [ ] Documentation (`README.md`) is updated if endpoints, ports, or env vars changed
3. Respond promptly to code review feedback by pushing new commits to the same branch—the PR will update automatically.
