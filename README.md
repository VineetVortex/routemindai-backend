# RouteMindAI Backend

Java Servlet + JDBC + PostgreSQL REST backend for **RouteMindAI** — an Indian logistics network explorer, freight route planner, and disruption simulator.

**Frontend repository:** https://github.com/VineetVortex/routemindai-frontend

---

## Tech Stack

- **Java** (Maven compiler release `21`)
- **Jakarta Servlet API** `6.0.0` (deployed on **Apache Tomcat 10.1**)
- **PostgreSQL JDBC Driver** `42.7.8` (tested with **PostgreSQL 19**)
- **Gson** `2.13.2`
- **Maven** WAR packaging (`routemindai-backend.war`)

---

## Project Structure

```text
pom.xml
src/
  main/
    java/com/routemindai/
      config/
        DBConnection.java         JDBC connection helper (reads DB_PASSWORD from env)
      servlet/
        HealthServlet.java        GET /api/health
        PortServlet.java          GET /api/ports
        RouteServlet.java         GET /api/routes
        NetworkServlet.java       GET /api/network (requires V001 migration)
        ShipmentServlet.java      GET/POST/PUT /api/shipments/* (requires V002 migration)
        InventoryServlet.java     GET/POST/PUT /api/inventory (requires V003 migration)
    resources/db/migration/
      V001__reviewed_network.sql  Optional reviewed geometry & coordinate provenance tables
      V002__shipments.sql         Persistent shipments & shipment_events tables
      V003__inventory.sql         Persistent inventory_items table
  test/
    java/com/routemindai/test/
      DatabaseTest.java           Standalone main() connectivity smoke test
```

---

## REST API Endpoints

Base path when deployed on Tomcat 10.1:

```text
http://localhost:8080/routemindai-backend/api
```

| Method | Path | Description | Requires |
| --- | --- | --- | --- |
| `GET` | `/api/health` | Backend, database, and overall health status | Base schema |
| `GET` | `/api/ports` | Logistics hubs (`portId`, code, type, city, state, coordinates) | `public.ports` |
| `GET` | `/api/routes` | Active/inactive routes joined with source and destination hubs | `public.routes` + `public.ports` |
| `GET` | `/api/network` | Reviewed geometry and coordinate provenance metadata | `V001__reviewed_network.sql` |
| `GET` | `/api/shipments` | List persistent shipments | `V002__shipments.sql` |
| `GET` | `/api/shipments/{id}` | Fetch a single shipment | `V002__shipments.sql` |
| `GET` | `/api/shipments/{id}/events` | Fetch status event history for a shipment | `V002__shipments.sql` |
| `POST` | `/api/shipments` | Create a shipment on an active route | `V002__shipments.sql` |
| `PUT` | `/api/shipments/{id}` | Update shipment status with optimistic locking (`version`) | `V002__shipments.sql` |
| `GET` | `/api/inventory` | List persistent inventory items | `V003__inventory.sql` |
| `POST` | `/api/inventory` | Create an inventory item (unique SKU per warehouse) | `V003__inventory.sql` |
| `PUT` | `/api/inventory` | Update an inventory item with optimistic locking (`version`) | `V003__inventory.sql` |

---

## Database & Environment Setup

`DBConnection.java` connects to:

- **URL:** `jdbc:postgresql://localhost:5432/routemindai`
- **User:** `routemind_user`
- **Password:** read from environment variable **`DB_PASSWORD`** (never hardcoded)

### Set `DB_PASSWORD` before starting Tomcat

In PowerShell (current session) or in Eclipse Tomcat Launch Configuration → *Environment*:

```powershell
$env:DB_PASSWORD = "<your-postgres-password>"
```

### SQL Migrations (Additive, Non-Destructive)

Base tables (`public.ports` and `public.routes`) must already exist in the `routemindai` database. Review and apply the optional migrations manually in `pgAdmin` or `psql`:

1. `src/main/resources/db/migration/V001__reviewed_network.sql` — adds `route_geometry` and `port_coordinate_sources`
2. `src/main/resources/db/migration/V002__shipments.sql` — adds `shipments` and `shipment_events`
3. `src/main/resources/db/migration/V003__inventory.sql` — adds `inventory_items`

---

## Running Locally (Eclipse + Tomcat 10.1)

1. Start **PostgreSQL** and ensure database `routemindai` is reachable on port `5432`.
2. Import this folder in **Eclipse JEE** as an existing Maven project (`routemindai-backend`).
3. Configure **Apache Tomcat 10.1** with context path `/routemindai-backend` on port `8080`.
4. Add `DB_PASSWORD` to the Tomcat server's environment variables.
5. Run/Publish on Tomcat, then verify:
   ```text
   http://localhost:8080/routemindai-backend/api/health
   ```
6. Start the frontend from `routemindai-frontend` (`npm run dev`), which proxies `/api` to Tomcat during development.

---

## Notes & Known Limitations

- `DatabaseTest.java` is a standalone `main()` connectivity check (not a JUnit test class), so Maven Surefire discovers `0` automated test methods.
- Write endpoints (`/api/shipments`, `/api/inventory`) have no authentication/authorization layer yet and are intended for local development and classroom demonstration only.
- Cross-origin requests rely on the Vite dev proxy unless CORS headers are configured on the server.
- No `.gitignore` file is stored inside this folder; a separate versioned copy is kept locally in `C:\Users\vinee\routemindai-backend-gitignore-v1\.gitignore` and wired via Git `core.excludesFile` so `target/`, `.classpath`, `.project`, `.settings/`, `*.war`, and `.env` remain excluded.
- Full audit details and hub coordinate verification are documented in the frontend repository (`BACKEND_INTEGRATION_STATUS.md` and `DATA_VERIFICATION_REPORT.md`).
