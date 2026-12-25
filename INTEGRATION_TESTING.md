# Home API integration and in-cluster smoke checks

## Automated endpoint integration suite

`HomeApiEndpointsIntegrationTest` exercises all 35 controller mappings through the Spring MVC stack, including JSON and Protobuf representations, query/path parameter binding, and error responses for malformed parameters and unsupported methods. Service and repository dependencies are mocked so each handler and argument delegation is verified without accessing or changing application data. The test profile uses an in-memory H2 database, a mocked audit client, and no external integrations.

Run the endpoint suite with:

```bash
./mvnw -Dmaven.test.skip=false -Dtest=HomeApiEndpointsIntegrationTest test
```

The Maven test-skip property is enabled by default in `pom.xml`, so include the explicit override above. These tests cover HTTP/controller integration rather than service-to-database behavior; business service logic remains covered by the focused unit tests.

## In-cluster read-only endpoint integration run

`src/main/java/com/alok/home/test/HomeApiReadOnlyIntegrationStartupRunner.java` runs with the opt-in `integration-readonly` profile. It starts the real API application in an isolated Job, verifies a read-only connection to the `home-stack` MySQL schema, then calls all 35 controller mappings over loopback HTTP. It exercises JSON and Protobuf responses, representative filters and path/query parameters, expected empty/not-found cases, malformed parameters, and an unsupported HTTP method. Actuator endpoints are skipped. Response bodies are discarded; output includes only endpoint/method/status results. The cache eviction check runs on the isolated Job instance, not the serving Deployment.

After the checks complete, the Job requests a short-lived `home_api_ro` client token from Home Auth for the `home-stack-email` audience and posts structured check data to `POST /home/email/send/integration-report`. Email-service renders the data with its Thymeleaf integration-report template and sends matching HTML and plain-text alternatives. The HTML uses the same styled report header, bordered tables, and metadata footer as the email-service integration report. Each executed check has its own row with the HTTP method, endpoint and parameters, expected status, actual status, and pass/fail result. Failure reports include the stage and exception type only; response bodies and exception messages are excluded. The email service's async sender returns acceptance before SMTP delivery is confirmed.

The report summarizes passed and failed checks with an overall percentage and the HTTP endpoint pass rate against the configured minimum. A separate skipped-tests table lists each excluded endpoint and its reason.

The Job uses the same `home-api-cofig/db-url` as the production API and reads database credentials from `home-api-integration-readonly-db` (`username` and `password`). By default, the runner rejects the MySQL `root` username; `home-api.integration-readonly.allow-root` defaults to `false`. The checked-in one-off Job explicitly sets `HOME_API_INTEGRATION_READONLY_ALLOW_ROOT=true`, matching the opt-in safeguard used by email-service integration checks. This permits the configured root username but does not reduce its database privileges: the run relies on Hikari read-only connections, performs read-oriented endpoint checks (plus an in-memory cache eviction), disables Flyway, and sets Hibernate DDL to `none`. Do not treat this as a database-level read-only account or use the opt-in for the serving Deployment. The overall run passes when at least `home-api.integration-readonly.minimum-pass-percentage` of non-actuator endpoint checks pass; it defaults to 90 and can be changed with `HOME_API_INTEGRATION_READONLY_MINIMUM_PASS_PERCENTAGE` (0-100). Individual endpoint failures remain visible in the report, and datasource safeguards remain a hard failure regardless of the percentage. Email token settings are in `application-integration-readonly.yml`: `email.url`, `email.token.issuer`, `email.token.url`, `email.token.scope`, and `email.token.audience`. The client ID and secret are read from `home-api-secrets` keys `application-key` and `application-secret`. The email service permits the `home_api_ro` role on `POST /send/integration-report`; normal `POST /send` remains limited to `ADMIN`, `LOCALHOST`, and `home_api_rw`. Deploy the email-service authorization change before running the Job so this role is accepted. Hibernate DDL is disabled and the endpoint checks exercise mappings against the live schema. Audit delivery is disabled for this Job. Do not reuse the production `mysql-secrets` credentials or a personal user token.

Build and publish the JVM integration image with the runner as `alokkusingh/home-api-service:api-integration-readonly`, then run the isolated Job:

```bash
docker buildx build --platform linux/arm64 -f Dockerfile.integration-readonly \
  --secret id=maven-settings,src="$HOME/.m2/settings.xml" \
  -t alokkusingh/home-api-service:api-integration-readonly --push .
JOB=$(kubectl -n home-stack create -f k8s/home-api-integration-readonly-job.yaml -o name)
kubectl -n home-stack wait --for=condition=complete "$JOB" --timeout=1800s
kubectl -n home-stack logs "$JOB"
```

The separate JVM image ensures the profile-gated runner is present; the production image is a GraalVM native image. The serving API Deployment is not modified. The Job expires after 24 hours; do not activate the profile on the serving Deployment.

## In-cluster smoke checks

`k8s/home-api-integration-smoke-job.yaml` defines an opt-in, one-off Kubernetes Job that checks the deployed `home-api-service` from inside the `home-stack` namespace. It makes only these unauthenticated `GET` requests and expects HTTP `200` from each:

| Check | Endpoint | Parameters | Expected result |
|---|---|---|---|
| Liveness probe | `/home/api/actuator/health/liveness` | None | HTTP 200 |
| Readiness probe | `/home/api/actuator/health/readiness` | None | HTTP 200 |
| OpenAPI document | `/home/api/v3/api-docs` | None | HTTP 200 |

The Job prints only the endpoint, HTTP status, and pass/fail result; it discards response bodies. It has no database, MQTT, audit, or application credentials, disables service-account token mounting, and sets `network/db-access: "false"`. The health probes are excluded from API auditing, but the OpenAPI request passes through the normal API audit interceptor and may create an `API_CALL` audit event. It does not exercise secured business endpoints or verify data-layer behavior, and is not a substitute for a full API integration test suite.

Run it only when the API Deployment is available:

```bash
JOB=$(kubectl -n home-stack create -f k8s/home-api-integration-smoke-job.yaml -o name)
kubectl -n home-stack wait --for=condition=complete "$JOB" --timeout=300s
kubectl -n home-stack logs "$JOB"
```

If the Job fails, inspect its logs and pod events with `kubectl -n home-stack logs "$JOB"` and `kubectl -n home-stack describe "$JOB"`. Completed Jobs expire after 24 hours. Creating this Job does not modify the serving Deployment.