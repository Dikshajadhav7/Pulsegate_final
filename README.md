# PulseGate

PulseGate monitors HTTP APIs and tracks them against service level
objectives. It probes registered endpoints on a schedule, including
multi-step flows where one request feeds the next. It stores every result,
computes how fast each SLA's error budget is being spent, and opens incidents
when a rule breaches. When an upstream dependency is already failing,
downstream alerts are suppressed so one outage does not page five times.

## Architecture

```
                         +-------------+
            browser ---> |   console   |  React, served by nginx
                         +------+------+
                                | /api
                         +------v------+        +-------+
   CI, scripts --------> | api-gateway | -----> | Redis |  rate limits
   (X-Api-Key)           +------+------+        +-------+
                                |  JWT checked locally, identity forwarded
         +----------------+-----+----------+--------------------+
         |                |                |                    |
  +------v-------+ +------v-------+ +------v-----------+ +------v-------+
  | auth-service | | probe-engine | | analytics-service| | alert-engine |
  |   auth_db    | |   probe_db   | |   analytics_db   | |   alert_db   |
  +--------------+ +------+-------+ +---+---------+----+ +--+-------+---+
         ^                |             ^         |         ^       |
         |                | probe.results         | sla.burnrate    | SMTP
         |                | chain.results         |         |       v
         |                +-------------+---------+---------+    MailHog
         |                              |   Kafka
         |                              +-----------> alert.fired
         |                                            alert.resolved
         +---- member lookup for email -------------- notification.delivery_failed

  All services register with eureka-server and are scraped by Prometheus.
```

| Service | Port | Responsibility |
|---|---|---|
| eureka-server | 8761 | Service registry. The gateway and the alert engine resolve services through it. |
| api-gateway | 8080 | Single entry point. Validates RS256 tokens locally against the cached JWK set, authenticates API keys, rate-limits per key or user, strips client-supplied identity headers and forwards trusted ones. |
| auth-service | 8081 | Users (Argon2id password hashes), workspaces, members, API keys and token issuing. Failed logins are throttled at 10 per minute per account and per client address. |
| probe-engine | 8082 | Endpoint registry and Quartz-scheduled checks (clustered JDBC job store, so replicas share work). Chain probes extract values with JSONPath or headers and pass them to later steps. Publishes `probe.results` and `chain.results`. |
| analytics-service | 8083 | Stores results under a composite `(endpoint_id, timestamp)` index, serves latency percentiles and uptime, manages SLA policies, and computes multi-window burn rates every minute. Publishes `sla.burnrate`. |
| alert-engine | 8084 | Alert rules and their evaluation, the incident lifecycle, cascading suppression through a dependency graph in Redis, and email notification. Publishes `alert.fired`, `alert.resolved` and `notification.delivery_failed`. |
| console | 3000 | The web UI. |

### How a failure becomes an email

1. A Quartz trigger fires on one probe-engine replica. The check runs and the
   result goes to `probe.results`, keyed by endpoint id so one endpoint's
   results stay ordered.
2. analytics-service stores the result. Once a minute it recomputes each SLA
   policy's burn rate over one hour and five minutes. While both windows are
   above the threshold it publishes to `sla.burnrate`.
3. alert-engine reads both topics. For each matching rule it advances a
   per-rule counter of consecutive breaches with a conditional upsert that
   ignores replayed or out-of-order events. When the counter reaches the
   rule's `consecutiveChecks`, it opens an incident.
4. Before the incident is announced, the engine walks the endpoint's upstream
   dependencies in Redis. If any upstream already has an open incident, the
   new one is recorded as suppressed with a link to the root cause.
5. After the transaction commits, the incident is published to `alert.fired`
   and an email goes to every workspace member through Spring Mail. If
   delivery fails after retries, the failure is written to the incident
   timeline and published to `notification.delivery_failed`.
6. The first healthy result resolves the incident and publishes
   `alert.resolved`.

### Design decisions

- **One database per service.** No service reads another's tables, so each
  schema can change on its own. Data needed across services travels on Kafka.
  The one synchronous call is the alert engine fetching member emails from
  the auth service.
- **Tokens are validated at the edge only.** Downstream services trust the
  gateway's headers and are not reachable from outside the cluster (see the
  NetworkPolicies in `k8s/`). Membership travels in the token, so a
  workspace check needs no database round trip.
- **Idempotent consumers.** Results are deduplicated by a unique constraint.
  Rule state only moves forward in event time, and a partial unique index
  allows at most one open incident per rule. A redelivered or replayed message
  therefore changes nothing.
- **Resilience.** Every outbound HTTP call and Kafka send goes through a
  Resilience4j retry and circuit breaker. A Kafka send that still fails is
  counted in a metric and dropped rather than blocking the scheduler. Losing
  Redis turns suppression off (fail open) instead of losing alerts.
- **Burn rate over raw error rate.** Alerting on the speed at which the error
  budget is spent catches slow, steady failures that never cross a
  fixed error-rate line. The short window clears the alert soon after a
  recovery.

## Tech stack

- Java 21, Spring Boot 3.5, Spring Cloud 2025.0 (Gateway, Netflix Eureka,
  LoadBalancer)
- Apache Kafka, PostgreSQL 16 with Flyway, Redis 7
- Quartz (clustered), ShedLock, Resilience4j
- Micrometer with Prometheus, Grafana, structured ECS JSON logs under the
  `prod` profile
- JUnit 5, Mockito, AssertJ, Testcontainers
- React 18, TypeScript, Vite, Tailwind CSS, TanStack Query, Recharts, Vitest
- Docker multi-stage builds, Docker Compose, Kubernetes with Kustomize

## Repository layout

```
pulsegate-common/    shared error handling and gateway identity resolution
eureka-server/       service registry
api-gateway/         edge routing, authentication, rate limiting
auth-service/        users, workspaces, API keys, JWT issuing
probe-engine/        endpoints, scheduling, HTTP and chain probes
analytics-service/   results, trends, SLA policies, burn rate
alert-engine/        rules, incidents, suppression, notifications
pulsegate-ui/        web console
docker/              Compose stack, Prometheus and Grafana configuration
k8s/                 Kubernetes manifests
docs/api.md          REST and Kafka reference
```

## Running locally

Requirements: JDK 21, Maven 3.9, Node 20 or newer, Docker.

Start the infrastructure from the Compose file. Each database is published on
its own host port.

```
docker compose -f docker/docker-compose.yml up -d \
  zookeeper kafka redis mailhog auth-db probe-db analytics-db alert-db
```

Build once, then start each service in its own terminal, or from the IDE with
the same environment variables:

```
mvn -B install -DskipTests

java -jar eureka-server/target/eureka-server.jar
DB_PORT=5433 java -jar auth-service/target/auth-service.jar
DB_PORT=5434 PROBE_ALLOW_PRIVATE_TARGETS=true java -jar probe-engine/target/probe-engine.jar
DB_PORT=5435 java -jar analytics-service/target/analytics-service.jar
DB_PORT=5436 java -jar alert-engine/target/alert-engine.jar
java -jar api-gateway/target/api-gateway.jar
```

Then start the console:

```
cd pulsegate-ui
npm install
npm run dev
```

Open http://localhost:5173 and register. The Vite dev server proxies `/api`
to the gateway on 8080. Alert emails arrive in MailHog at
http://localhost:8025.

Without key files the auth service generates a signing key at startup and
logs a warning. That is fine for a single local instance: tokens just stop
working when it restarts. To keep a key across restarts, set
`JWT_PRIVATE_KEY_LOCATION` and `JWT_PUBLIC_KEY_LOCATION` to PEM files
(PKCS#8 private key, X.509 public key).

`PROBE_ALLOW_PRIVATE_TARGETS=true` lets you probe services on your own
machine. It is off by default because otherwise any user could make the
probe engine send requests into the internal network.

## Running with Docker Compose

```
docker compose -f docker/docker-compose.yml up --build
```

| URL | What |
|---|---|
| http://localhost:3000 | Console |
| http://localhost:8080 | Gateway |
| http://localhost:8761 | Eureka dashboard |
| http://localhost:8025 | MailHog |
| http://localhost:9090 | Prometheus |
| http://localhost:3001 | Grafana (admin / admin), with Prometheus already configured |

A one-shot `jwt-keys` container generates the signing key pair into a volume
on first start, so tokens survive restarts. Services start only once their
database, Kafka and Eureka report healthy. The first build takes several
minutes while Maven fills its cache.

## Running on Kubernetes

The manifests in `k8s/` target any cluster with an nginx ingress controller
and a default storage class. Every application service runs two replicas
behind a PodDisruptionBudget, with startup, liveness and readiness probes on
the Actuator health groups. Kafka is a three-broker KRaft StatefulSet. A
default-deny NetworkPolicy leaves only the gateway and console reachable from
the ingress controller.

```
# images, tagged as the manifests expect (load them into kind or push them
# to your registry)
for service in eureka-server api-gateway auth-service probe-engine analytics-service alert-engine; do
  docker build -f $service/Dockerfile -t pulsegate/$service:0.1.0 .
done
docker build -t pulsegate/console:0.1.0 pulsegate-ui

# signing key, shared by every auth-service replica
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out private.pem
openssl pkey -in private.pem -pubout -out public.pem
kubectl create namespace pulsegate
kubectl -n pulsegate create secret generic pulsegate-jwt --from-file=private.pem --from-file=public.pem

# edit k8s/secrets.yml and the host in k8s/ingress.yml first
kubectl apply -k k8s
```

## Tests

```
mvn verify                      # unit and integration tests
cd pulsegate-ui && npm test     # UI unit tests
```

Unit tests cover the core logic: burn-rate calculation, alert condition
evaluation, rule state transitions, incident lifecycle and suppression,
chain probe execution and extraction, and email composition and failure
handling. Integration tests use Testcontainers for PostgreSQL, Kafka and
Redis, and run the consumer pipelines end to end. They need a running Docker
daemon and are skipped without one.

### End-to-end scenario

`scripts/e2e.mjs` drives a running Compose stack through the gateway the way
a user would, and checks the result in each service and in MailHog:

```
PROBE_ALLOW_PRIVATE_TARGETS=true docker compose -f docker/docker-compose.yml up -d --build
node scripts/e2e.mjs
```

It registers a user and creates a workspace, two dependent endpoints and their
rules. Then it takes the upstream endpoint down and checks four things: the
incident opens, the result reaches analytics through Kafka, and an email
arrives. The fourth check is that the downstream incident is suppressed with
no email. After that, the scenario pushes an SLA policy into breach and waits
for the scheduled burn-rate job to open a second incident. It then recovers
the endpoint and checks the resolution and its email. Finally it runs a chain
probe that passes an extracted value between requests, and confirms that API
keys can read data but cannot mint keys.

## API documentation

The REST endpoints, error format and Kafka topic contracts are documented in
[docs/api.md](docs/api.md).

## Known limitations

- Kafka events are published after the database commit, not through a
  transactional outbox. A crash between the commit and the send loses that one
  event. For probe results that costs a single data point, since the next
  check produces a fresh one. An alert notification lost this way would need
  an outbox to fix.
- An email refused during an SMTP outage, including while the circuit breaker
  stays open afterwards (60 seconds), is not retried later. It is recorded on
  the incident timeline and published to `notification.delivery_failed`,
  which is where a redelivery worker would plug in.
- Suppression is decided when an incident opens. If a downstream endpoint
  fails before its upstream's incident exists, the downstream alert goes out.
  It is not suppressed afterwards.
- The dependency graph lives only in Redis, which runs with append-only
  persistence. Losing the Redis volume loses the graph, and it has to be
  re-entered.
- Compose runs Kafka with ZooKeeper, and Kubernetes runs it in KRaft mode. The
  services do not depend on either.
- The PostgreSQL StatefulSets are single primaries. Production use should
  swap them for an operator-managed cluster behind the same Service names.
- Primary keys are `BIGINT` identities and timestamps are `TIMESTAMPTZ`, rather
  than `SERIAL` and `TIMESTAMP`, so ids do not run out and instants keep their
  meaning across time zones. Alert rules are soft-deleted so that incidents
  keep a valid link to the rule that opened them.
