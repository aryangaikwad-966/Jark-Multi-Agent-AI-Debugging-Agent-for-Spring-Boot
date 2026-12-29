# security-bug-repo — seeded-bug fixture for the Jark benchmark

This directory is a **parse/inspect corpus for the benchmark dataset**
(`Backend/src/main/resources/evaluation/benchmark/multillm-scenarios.json`), not a
runnable application: there is no `@SpringBootApplication` class and it is
never booted by any test. The RAG indexer parses it with JavaParser and the
investigation agent reads it with read-only tools.

## Seeded defects (one per benchmark scenario)

| Scenario | Defect | File(s) |
| --- | --- | --- |
| sec-01 | `deleteUser` has no `@PreAuthorize` | `controller/UserController.java`, `config/SecurityConfig.java` |
| sec-02 | `/api/admin/**` open to any authenticated user | `config/SecurityConfig.java` |
| tx-01 | `createOrder` saves order + items with no `@Transactional` | `service/OrderService.java` |
| tx-02 | `processOrder` calls `this.updateStock()`, bypassing the proxy | `service/OrderService.java` |
| pay-01 / pay-02 / fix-01 | `charge` has no idempotency key or unique constraint | `controller/PaymentController.java`, `client/PaymentClient.java` |
| conc-01 | read-modify-write on stock, no `@Version` | `service/InventoryService.java`, `model/Product.java` |
| jpa-01 | LAZY `Order.items` iterated with `getItems().size()` (N+1) | `model/Order.java`, `service/OrderService.java` |
| jpa-02 | controller returns entity with lazy collection outside a transaction | `controller/OrderController.java`, `service/OrderService.java` |
| di-01 | `ServiceA` ↔ `ServiceB` circular field injection | `service/ServiceA.java`, `service/ServiceB.java` |
| cfg-01 | datasource URL hardcoded in `application.yml`, no prod profile | `src/main/resources/application.yml` |
| dep-01 | Jackson pinned to 2.12 against the Spring Boot 3.2 BOM (2.15) | `pom.xml` |
| err-01 | empty catch block in `AuditService.log` | `service/AuditService.java` |
| multi-01 | guest checkout rejects null principal + webhook reads the wrong signature header | `controller/GuestCheckoutController.java`, `controller/WebhookController.java` |

The two insufficient-evidence scenarios (`insuf-01`, `insuf-02`) reference no
fixture code by design — the correct outcome there is abstention, not a
diagnosis.

## Rules for editing this fixture

- Do not "fix" a seeded bug: the benchmark's ground truth depends on the bug
  being present. `AgentBenchmarkIntegrationTest` and the golden-path recording
  both rely on `deleteUser` missing `@PreAuthorize`.
- Do not boot this fixture: `ServiceA`/`ServiceB` circularly inject each
  other, so a Spring context would fail startup with
  `BeanCurrentlyInCreationException` — that is the di-01 scenario.
- If a scenario in `multillm-scenarios.json` gains or changes a
  `fixtureFiles` entry, `MultiLlmScenarioDatasetTest` enforces that the file
  exists and contains the named class — keep the JSON and this directory in
  sync.
