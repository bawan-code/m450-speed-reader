# LB2 – Person A handoff (status 2026-12-01)

Person A = focus area 1 **Datenbankverbindung** + chapter **Testumgebung**. Full plan: `docs/PLAN-LB2.md` §5.1 and §6.1.
Branch: `feature/a-db-connection-it` (pushed, **no PR yet**).

## Done

- **A1** `backend/src/test/java/bbzbl_it_m450/speedreader/integration/DatabaseConnectionIT.java`, T-001 … T-005.
  - T-003 / T-004 start a second Spring context with `SpringApplicationBuilder.run("--spring.datasource...")` (command-line args, because `properties()` loses to `application.properties`).
  - T-004 uses `localhost:1` (connection refused) – it checks "fails, doesn't hang", not the 2 s Hikari timeout itself.
  - T-005 uses its **own** MySQL container, pause/unpause via the Docker client.
- **Defect found by T-005** (committed red first, then fixed – plan §7):
  - `d385f7d` test commit: T-005 failed with `execution timed out after 15000 ms`. Stack trace: query stuck in `SocketInputStream.read` (Connector/J `readHeader`). Cause: the connection was used < 500 ms before, so Hikari reuses it without a check, and there is **no socket timeout** → the query waits forever while the DB is unreachable.
  - Defect class **3 (schwerer Mangel)**: requests hang indefinitely during a DB outage, no error to the user.
  - `419141a` fix: `spring.datasource.hikari.data-source-properties.socketTimeout=5000` in `application.properties`.
  - Re-test 01.12.2026: passed, class 0. The test expects Spring's `DataAccessException` (the timeout arrives as a communications error, not necessarily `DataAccessResourceFailureException`).
  - Side effect to mention in the document: any query longer than 5 s now fails (fine for our small queries).
- Local `.\mvnw.cmd verify` green: 113 unit tests, 8 ITs (3 smoke + 5 A).

## Results for the document (A2)

| ID | Ergebnis | Datum | Mängelklasse |
|---|---|---|---|
| T-001 | bestanden | 01.12.2026 | 0 |
| T-002 | bestanden | 01.12.2026 | 0 |
| T-003 | bestanden («Access denied for user 'test'@'172.17.0.1'») | 01.12.2026 | 0 |
| T-004 | bestanden («Communications link failure») | 01.12.2026 | 0 |
| T-005 | 1. Lauf: nicht bestanden (Timeout 15 s, Abfrage hängt) → Fix Socket-Timeout → Nachtest bestanden | 01.12.2026 | 3 → 0 |

## Next steps

1. **A2**: CI run on the pushed branch (GitHub Actions) – note the link. Screenshot of the green IntelliJ run of `DatabaseConnectionIT`; keep `backend/target/failsafe-reports/*DatabaseConnectionIT.txt`.
2. **A3** Testumgebung (weight 2): hardware (CPU/RAM/OS) of all 3 machines + `ubuntu-latest`; exact versions via `.\mvnw.cmd dependency:list` (Spring Boot 3.5.15, Java 21, HikariCP 6.3.3, Hibernate, Connector/J, Flyway, Testcontainers, JUnit 5), MySQL `9.7` image, Maven wrapper, Docker Desktop, IntelliJ; network (Testcontainers random localhost port); test data (tables emptied in `@BeforeEach`); diagram (plan §2).
3. **A4** chapters 3.1 (reason) and 5.1 (in/out of scope, 5 test tables + execution) in the shared document – drafts in `docs/PLAN-LB2.md` §5.1.
4. **A5** open PR (merge commit, not squash) → C reviews.
5. Review C's branch `feature/c-data-integrity-it`.

Note: `CLAUDE.md` still says Boot 4.1.2 / Java 25 – the pom is Boot 3.5.15 / Java 21.
