# RouteMindAI · Java backend

**AI-Powered Multi-Agent Supply Chain Risk Navigator**

[Railway and Vercel demo deployment](DEPLOYMENT.md)

[React workspace](https://github.com/VineetVortex/routemindai-frontend) · [Java service](https://github.com/VineetVortex/routemindai-backend) · [HTTP contract](https://github.com/VineetVortex/routemindai-frontend/blob/main/API_DOCUMENTATION.md)

A delayed shipment can change which route is feasible and how much stock a warehouse can promise. RouteMindAI brings the transport network, shipment events and inventory movements into one local workspace. Dispatchers can compare alternatives, simulate disruptions and review risks before making a decision.

```mermaid
flowchart LR
    UI[React 19 + Leaflet] --> Proxy[Vite /api]
    Proxy --> Java[Tomcat 10.1 + Jakarta Servlets]
    Java -->|JDBC| DB[(PostgreSQL)]
    Java -->|Java HTTP Client| AI[OpenRouter]
    UI --> Worker[Route planning worker]
    Worker --> Geo[Local rail graph and GeoJSON]
```

## Run both projects

Install Git, a JDK supporting release 21, Maven 3.9+, PostgreSQL 19 and Node.js 26 with npm. Use two sibling checkouts.

```sh
git clone https://github.com/VineetVortex/routemindai-backend.git
git clone https://github.com/VineetVortex/routemindai-frontend.git
cd routemindai-backend
mvn test
mvn clean package
```

1. Follow [database and account setup](https://github.com/VineetVortex/routemindai-frontend/blob/main/DATABASE_SETUP.md). On a fresh database apply V000, optional V001 and V002 through V005 once in order. V000 supplies empty network tables. Use the [synthetic EX26 guide](https://github.com/VineetVortex/routemindai-frontend/blob/main/scripts/EX26-DEMO.md) on an isolated demonstration installation for sample records.
2. Set `DB_PASSWORD` in Tomcat's process environment and optionally `OPENROUTER_API_KEY` for AI. Keep both out of Vite. Copy `target/routemindai-backend.war` into Tomcat 10.1's webapps directory and start Tomcat on port 8080. Alternatively publish the Maven WAR project from Eclipse with context root `routemindai-backend`.
3. Check [health](http://localhost:8080/routemindai-backend/api/health). From the frontend checkout run the following commands.

```sh
npm ci
npm run lint
npm test
npm run build
npm run dev
```

Open [localhost:5173](http://localhost:5173). The default Axios base is `/api`. Vite proxies it to Tomcat and rewrites cookie paths. Leave `VITE_API_BASE_URL` unset for this setup. A static build needs its own API proxy and SPA fallback.

## Demonstration

- Provision an administrator before first use and sign in. The UI blocks account-free LOCAL mode. The workspace opens demo data automatically. Check the dashboard and compare shipment status with available and reserved stock by warehouse.
- Open the network map, filter services and compare routes in the planner. Play or pause a simulated journey. Movement is illustrative, **not live GPS**. Synthetic inactive services may be hidden by active-only filters.
- Review analytics, rankings and reports. In the Intelligence Center, inspect the context before asking Copilot a question. Only send data approved for external processing.

## API and storage

Paths below are relative to `/api`. Jakarta Servlet 6 handlers use Gson for JSON and JDBC for database access.

| Method | Path | Purpose |
|---|---|---|
| GET | /health, /ports, /routes, /network | Health, network lists and optional reviewed geometry |
| GET, POST, DELETE | /session | Read identity, sign in or sign out |
| GET, POST | /shipments | List or create shipments |
| GET, PUT | /shipments/{id} | Inspect or update a shipment |
| GET, POST | /shipments/{id}/events | Read or append status events |
| GET, POST, PUT | /inventory | Read, create or update stock |
| GET | /ai/models | Discover free model IDs |
| POST | /ai/analyze | Analyze a brief using mode, data and optional model |

Shipments store plan snapshots and versioned events. V004 adds stock reservations, movement history and demo flags. V005 adds accounts and customer assignment. With accounts enabled, use the session cookie and CSRF header for writes. Sessions expire after 30 idle minutes. Keep the app and proxy on loopback.

## Intelligence workflow

The model registry caches nonempty discovery results for ten minutes and accepts individual IDs ending in `:free` plus the free-only router `openrouter/free`. Quick and Copilot prefer the router when available unless you choose another model. The server automatically tries unused free text models on rate limits (429), missing model endpoints (404), timeouts, empty answers and temporary provider failures. Up to three fallback calls are shared across the entire analysis. These calls can send the same brief to other providers. Only submit approved data. Authentication, permission and recognized account quota failures stop retries for that agent. Multi-Agent and Deep use individual models. Quick, Multi-Agent and Deep request up to 1, 5 and 14 agents respectively, subject to availability. Roles cover route planning, inventory, delivery performance and supply chain risk. Java schedules work with CompletableFuture and a shared semaphore limits simultaneous agent calls to three. Partial responses retain successful analyses. Model discovery does not establish that inference will succeed.

## Verification and limits

Node tests exercise routing, simulation, operations and AI response handling. Maven compiles the Java checks and packages the WAR. The standalone Java checks require separate execution in a disposable environment. Review scripts before running them because some write demo records. Never use a working database as a test fixture.

This is a local demonstration. Route estimates depend on input quality and AI recommendations require review. Future work includes automated servlet integration tests, deployment hardening and additional independently reviewed freight geometry.
