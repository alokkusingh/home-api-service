# Home API in-cluster smoke checks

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