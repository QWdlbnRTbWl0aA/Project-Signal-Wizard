# ADR-0006: Gateway Integration

## Status

Accepted

## Context

Phase 1 is moving from Gateway infrastructure work into integration with real application endpoints.

The Gateway already owns the external HTTP boundary. Internal services are called through Feign and return normal internal HTTP responses.

The Gateway should not duplicate business response DTOs or become coupled to the response models of internal services when no transformation is required.

At the same time, internal service failures may contain technical or sensitive information that must never be returned directly to the client.

The integration strategy therefore needs a clear distinction between successful responses and error responses, with one request-finalization mechanism for both.

[ADR-0005](adr_005_Replace_the_WebFlux_Gateway_with_a_Servlet-Based_Gateway.md) establishes the Gateway filter's ownership of the final HTTP response. Exception translation may happen in several components; this ADR clarifies how their outcomes converge on that boundary.

## Decision

For successful requests, the Gateway will act as a relay.

The internal service response will be treated as an opaque payload. The Gateway will forward the response status, approved headers, and body without interpreting or mapping the business JSON structure.

For failed requests, the Gateway will not relay the internal error response directly.

Within MVC, `ControllerAdvice` may classify failures and select the appropriate HTTP status and safe client-facing message. Other components may catch, classify, wrap, translate or enrich exceptions within their own areas of responsibility.

Detailed failure information will be retained for technical logging and incident handling, while the client will receive a controlled generic error message appropriate to the error category.

`RequestContext` carries the processing outcome, diagnostic information and relevant alerts through the request lifecycle. The Gateway filter owns request finalization: writing the client response, logging, alert handling and incident escalation. It may delegate those responsibilities to dedicated components while retaining ownership of the finalization mechanism.

Exception handling in the filter is a defensive fallback for unhandled failures and safe error disclosure. It does not replace `ControllerAdvice` or require all exception translation to occur in the filter. The objective is centralized request finalization and consistent error disclosure, not centralized exception translation.

## Resolved Decisions

### 1. Successful Responses

Successful internal service responses will be handled as relay responses.

The Gateway does not need service-specific response DTOs when it does not inspect or transform the payload.

The expected flow is:

```text
Client
→ Gateway
→ Feign
→ Internal service
→ HTTP success response
→ RequestContext receives the outcome
→ Gateway filter finalizes the request
→ Client
```

The Gateway may copy:

* HTTP status;
* approved response headers;
* response body.

The response body may remain an opaque JSON string.

Business payload structure remains owned by the internal service.

### 2. Gateway Coupling to Business DTOs

The Gateway will not define or depend on business response DTOs solely for forwarding successful responses.

A typed response model should only be introduced in the Gateway if the Gateway later needs to:

* inspect business fields;
* transform the payload;
* combine responses;
* perform policy decisions based on response content;
* remove or add business fields.

Until such a requirement exists, opaque payload relay is preferred.

### 3. Error Responses

Internal error responses will not be forwarded directly to external clients.

`ControllerAdvice` may translate internal failures into a controlled status and safe message carried by `RequestContext`. The Gateway filter uses that outcome when writing the external response.

Example:

```text
Internal service:
Wrong password
Password fingerprint: ...

ControllerAdvice selects the safe outcome:
Authentication failure

RequestContext retains diagnostics:
Wrong password
Password fingerprint: ...

Gateway filter finalization:
Write the safe client response
Log and handle alerts/incidents using the retained diagnostics
```

The client-facing response must contain only information intentionally approved for external disclosure.

Detailed internal information remains available to technical logging and incident handling.

### 4. Error Disclosure Boundary

Within MVC, `ControllerAdvice` decides which status and message are appropriate for external disclosure during failure handling.

Its responsibilities include:

* classifying the error;
* selecting the client-facing status;
* selecting a safe generic client message;
* preserving detailed internal information for logging;
* preventing accidental exposure of credentials, internal implementation details, stack traces, database errors, connector details, or other sensitive diagnostics.

It records that outcome in `RequestContext`; it does not own the final HTTP response or independently finalize logging, alerts or incidents. Components outside MVC must apply the same safe-disclosure policy when classifying their failures and hand the outcome to the shared finalization mechanism.

### 5. Internal Service Responses

Internal services continue to behave as normal HTTP services toward the Gateway.

They may return structured success responses and detailed internal failures through their Feign-facing HTTP interface.

The restriction described in this ADR applies to what the Gateway exposes externally, not to the internal HTTP communication between services.

### 6. Response Headers

The Gateway will not blindly forward all internal response headers.

Only headers intentionally approved for external forwarding will be copied to the client response.

Internal, infrastructure-specific, security-sensitive, and hop-by-hop headers must remain internal.

### 7. RequestContext as the Outcome Carrier

`RequestContext` carries the outcome throughout processing, including client-facing status and message, internal diagnostic information and relevant alerts.

Components enrich the context within their responsibilities. A failure that has been handled and classified does not need to be rethrown for the filter to finalize it, or translated again merely because finalization happens in the filter.

### 8. Gateway Filter Finalization

All outcomes that reach the application request boundary must converge on the Gateway filter's request-finalization mechanism, whether processing succeeds or fails.

The filter owns:

* writing the final client response from the processing outcome;
* technical request logging;
* alert handling;
* incident escalation according to the applicable policy.

Dedicated collaborators may implement these responsibilities. Central ownership does not require placing all finalization code inside the filter itself. Internal components must not create independent response-writing or finalization paths.

### 9. Defensive Handling and Failures Outside MVC

The filter retains defensive exception handling to prevent uncaught failures and accidental disclosure of internal information. This fallback complements handling within MVC and other components.

A specific exception may therefore be handled by `ControllerAdvice` and also have defensive handling in the filter. For example, an unknown-route failure resolved within MVC and an equivalent failure escaping to the filter should produce a consistent safe outcome and use the same request finalizer. Their handlers operate at different boundaries; their coexistence is intentional.

Future components, such as security filters, may encounter failures outside the MVC boundary. They may classify or enrich those failures within their responsibility, but must make the outcome available through `RequestContext` to the same finalization mechanism. Their failures must not require MVC participation or introduce a separate client-response, logging or incident-escalation path.

## Consequences

### Positive

* The Gateway remains independent of internal business response models.
* Internal services retain ownership of their API payload structure.
* Successful request handling remains simple and low-coupling.
* Business DTO changes do not automatically require Gateway changes.
* Request finalization has one owner regardless of where processing succeeds or fails.
* Exception translation can remain close to the component responsible for the failure while client-facing disclosure stays consistent.
* Detailed technical diagnostics can be retained without exposing them to clients.
* Sensitive internal failure information is less likely to leak through external responses.

### Risks

* Opaque relay means the Gateway cannot validate successful business payload semantics.
* Header forwarding requires an explicit allowlist or equivalent policy.
* Error classification across `ControllerAdvice`, other components and defensive filter handling must remain consistent as new failure types are introduced.
* Components that commit a response or independently finalize logging and incidents can bypass the shared mechanism.
* The filter may accumulate too many responsibilities unless finalization work is delegated through clear contracts.
* Overly generic client errors may reduce usability if external error categories are defined too broadly.
* Overly detailed client errors may expose internal or sensitive information.
* If the Gateway later needs business-aware response transformation, typed response contracts may need to be introduced at that time.
