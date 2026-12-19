# HiveRH

[Version en espanol](README.md)

HiveRH is a REST API for Human Resources management. It provides endpoints to manage employees, user accounts, roles, organizational structure, work schedules, daily work requests, payroll records, leaves, vacations, and certificates.

The project is designed as an academic MVP. The main goal is to provide clear business rules, JWT authentication, role-based permissions, and endpoints that are easy to test from Postman or Swagger.

## Documentation

Detailed documentation is available in the `docs` folder:

- `docs/Requerimiento.md`: functional scope and general system rules.
- `docs/Informe_Entidades_Endpoints.md`: full walkthrough of entities, endpoints, and the recommended testing flow for Postman or project presentation.
- `docs/DER.pdf`: entity-relationship diagram.

This README is a quick guide to run and understand the project. For the complete endpoint details, check the full report.

## Requirements

- JDK 17 or newer.
- MySQL running locally or on an accessible server.
- Maven Wrapper included in the repository (`mvnw.cmd` / `mvnw`), or Maven installed.
- Environment variables configured in the environment used to run the application.

## Configuration

The application reads its configuration from `src/main/resources/application.yaml`. The required variables are:

| Variable | Description | Example |
|---|---|---|
| `DB_URL` | MySQL JDBC URL | `jdbc:mysql://localhost:3306/hiverh` |
| `DB_USER` | MySQL user | `root` |
| `DB_PASSWORD` | MySQL password | `admin` |
| `EMAIL_ADDRESS` | SMTP sender email address | `hiverh.notifications@gmail.com` |
| `EMAIL_PASSWORD` | SMTP application password | `abcd efgh ijkl mnop` |
| `SECRET` | Secret key used to sign JWT tokens | `super-secret-key-at-least-32-bytes` |
| `EXPIRATION` | Access-token duration in milliseconds | `600000` |
| `REFRESH_EXPIRATION` | Refresh-token family lifetime in milliseconds | `28800000` |
| `REFRESH_COOKIE_NAME` | HttpOnly refresh cookie name | `hiverh_refresh` |
| `REFRESH_COOKIE_SECURE` | Sends the refresh cookie only over HTTPS | `true` |
| `REFRESH_COOKIE_SAME_SITE` | Authentication cookie SameSite policy | `Strict` |
| `FRONTEND_ORIGINS` | Comma-separated exact CORS allowlist | `http://localhost:4200` |
| `DEMO_RESET_ENABLED` | Enables the daily demo reset | `false` |
| `DEMO_RESET_CRON` | Spring cron expression | `0 0 4 * * *` |
| `DEMO_RESET_ZONE` | Cron time zone | `America/Argentina/Buenos_Aires` |
| `DEMO_RESET_BASELINE` | Baseline JSON resource | `classpath:demo/baseline.example.json` |
| `DEMO_RESET_ADMIN_PASSWORD` | Demo admin password, required when the reset is enabled | — |
| `DEMO_RESET_USER_PASSWORD` | Password for demo accounts marked ready to use | — |

Example:

```properties
DB_URL=jdbc:mysql://localhost:3306/hiverh
DB_USER=root
DB_PASSWORD=admin
EMAIL_ADDRESS=hiverh.notifications@gmail.com
EMAIL_PASSWORD=abcd efgh ijkl mnop
SECRET=super-secret-key-at-least-32-bytes
EXPIRATION=600000
REFRESH_EXPIRATION=28800000
REFRESH_COOKIE_NAME=hiverh_refresh
REFRESH_COOKIE_SECURE=false
REFRESH_COOKIE_SAME_SITE=Strict
FRONTEND_ORIGINS=http://localhost:4200
DEMO_RESET_ENABLED=false
DEMO_RESET_CRON=0 0 4 * * *
DEMO_RESET_ZONE=America/Argentina/Buenos_Aires
DEMO_RESET_BASELINE=classpath:demo/baseline.example.json
DEMO_RESET_ADMIN_PASSWORD=
DEMO_RESET_USER_PASSWORD=
```

For Gmail, use an application password instead of the personal account password.

Using a `.env` file is optional. Each developer can configure these variables from IntelliJ IDEA, the terminal, system environment variables, or any execution environment they prefer.

The repository includes `.env.sample` as a template. It can be copied to `.env` and adjusted locally without committing secrets.

In IntelliJ IDEA:

```text
Run/Debug Configurations > Environment variables
```

## Database

HiveRH uses MySQL. Before starting the application, the database must exist:

```sql
CREATE DATABASE IF NOT EXISTS hiverh;
```

Hibernate is configured with `ddl-auto: update`, so it can create or update tables inside that database, but it does not create the MySQL database itself.

The application expects at least one admin account to already exist in the database used for testing.

## Daily Demo Reset

The scheduler restores a versioned [example baseline](src/main/resources/demo/baseline.example.json) at 04:00 Buenos Aires time. It replaces the managed business data and refresh sessions in one transaction. The example includes three employees, two staff users, organizational catalogs, vacation requests, a leave request with a sample PDF, work schedules, a shift-change request and two payrolls. Dates are relative to the reset date. Set `DEMO_RESET_BASELINE` to a custom JSON resource to use different fictional data.

Enable `DEMO_RESET_ENABLED` only against an isolated demo database and set `DEMO_RESET_ADMIN_PASSWORD` in the deployment environment. The example also requires `DEMO_RESET_USER_PASSWORD` for the ready-to-use accounts, while Sam uses the DNI as the initial password and must change it on first login. The reset restores `admin@hiverh.com` and the configured password. The primary admin's email, password and role are protected from API changes. Run the scheduler on a single API replica that stays awake at the scheduled time.

## Local Run

By default, the API is available at:

```text
http://localhost:8080
```

With Maven Wrapper:

```bash
./mvnw spring-boot:run
```

On Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

## Authentication

The API uses a short-lived access JWT and a rotating opaque refresh token in an HttpOnly cookie. For browser clients:

1. Call `GET /api/auth/csrf` with credentials enabled and retain the response `token`.
2. Call `POST /api/auth/login` with credentials enabled and send that value as `X-XSRF-TOKEN`.
3. Keep `accessToken` in memory only and send it in each protected request:

```http
Authorization: Bearer <token>
```

On the first `401`, call `POST /api/auth/refresh` once with the CSRF header and credentials, then retry the original request once. Call `POST /api/auth/logout` to revoke the refresh family. Do not store access or refresh tokens in Web Storage.

Main roles:

- `ADMIN`: manages the whole system.
- `STAFF`: manages employees, work schedules, daily work requests, leaves, vacations, and payroll records.
- `EMPLOYEE`: can view and operate on their own resources when the business rule allows it.

## Swagger

With the application running:

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

Swagger is exposed to make testing and contract review easier. Swagger does not store data by itself: it sends real requests to the API. Any data created from Swagger is persisted in the MySQL database configured through `DB_URL`.

Recommended Swagger testing flow:

1. Start MySQL and create the `hiverh` database.
2. Configure the environment variables.
3. Run the application.
4. Open `http://localhost:8080/swagger-ui.html`.
5. Execute `GET /api/auth/csrf` and copy the response token.
6. Execute `POST /api/auth/login` with an existing account and send that value as `X-XSRF-TOKEN`.
7. Copy `accessToken` from the response.
8. Press `Authorize` and paste only the access JWT.

Once authorized, Swagger sends the JWT when calling protected endpoints.

## Base Endpoints

The complete endpoint details are available in `docs/Informe_Entidades_Endpoints.md`. As a quick reference, the main modules are:

| Module | Base path |
|---|---|
| Auth | `/api/auth` |
| Accounts | `/api/accounts` |
| Employees | `/api/employees` |
| Branches | `/api/branches` |
| Departments | `/api/departments` |
| Positions | `/api/positions` |
| Work Schedules | `/api/work-schedules` |
| Work Requests | `/api/work-requests` |
| Payroll Periods | `/api/payroll-periods` |
| Payroll Concepts | `/api/payroll-concepts` |
| Payrolls | `/api/payrolls` |
| Licenses | `/api/licenses` |
| Certificates | `/api/certificates` |
| Vacations | `/api/vacations` |

Filters in `GET` endpoints are sent as query params. It is not necessary to send every filter: one, several, or none can be provided.

Examples:

```http
GET /api/employees?dni=43917621&page=0&size=10
GET /api/work-schedules/me?from=2026-08-01&to=2026-08-31
GET /api/work-requests?departmentId=2&status=PENDING&page=0&size=10
GET /api/vacations?status=PENDING&fullName=Juan Perez&page=0&size=10
GET /api/vacations/me?status=PENDING&page=0&size=10
GET /api/payrolls?periodId=1&page=0&size=10
GET /api/payrolls/me?year=2026
```

## Pagination

Paginated endpoints use Spring `Pageable` parameters:

```http
page=0
size=10
sort=startDate,desc
```

`page` starts at 0. `sort` is optional and orders the result without changing the applied filters.

Paginated endpoints:

| Module | Endpoint |
|---|---|
| Employees | `GET /api/employees` |
| Work Schedules | `GET /api/work-schedules` |
| Work Requests | `GET /api/work-requests` |
| Licenses | `GET /api/licenses` |
| Payrolls | `GET /api/payrolls` |
| Vacations | `GET /api/vacations` |
| Own vacations | `GET /api/vacations/me` |

Examples:

```http
GET /api/employees?page=0&size=10
GET /api/work-schedules?branchId=1&from=2026-08-01&to=2026-08-31&page=0&size=10
GET /api/work-requests?status=PENDING&page=0&size=10
GET /api/licenses?status=PENDING&page=0&size=10&sort=requestDate,desc
GET /api/payrolls?page=0&size=10
GET /api/vacations?dniEmployee=43917621&page=0&size=10
GET /api/vacations/me?status=APPROVED&page=0&size=10
```

## Important Rules

- An employee cannot view another employee's payroll records.
- `STAFF` and `ADMIN` can view any employee payroll records.
- Only `STAFF` and `ADMIN` can create, update, confirm, or cancel payroll records.
- Employees can only view their own confirmed payroll records.
- Two active payroll records cannot be created for the same employee in the same period.
- Employees can only view their own active work schedules.
- An account linked to an employee can only view its own vacation requests through `GET /api/vacations/me`.
- Employees can create and view their own daily work requests, and can cancel them only while they are PENDING.
- `STAFF` and `ADMIN` can create, update, or cancel work schedules without physically deleting records.
- `STAFF` and `ADMIN` can approve or reject daily work requests; approval records the reviewer and updates the work schedule.
- Two active work schedules cannot overlap for the same employee, date, and time range.
- Two PENDING work requests of the same type cannot exist for the same employee and target date.
- Employees can delete their own leave or vacation requests only if they are still PENDING.
- `STAFF` does not delete leave or vacation requests; it manages, approves, or rejects them.
- `ADMIN` can manage all resources.

## Common Errors

- `401 Unauthorized`: the token is missing or invalid.
- `403 Forbidden`: the user is authenticated but does not have permission for that action.
- `404 Not Found`: the requested resource does not exist.
- `415 Unsupported Media Type`: the `Content-Type` does not match what the endpoint expects. For example, sending JSON to an endpoint that expects `multipart/form-data`.

## Tech Stack

- Java
- Spring Boot
- Spring Web MVC
- Spring Security
- JWT with `jjwt`
- Spring Data JPA
- Hibernate
- MySQL
- Bean Validation / Jakarta Validation
- Lombok
- MapStruct
- Springdoc OpenAPI / Swagger UI
- Maven

## Authors

- Gallego Romero Gonzalo N.
- Herrera Victor M.
- Molina Cristian N.
- Romero Rajoy Jose L.
