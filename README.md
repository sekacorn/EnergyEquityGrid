# EnergyEquityGrid

**Mission:** EnergyEquityGrid is free, inspectable software for energy-equity research and planning. It helps nonprofits, universities, researchers, students, and public-interest teams reduce software costs by giving them a self-hosted tool for uploading local energy data, exploring infrastructure context, generating planning estimates, and coordinating community energy work.

## Before using real data

The account service checks identity for privacy requests, and the user interface supports keyboard review before deletion. The analysis services keep location coordinates and question text out of routine request logs. The public SSO exchange rejects unverified identities until a trusted provider is integrated.

Set `POSTGRES_PASSWORD` and a shared random `JWT_SECRET` of at least 64 UTF-8 bytes before starting Compose. Set `VITE_PRIVACY_NOTICE_URL` to an HTTPS policy page when building the frontend. For the local mock server with Vite development mode only, point `VITE_API_AUTH`, `VITE_API_AI` and `VITE_API_INTEGRATOR` at `http://127.0.0.1:8090`. Review the V4 migration and the daily deletion schedule before upgrading.

Use the [release and deployment review](docs/RELEASE_REVIEW.md) to check Section 508, WCAG 2.1 AA, NIST CSF 2.0, GDPR and EU Cyber Resilience Act applicability. The [component workflow](.github/workflows/component-review.yml) creates a source SBOM and reports advisory matches. Record manual test results and resolve deployment risks before release. These safeguards do not establish certification.

### Dependency review

Both Java services now verify tokens with Spring Security JOSE and Nimbus while retaining HS512 and the existing 64-byte minimum key length. The Python services use PyTorch 2.16.0 and GeoPandas 1.2.1. The frontend upgrades the HTML sanitizer, React Router and Vite. Run `npm ci`, `npm test -- --run --no-file-parallelism` and `npm run build` in `frontend/`. The tests include the formatting rules for chat and troubleshooting responses.

The January 1, 2027 review reduced high and critical advisory matches in the source inventory from 25 to 0. Recheck the [component workflow](.github/workflows/component-review.yml) for newer results and scan the built artifacts and deployment images separately.

## Screenshots

### Home page

![EnergyEquityGrid home page with links to start an analysis or ask the AI assistant](screenshot-01.png)

### Demo analysis

The `demo.admin` account runs an analysis for a sample community of 12,000 people. The [local mock server](mock-server.mjs) returns a demand estimate of 2,160 kW and three options to compare.

![Signed-in analysis showing mock energy demand and recommendations for solar, a microgrid and grid expansion](screenshot-02.png)

<details>
<summary>3D visualization and collaboration screenshots</summary>

![3D energy grid visualization with solar, wind, and hydro markers](screenshot-03.png)

![Collaboration room with shared planning feed and session controls](screenshot-04.png)

</details>

## The Problem

Energy access, clean-energy planning, and infrastructure research often require software that is expensive, closed, or difficult to adapt. Public-interest groups may need to compare renewable options, prepare community datasets, review infrastructure gaps, and document planning decisions, but commercial tools can put those workflows behind licensing fees, usage limits, vendor lock-in, or opaque hosted systems.

This is especially hard for:

- Nonprofits working with limited technology budgets.
- University labs and student teams that need reproducible tools for coursework or research.
- Researchers who need to inspect assumptions, data flows, and model behavior.
- Community and public-interest teams that need practical planning software without giving up control of their data.

EnergyEquityGrid addresses cost, access, workflow, privacy, and infrastructure concerns by providing a full-stack application that can be cloned, run locally, inspected, modified, and deployed by the organizations using it.

## What This Solves

EnergyEquityGrid gives users a working starting point for community energy analysis instead of a paid black-box platform.

It helps teams:

- Upload energy, community, and infrastructure datasets in CSV, JSON, or GeoJSON formats.
- Store and query uploaded datasets in PostgreSQL through Spring Boot services.
- Review nearby energy, community, and infrastructure records by location and radius.
- Generate planning estimates for energy demand and possible renewable solutions.
- Explore sample renewable-energy points in an interactive 3D viewer.
- Ask plain-language questions about solar, wind, microgrids, grid expansion, and troubleshooting.
- Coordinate shared planning notes in WebSocket collaboration rooms.
- Run the stack locally with Docker Compose instead of depending on a proprietary hosted service.
- Inspect the code, tests, migrations, API behavior, and deployment configuration.

The project is not a substitute for engineering review, utility interconnection studies, legal compliance review, or final capital planning. It is a practical research and planning tool that lowers the cost of early analysis and makes the software assumptions visible.

## Who It Is For

- **Nonprofits** that need low-cost tools for energy access, resilience, climate, housing, public health, or community infrastructure work.
- **Universities** that need a teachable, modifiable full-stack platform for clean-energy, data, policy, or civic technology courses.
- **Researchers** who need source-accessible software for experiments, prototypes, reproducible analysis, or grant-funded public-interest work.
- **Students** learning energy systems, data visualization, AI-assisted analysis, privacy-aware application design, or full-stack engineering.
- **Public-interest teams** working on community energy planning, infrastructure mapping, environmental justice, disaster resilience, or public service delivery.
- **Local governments, civic technologists, and community planners** who need a starting point they can adapt for local data and local constraints.

## Free / Low-Cost Use

This repository is licensed under the [Apache License 2.0](LICENSE).

Based on the license included in this repo, users may use, reproduce, modify, prepare derivative works, publicly display, publicly perform, sublicense, and distribute the software in source or object form under the Apache 2.0 terms. The license also includes a patent grant from contributors. If you redistribute the work or modified versions, you must comply with the license conditions, including providing a copy of the license, marking modified files, and retaining required copyright, patent, trademark, and attribution notices.

The license does not provide warranties, and the software is provided "AS IS."

For eligible nonprofits, universities, researchers, students, and public-interest groups, practical low-cost use can look like this:

```bash
git clone https://github.com/sekacorn/EnergyEquityGrid.git
cd EnergyEquityGrid
cp .env.example .env
# Set POSTGRES_PASSWORD and JWT_SECRET in .env before starting
docker-compose up --build
```

You can also fork the repository, change the code for your local workflow, and deploy your own copy, subject to the Apache 2.0 license terms.

No project contact email is listed in the repository files.

## What Is Included

Current repository contents include:

- **React frontend:** Vite, React Router, Tailwind CSS, reusable components, and pages for Home, Analyze, Explore 3D, Collaborate, Troubleshoot, Login, and Privacy.
- **Data upload workflow:** Frontend validation for CSV, JSON, and GeoJSON files up to 100 MB, with upload types for energy, community, and infrastructure data.
- **Data integration API:** A Spring Boot service that parses uploaded files, stores records with JPA repositories, and exposes an integrated location/radius query.
- **AI gateway:** Backend-owned `/api/ai/*` routes that forward prediction, query, and troubleshooting requests to internal Python services.
- **Energy prediction service:** A FastAPI and PyTorch service that accepts location, population, grid access, current demand, and energy preference inputs, then returns predicted demand, confidence, solution types, estimated capacity, rough cost ranges, and implementation time ranges.
- **Planning guidance service:** A FastAPI service with built-in guidance for solar, wind, microgrids, grid expansion, and common workflow troubleshooting. This is deterministic guidance logic, not an external hosted LLM integration.
- **3D visualization:** A Three.js/@react-three/fiber viewer with sample solar and wind points, orbit controls, markers scaled by potential, and a text table alternative.
- **Collaboration rooms:** WebSocket-based shared sessions with participants, live planning notes, annotations, reconnect behavior, and in-memory room state.
- **Authentication service:** Spring Boot user/session service with registration, login, JWT access and refresh tokens, role support, SSO-oriented endpoints, MFA setup/verification, account lockout, and audit logging.
- **Privacy and GDPR-oriented workflows:** Consent logging, privacy page, data access, JSON export, deletion request, optional consent updates, and a scheduled retention cleanup.
- **Database and migrations:** PostgreSQL schema managed by Flyway migrations, Redis configuration, and legacy reference schema under `database/postgres/schema.sql`.
- **Deployment files:** Dockerfiles for frontend, backend, predictor, and guidance services; Docker Compose orchestration; and an NGINX reverse proxy with API routing, rate limits, security headers, gzip, WebSocket proxying, and documented HTTPS configuration.
- **Compliance checklist:** A practical deployment checklist for GDPR, European Accessibility Act / EN 301 549, EU AI Act, NIS2, Cyber Resilience Act, Section 508, NIST SP 800-53, NIST Cybersecurity Framework, FedRAMP-readiness planning, and security review is available in [docs/compliance-checklist.md](docs/compliance-checklist.md).
- **Security and privacy notes:** Root-level [SECURITY.md](SECURITY.md) and [PRIVACY.md](PRIVACY.md) files explain vulnerability reporting, demo-data limits, production hardening, stored data categories, and deployer responsibilities.
- **Tests:** Python tests for AI services, Java tests for backend service behavior, frontend Vitest tests, and end-to-end style module tests.
- **Screenshots:** Five PNG screenshots showing the current UI and workflows.

## Current Status

EnergyEquityGrid is best treated as a **prototype and research starter kit**, not a turnkey production system.

What is working now:

- The repository contains a complete multi-service application structure.
- Docker Compose can build and run the intended service stack.
- Data upload, parsing, integrated data lookup, AI gateway, prediction, guidance, collaboration, auth, privacy, and deployment scaffolding are implemented in source.
- Tests exist for important backend, frontend, AI, and service-level behavior.

Important limitations:

- Without `model.pt`, the predictor sets `demonstration: true` and uses supplied demand or a 100 kW example. Check `/health` for `model_loaded`. An invalid model stops startup. Treat estimates and the heuristic confidence score as illustrative until independently validated.
- The natural-language service is a rules/knowledge-based FastAPI service. It does not currently call an external LLM provider.
- The 3D viewer ships with sample data by default; connecting uploaded/query data into the viewer is a likely next integration step.
- SSO configuration is present. The public exchange remains disabled pending provider verification.
- Security, privacy, and compliance features are included as implementation scaffolding, but any real deployment should receive a security, legal, and infrastructure review.

## Quick Start

### Prerequisites

- Docker and Docker Compose
- Git

For local service-by-service development, also install:

- Node.js 22.22.2+ (22.x), 24.15+ (24.x) or 26+
- Java 17+
- Python 3.10+

### Run the Full Stack

```bash
git clone https://github.com/sekacorn/EnergyEquityGrid.git
cd EnergyEquityGrid
cp .env.example .env
```

Edit `.env` before starting Compose. At minimum, replace `POSTGRES_PASSWORD` and `JWT_SECRET` with deployment-specific values.

```bash
docker-compose up --build
```

### Service URLs

| Service | URL |
| --- | --- |
| Frontend through NGINX | http://localhost:3000 |
| NGINX gateway | http://localhost:8080 |
| Energy integrator API | http://localhost:8081 |
| User session API | http://localhost:8082 |
| AI prediction service | http://localhost:8083 |
| Planning guidance service | http://localhost:8084 |

## Local Development

### Frontend

```bash
cd frontend
npm install
npm run dev
```

### Backend Services

```bash
cd backend/energy-integrator
mvn spring-boot:run
```

```bash
cd backend/user-session
mvn spring-boot:run
```

### Python Services

```bash
cd ai-model
pip install -r requirements.txt
python -m uvicorn energy_predictor:app --host 0.0.0.0 --port 8083
python -m uvicorn llm_service:app --host 0.0.0.0 --port 8084
```

## Configuration

Start from `.env.example`. Key settings include:

| Variable | Purpose |
| --- | --- |
| `POSTGRES_DB` | PostgreSQL database name |
| `POSTGRES_USER` | PostgreSQL username |
| `POSTGRES_PASSWORD` | PostgreSQL password |
| `JWT_SECRET` | Shared JWT signing secret; use a long random value |
| `JWT_EXPIRATION` | Access token lifetime |
| `JWT_REFRESH_EXPIRATION` | Refresh token lifetime |
| `ALLOWED_ORIGINS` | CORS allowed origins |
| `VITE_API_AI` | Development only. Frontend AI gateway base URL |
| `VITE_API_AUTH` | Development only. Frontend auth API base URL |
| `VITE_API_INTEGRATOR` | Development only. Frontend data API base URL |
| `VITE_API_SESSION` | Development only. Frontend session service base URL |
| `VITE_WS_COLLAB` | Development only. Collaboration WebSocket URL |
| `AI_PREDICTOR_URL` | Backend URL for the prediction service |
| `AI_LLM_URL` | Backend URL for the planning guidance service |
| `GOOGLE_CLIENT_ID`, `AZURE_CLIENT_ID`, `OKTA_CLIENT_ID` | Optional SSO provider configuration |

## Testing

### AI Services

```bash
pytest tests/ai/test_energy_predictor.py -v
pytest tests/ai/test_llm_service.py -v
pytest tests/ai/test_cors.py -v
```

### Backend

```bash
cd backend/energy-integrator
mvn test
```

```bash
cd backend/user-session
mvn test
```

### Frontend

```bash
cd frontend
npm test
```

### End-to-End Style Checks

```bash
pytest tests/e2e/test_services.py -v
```

## Project Structure

```text
EnergyEquityGrid/
  ai-model/                    Python FastAPI prediction and guidance services
  backend/
    energy-integrator/         Spring Boot data integration, AI gateway, WebSocket service
    user-session/              Spring Boot auth, sessions, MFA, SSO, consent, GDPR workflows
  database/                    PostgreSQL reference schema and Redis config
  docs/                        Compliance checklist and deployment review notes
  frontend/                    React/Vite UI
  infra/nginx/                 Reverse proxy and security-header configuration
  tests/                       AI, backend, frontend, and service-level tests
  docker-compose.yml           Local full-stack orchestration
  .env.example                 Environment template
  screenshot-*.png             UI screenshots
```

## License

Licensed under the [Apache License 2.0](LICENSE).

## Routing, sign-in and estimates

The collaboration page uses private account workspaces. Opening the same session name in another account does not grant access. A one-use 30-second ticket connects each browser over the `eeg.v1` WebSocket protocol. The server checks expiry on messages and sweeps idle sockets every ten seconds. Leaving the last tab clears the room. Logout elsewhere does not revoke a previously issued access token immediately. Use short token lifetimes and one integrator instance for these in-memory rooms. Do not share logins with partners. Multi-user invitations and durable shared history require separate implementation. Set `ALLOWED_ORIGINS` explicitly to the trusted HTTPS origin when deploying.

The production web build uses the page origin for API requests and collaboration sockets. Compose publishes both 3000 and 8080 through the same gateway. Keep the public host and port intact on upstream requests. Serve the build through the gateway. The API and WebSocket overrides in the configuration table apply to Vite development only.

For MFA accounts the browser requests a code after the password is accepted. The service issues a single-use challenge for five minutes and allows up to five tries. A new password login replaces the previous challenge. Session workers share the PostgreSQL challenge store. Stop older workers when deploying V5. Pending in-memory challenges require a fresh sign-in. The [upgrade rehearsal](tests/upgrade.sh) compares both services' migrations, restores V3 into a separate database and checks V4 consent defaults, retention indexes and the V5 upgrade. Back up your installation and verify your retention rules separately. Check code expiry, retry by keyboard and cancellation with synthetic accounts.

The local mock and missing-checkpoint responses are labeled as demonstrations. Their costs and timelines are examples, and the web page hides confidence for these results. Revalidate the model and its estimates before making budget decisions. Check the [component inventory](.github/workflows/component-review.yml) and run `npm audit` for the web build.

## Accessibility verification

From `frontend`, run `npm ci --ignore-scripts`, `npm run build` and `node tests/keyboard.cjs` with Google Chrome installed. The browser check uses a loopback preview, synthetic data and axe-core rules tagged WCAG 2.0 or 2.1 A/AA. It checks page width and clipping at 320 CSS pixels with increased line, paragraph, word and letter spacing.

Eight states passed locally, including the downloaded site table, the cookie choices, login, deletion review and denial, account details, energy sites and the WebGL fallback. Keyboard checks cover skip navigation, Escape and focus return, consent changes, a synthetic export and arrow-key scrolling through all five sites. Chrome with WebGL also verified camera rotation, tilt, pan, zoom and reset. The map now has buttons with a live readout and an independent table. The landing heading wraps and solar totals have stronger contrast.

These checks support Section 508 and WCAG 2.1 AA review. [Complete the release review](docs/RELEASE_REVIEW.md) with screen readers, browser zoom and deployed content before making a conformance claim.

## Screen reader, zoom and export checks

Orca 46.1 and Chrome for Testing 159 ran in an isolated Ubuntu desktop against the home page, login form and downloaded site table. The test captured Orca speech output and used native Chrome zoom shortcuts. At 100%, 200% and 400%, Chrome reported viewport widths of 1280, 640 and 320 CSS pixels. All three fit at every zoom level. Orca announced the required username and read the error on empty submission. Missing credentials now receive focus and an associated message. The login test checks both inputs. Orca repeated the alert once when focus was already in the empty username field. Check announcement timing with users.

Explore offers an offline HTML table even without WebGL. Orca announced site numbers, sources, energy types, signed coordinates in degrees and potential in kW. The keyboard test reads both downloads and compares the account JSON with synthetic fields. The account export uses a simulated response. Keep downloaded account and location files private.

The checks used synthetic data and isolated services. Repeat them on the deployed site with assistive technology users, local roles and representative documents before making a conformance claim.
