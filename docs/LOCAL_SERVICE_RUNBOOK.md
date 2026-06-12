# Local Service Runbook

If the frontend starts returning `503 Service Unavailable` for many `/api/proxy/...` requests, the usual cause is that one or more backend services are no longer registered in Eureka.

Use these scripts from the repo root:

```powershell
.\stop-local-services.ps1
.\start-local-services.ps1
```

Ports:

- `8761`: `discovery-server`
- `8080`: `api-gateway`
- `8081`: `core-service`
- `8082`: `iam-service`

Quick checks:

```powershell
Invoke-RestMethod http://localhost:8761/eureka/apps -Headers @{ Accept = "application/json" }
Invoke-RestMethod http://localhost:8080/actuator/health
```

If the browser console still shows an error like `getImageNode` from `onboarding.js`, that error does not come from the LauPhim codebase. It is caused by an external browser/onboarding script or extension injected into the page context.
