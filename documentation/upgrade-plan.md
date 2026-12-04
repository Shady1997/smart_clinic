# Dependency upgrade plan: frontend and backend (December 2026)

**Goal:** every package on its latest stable version, without regressions. Security fixes go first, big framework jumps come later, and each phase is a separate branch that must pass the full test suite before the next one starts.

**Where the version numbers come from:**
- **Frontend:** "latest" was read from the npm registry on 2026-12-04 (`npm outdated`, `npm audit`).
- **Backend:** Maven Central couldn't be reached from the environment where this plan was written. Backend targets are therefore given as *release lines*. Confirm the exact newest patch with `mvn versions:display-dependency-updates` (step B0) before upgrading.

---

## Status (2026-12-04): every package moved to its latest version in one go

The team ran "Option B", the all-at-once upgrade. Resulting versions:
- **Frontend:** React 19.3, MUI 9.6, React Router 7.18, TypeScript 7.0, Vite 8.4, Vitest 5.1, zod 4.6, i18next 27 and react-i18next 18, axios 1.22, jsdom 31, Node 24.
- **Backend:** Spring Boot **4.2.0** (Spring Framework 7.1, Security 7.2, Jackson 3.1, JUnit 6.1), Java **25**, Testcontainers **2.0.5**, springdoc 3.x, logstash encoder 9.0, PDFBox 3.0.8, AWS SDK 2.59.

Code changes made for this:

| Area | Change |
|---|---|
| TypeScript 7 | `baseUrl` removed from `tsconfig.json`; `paths` now relative (`./src/*`) |
| Vite 8 / Vitest 5 | Test settings moved to `vitest.config.ts`; `import.meta.dirname` instead of `__dirname` |
| MUI 9 | `inputProps`/`InputProps`/`InputLabelProps`/`SelectProps` → `slotProps.htmlInput/input/inputLabel/select` (75 places); `PaperProps` and `primaryTypographyProps` → `slotProps`; Stack `alignItems`/`flexWrap`/`gap` props → `sx`; icons `DeleteOutline` → `DeleteOutlineOutlined` and `CheckCircleOutline` → `CheckCircleOutlineOutlined`; Autocomplete `renderInput` merges `params.slotProps` |
| React 19 | `JSX` type imported from `react` |
| i18next 27 | Safety-alert helper typed with `TFunction` |
| zod 4 | `z.string().email()` → `z.email()` |
| jsdom 31 | Tests define `window.matchMedia` themselves |
| Spring Boot 4 | `spring-boot-starter-web` → `spring-boot-starter-webmvc`; test starters `spring-boot-starter-webmvc-test` and `spring-boot-starter-security-test`; `@AutoConfigureMockMvc` now in `org.springframework.boot.webmvc.test.autoconfigure`; Mongo connection setting also given as `spring.mongodb.uri` |
| Jackson 3 | `com.fasterxml.jackson.databind` → `tools.jackson.databind` (annotations unchanged); reading text from JSON trees goes through `common/Json.text()` so missing fields still give the default (payment webhooks, AI responses); lenient plan parsing uses an `ObjectReader`; the `write-dates-as-timestamps` setting was removed (Jackson 3 writes ISO dates by default) |
| Spring Security 7 | Permissions-Policy header written with `StaticHeadersWriter` |
| Actuator (Boot 4 moved the health classes) | The admin System page pings MongoDB and Redis directly |
| Testcontainers 2 | Artifacts `testcontainers-junit-jupiter` and `testcontainers-mongodb`; `org.testcontainers.mongodb.MongoDBContainer` |
| Images | `maven:3.9-eclipse-temurin-25`, `eclipse-temurin:25-jre`, `node:24-alpine` |

**Verified in this environment:**
- Frontend: type check, 48 tests and production build all pass.
- Frontend: the built app was opened in a real browser in English and Arabic (RTL) with no runtime errors.

**Not yet verified:** the backend could not be compiled here, because Maven Central is not reachable. Run `docker compose -f docker-compose.test.yml run --rm backend-tests` and fix whatever it reports. The rest of this document is the original phased plan; the phases are now done at once, but the smoke test in section 4 still applies.

## 0. Why the last test run failed (fixed, not a code problem)

| Result | Meaning |
|---|---|
| Unit tests: **93 / 93 passed** | Includes the new tests (multi-clinic, OpenAI provider, notification settings, midnight hours) |
| Integration tests: **72 errors, 0 assertion failures** | Not a single test check failed. All errors were the same setup error |

**Cause:**
1. Testcontainers downloads its helper image `testcontainers/ryuk:0.9.0` before starting MongoDB and Redis. On this connection the download ran at **138 KB/s**.
2. Testcontainers gives up after **2 minutes per image**, or after **30 seconds without progress**. The image did finish downloading after 74 s, but the 30-second no-progress guard had already aborted it.
3. The shared base class `IntegrationTestBase` therefore couldn't start, so every integration test class failed with `NoClassDefFoundError: Could not initialize class …IntegrationTestBase`.

**Fix (included in this version):**
- `src/test/resources/testcontainers.properties` sets `pull.timeout=900` and `pull.pause.timeout=300`. The same values are passed as environment variables in `docker-compose.test.yml`.
- `docker-compose.test.yml` now has Docker download `mongo:7.0` and `redis:7.4-alpine` before Maven starts, with no time limit.
- On a very slow line you can also download the images manually once, then run the tests:
  ```bash
  docker pull testcontainers/ryuk:0.9.0 && docker pull mongo:7.0 && docker pull redis:7.4-alpine
  docker compose -f docker-compose.test.yml run --rm backend-tests
  ```

---

## 1. Current state

### Frontend: known vulnerabilities in current versions (`npm audit`)

| Severity | Package (current) | Fixed in |
|---|---|---|
| critical | vitest 2.1.4 (via tinypool) — dev only | vitest ≥ 2.1.9 / 5.x |
| high | axios 1.7.7 (header injection, prototype pollution) | 1.22.0 |
| high | react-router-dom 6.28.0 (+ @remix-run/router) | 6.30.6 / 7.18.7 |
| high | zod 3.23.8 (memory exhaustion) | 4.6.6+ (only 4.x) |
| high | vite 5.4.10 (dev server) — dev only | 5.4.21 / 8.x |
| moderate | i18next 23.16.4 (DoS) | 26.3.4+ (only 26/27) |
| moderate | esbuild (via vite) — dev only | with vite |

That's 6 issues in packages shipped to users (5 high) and 11 in total.

### Frontend: current → latest stable

| Package | Current | Latest | Type of jump |
|---|---|---|---|
| react, react-dom | 18.3.1 | 19.3.1 | major |
| @types/react / -dom | 18.3.x | 19.3.x | major |
| @mui/material, @mui/icons-material | 6.1.6 | 9.6.0 | 3 majors |
| @emotion/react / styled / cache | 11.13.x | 11.14.x | minor |
| react-router-dom | 6.28.0 | 7.18.7 (package becomes `react-router`) | major |
| @tanstack/react-query | 5.59.20 | 5.108.4 | minor |
| react-hook-form | 7.53.2 | 7.92.0 | minor |
| @hookform/resolvers | 3.9.1 | 7.0.10 | 4 majors |
| zod | 3.23.8 | 4.6.7 | major |
| i18next | 23.16.4 | 27.2.11 | 4 majors |
| react-i18next | 15.1.0 | 18.0.3 | 3 majors |
| axios | 1.7.7 | 1.22.0 | minor |
| @stomp/stompjs | 7.0.0 | 7.5.0 | minor |
| stylis | 4.3.4 | 4.4.0 | minor |
| @fontsource/ibm-plex-sans-arabic | 5.1.0 | 5.3.0 | minor |
| typescript | 5.6.3 | 7.0.2 | 2 majors (7 = new native compiler) |
| vite | 5.4.10 | 8.4.1 | 3 majors |
| @vitejs/plugin-react | 4.3.3 | 6.3.1 (needs vite 8) | 2 majors |
| vitest | 2.1.4 | 5.1.2 (needs vite ≥ 6.4, Node ≥ 22.12) | 3 majors |
| jsdom | 25.0.1 | 31.0.1 (needs Node ≥ 22.22.2 / 24.15) | 6 majors |
| @testing-library/react | 16.0.1 | 16.3.3 | minor |
| @testing-library/jest-dom | 6.6.3 | 8.0.0 | 2 majors |
| @types/node | 22.9.0 | 26.6.11 (use the line matching the Node version you run) | — |
| Node (Docker images) | 22 | 24 LTS (or newer LTS if released) | major |

### Backend: current → target release line (confirm exact patch on Maven Central)

| Component | Current | Target | Notes |
|---|---|---|---|
| Java | 21 | 25 LTS | Lombok ≥ 1.18.40 required for JDK 25 |
| Spring Boot | 3.3.5 | Step 1: latest **3.5.x**. Step 2: latest **4.x** | 3.3 is out of open-source support. 4.x = Spring Framework 7, Security 7, Jackson 3 |
| Testcontainers | 1.20.3 | 1.21.x (with Boot 3.5), then **2.x** (with Boot 4) | 1.21+ speaks Docker 29's API, so the `DOCKER_API_VERSION` workaround can go |
| springdoc-openapi | 2.6.0 | 2.8.x (Boot 3.5), then 3.x (Boot 4) | |
| jjwt | 0.12.6 | latest 0.12/0.13 | |
| Apache PDFBox | 3.0.3 | latest 3.0.x | |
| AWS SDK v2 (S3) | 2.28.0 | latest 2.x | |
| logstash-logback-encoder | 8.0 | latest (Jackson 3-compatible release for Boot 4) | |
| Lombok | 1.18.42 | latest | |
| Maven build image | maven:3.9.9-temurin-21 | latest maven:3.9-temurin-25 | |
| Runtime image | eclipse-temurin:21-jre | eclipse-temurin:25-jre | |

### Infrastructure images

| Image | Current | Target | Notes |
|---|---|---|---|
| mongo | 7.0 | 8.0 (latest 8.x) | Upgrade data one major at a time: set `featureCompatibilityVersion` after the switch, and take a backup first |
| redis | 7.4-alpine | 7.4 (latest patch), or **Valkey 8** | Redis 8 changed license (AGPL/SSPL/RSAL). Valkey is the BSD fork; we only use it for rate limits |
| nginx | 1.27-alpine | latest stable 1.x | |
| caddy | 2.8 | latest 2.x | |
| clamav | 1.4 | latest LTS 1.x | |
| mailpit | v1.20 | latest v1.x | |
| node (build) | 22-alpine | 24-alpine (LTS) | |
| prometheus / grafana | v2.54 / 11.2 | v3.x / latest 12.x | Prometheus 3 has config changes; check `alerts.yml` |
| ollama | 0.5.7 | latest | |

---

## 2. Order of work

Each phase gets its own branch and pull request:
1. Upgrade.
2. Run `docker compose -f docker-compose.test.yml run --rm backend-tests` **and** `run --rm frontend-tests`.
3. Do the manual smoke test (section 4).
4. Merge and tag.

If anything fails, revert that branch only.

### Frontend

**F1. Security and minor updates, no code changes expected (½ day).**
- axios 1.22.0
- react-router-dom 6.30.6 (stays on 6.x)
- vite 5.4.21 and vitest 2.1.9 (stay on their majors)
- @tanstack/react-query 5.108.x, react-hook-form 7.92.x, @stomp/stompjs 7.5.x
- emotion 11.14.x, stylis 4.4.x, fontsource 5.3.x
- testing-library minors, @types/node 22.x latest

This clears the axios, router, vite and vitest advisories.

**F2. Validation and translations, which clears the zod and i18next advisories (1–2 days).**
- zod 3 → 4 and @hookform/resolvers → latest (supports zod 4):
  - review the schemas in `RegisterPage`, `LoginPage`, `OnboardingPage` and patient forms;
  - `z.string().email()` becomes `z.email()`;
  - error-message options and `.optional().or(z.literal(''))` patterns may need adjusting.
- i18next 23 → 27 and react-i18next 15 → 18:
  - check the init options in `localization/i18n.ts`;
  - check pluralization and interpolation output;
  - the translation-coverage tests guard the keys.

**F3. Toolchain and Node (1–2 days). Must land before F4, because vitest 5 and jsdom 31 need it.**
- Node 22 → 24 LTS in `frontend/web/Dockerfile` and `docker-compose.test.yml`
- vite 5 → 8 and @vitejs/plugin-react → 6:
  - review `vite.config.ts` (Vite 8 uses Rolldown);
  - check the dev-server proxy and the `@` alias;
  - check build output sizes.
- vitest 2 → 5 and jsdom 25 → 31:
  - review the `test` block in `vite.config.ts`;
  - check `vi.mock` hoisting and top-level `await import` in the tests;
  - check `tests/setup.ts`.
- @testing-library/jest-dom → 8
- TypeScript → 5.9 first, then the latest **6.x**. Move to **7.x** (the native compiler) only after `tsc` runs with zero deprecation warnings under 6.x; TS 7 turns those deprecations into errors (for example `baseUrl` and old module-resolution modes).

**F4. React and UI frameworks, the biggest change (3–5 days).**
- React 18 → 19 with @types/react 19:
  - `ref` is now an ordinary prop;
  - `forwardRef` is no longer needed;
  - stricter types for `useRef`;
  - removed legacy APIs.
- MUI 6 → 7 → 8 → 9, one major at a time, following each version's migration guide:
  - `Grid` / `Grid2` rename;
  - removal of deep imports;
  - changed theme and `sx` typing;
  - icons package renames.
  - Check RTL (stylis-plugin-rtl) and dark mode on every screen.
- react-router-dom 6 → `react-router` 7:
  - first switch on the v7 "future flags" on 6.30 and fix the warnings (these warnings already show in the test output);
  - then change the imports from `react-router-dom` to `react-router`;
  - `createBrowserRouter` stays.

### Backend

**B0. Find exact versions (1 hour).**
Run `mvn versions:display-dependency-updates versions:display-plugin-updates` and fill in the exact patches in the table above.

**B1. Spring Boot 3.3 → latest 3.5.x, with Testcontainers 1.21.x, springdoc 2.8.x and the latest libraries (1 day).**
- Mostly drop-in.
- Fix deprecation warnings: `@MockBean` → `@MockitoBean`, plus Spring Security 6.5 deprecations.
- Remove the `docker-java.properties` / `DOCKER_API_VERSION` workaround once Testcontainers ≥ 1.21 is in.

**B2. Java 21 → 25 (½ day).**
- Update `java.version`, the Maven image and the runtime image to Temurin 25, and Lombok to the latest.
- Run the full suite; watch for `--add-opens` warnings and for Mockito inline-mock agent warnings.

**B3. Spring Boot 3.5 → 4.x, the biggest change (3–5 days).**
- **Starters:** renamed or split per module, for example `spring-boot-starter-web` → `spring-boot-starter-webmvc`, and each module gets its own test starter. Update the `pom.xml`.
- **Jackson 3:**
  - `com.fasterxml.jackson.databind.*` → `tools.jackson.databind.*` (annotations stay in `com.fasterxml.jackson.annotation`);
  - `ObjectMapper` is configured through `JsonMapper.builder()`;
  - affected: `AnthropicProvider`, `OpenAiCompatibleProvider`, `PaymobGateway`, `StripeGateway`, `PlanCatalog`, the webhook parsing and the tests that inject `ObjectMapper`.
- **Spring Security 7:**
  - review `SecurityConfig` (headers DSL, CORS, `permissionsPolicy`);
  - review method security and WebSocket security in `RealtimeAuthInterceptor`.
- **Test packages:** `@AutoConfigureMockMvc` and other test auto-configuration annotations moved packages. Update the imports in `IntegrationTestBase`.
- **Testcontainers 2.x:**
  - artifacts renamed (`testcontainers-mongodb`, `testcontainers-junit-jupiter`);
  - `MongoDBContainer` moved to `org.testcontainers.mongodb`.
- **Other:**
  - springdoc 3.x;
  - the logstash encoder release that supports Jackson 3;
  - Spring Data MongoDB: Java driver 5.x — check `MongoTemplate` usages and index creation;
  - `@ConditionalOnProperty` is repeatable in 4.x, so the AI provider conditions could be simplified back from `@ConditionalOnExpression` (optional).
- **Check configuration keys:** `spring.jackson.*`, `management.*`, `spring.data.redis.*`.

**B4. Infrastructure images (1 day, separate pull request).**
- **Order:**
  1. nginx, caddy, mailpit, clamav and ollama (low risk);
  2. MongoDB 7 → 8, with a backup and a restore drill first;
  3. Redis 7.4 patch, or Valkey;
  4. Prometheus 3 and Grafana.
- **MongoDB 7 → 8 steps:**
  1. Take a backup (`tunnel.sh backup` / `deploy/oracle/backup.sh`).
  2. Switch the image.
  3. Start and check the app.
  4. Run `db.adminCommand({ setFeatureCompatibilityVersion: "8.0", confirm: true })`.

---

## 3. Effort and risk

| Phase | Effort | Risk | Why |
|---|---|---|---|
| F1 | ½ day | low | Same major versions; clears most advisories |
| F2 | 1–2 days | medium | Form validation messages and translations visible to users |
| F3 | 1–2 days | medium | Build and test tooling only; no runtime behaviour change |
| F4 | 3–5 days | high | Every screen (MUI and React); needs a full visual check in Arabic RTL and English |
| B1 + B2 | 1½ days | low–medium | Well-trodden upgrades |
| B3 | 3–5 days | high | Jackson 3 and Security 7 touch payments, webhooks and AI parsing; the integration tests are the safety net |
| B4 | 1 day | medium | Database version change needs a backup and restore drill |

The total is about 2–3 weeks for one developer. F1 and B1 can start immediately and in parallel.

---

## 4. Smoke test after every phase (about 20 minutes)

Run it in Arabic and in English, on desktop and on a phone, through the ngrok address:

1. Register a doctor, set up the practice, add a second clinic and switch to it.
2. Set working hours (including until 12:00 AM), consultation fee and online prepayment.
3. Register a patient, show the code, and connect it at the clinic.
4. As the patient, book online, pay on the sandbox page, and see the appointment confirmed. Try a declined card as well.
5. Run an urgent chat: pay, exchange messages both ways with a photo, then close it with a summary.
6. Run a visit: vitals, diagnosis, prescription with an allergy alert, finalize, and print.
7. Upload a document and check virus scan, OCR text and download on the phone.
8. Use the AI assistant (demo or Ollama) and the follow-up check-in with the warning-sign path.
9. Emails appear in Mailpit (or Gmail). Downloading your data works, and so does requesting and then cancelling account deletion.
10. Check the admin portal pages.

## 5. Keeping current afterwards

- Turn on Dependabot or Renovate for `npm`, `maven` and `docker` with weekly batches, and auto-merge patch updates when CI is green.
- Add `npm audit --omit=dev --audit-level=high` and OWASP dependency-check (or `mvn org.owasp:dependency-check-maven:check`) to CI so new advisories fail the build.
- Review major versions every quarter, using this document as the template.
