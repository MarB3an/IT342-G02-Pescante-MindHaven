# MindHaven — Student Peer Support and Crisis Triage System
**IT342-G02 · Enterprise Application Development (Increments 1–3 & System Hardening)**  
**Author:** Merven Loui A. Pescante

MindHaven is a privacy-preserving university peer support and crisis triage platform built with **React 18 (Vite)**, **Spring Boot 4.1 (Java 21)**, and **Supabase PostgreSQL**.

---

## Implemented Features

### Increment 1 — User Accounts, Authentication & RBAC
- Student self-registration (`POST /api/v1/auth/register`) with campus email validation (`@cit.edu`, `*.edu`, `*.edu.ph`), duplicate-account prevention (`409 Conflict`), **BCrypt (strength 12)** password hashing, **HMAC-SHA256** student email hashing, and automatic pseudonym + avatar generation.
- Unified login/logout (`POST /api/v1/auth/login`, `/refresh`, `/logout`) using short-lived signed JWT access tokens (stored in memory) and rotating `HttpOnly` SHA-256 refresh cookies, with 5-attempt account lockout (`423 Locked`).
- Three-role RBAC dashboards (`ROLE_STUDENT`, `ROLE_COUNSELOR`, `ROLE_ADMIN`) enforced in both Spring Security and React Router.

### Increment 2 — User Profile & Password Management
- Unified self-profile management (`GET/PATCH /api/v1/profile`) with cross-user modification protection (`403 Forbidden`).
- Forgot / Reset Password flow (`POST /api/v1/auth/forgot-password`, `GET /api/v1/auth/reset-password/validate`, `POST /api/v1/auth/reset-password`) using expiring 15-minute single-use SHA-256 hashed tokens.
- Authenticated Change Password (`POST /api/v1/auth/change-password`) with current-password verification and refresh-token revocation.

### Increment 3 — Core Peer Support Chatrooms & Crisis Triage
- Real-time authenticated WebSocket (`/api/v1/ws`) + REST Topic Peer Chatrooms with peer support reactions, peer flagging, and counselor moderation.
- Dual-mode **Crisis Triage Engine** (Google Gemini AI primary classification with deterministic clinical rules safety floor and fallback).
- **On-Call SMS Escalation** (Twilio REST API with persistent `sms_alert_log` audit fallback) for acute crisis alerts.
- Counselor Crisis Triage Queue & Case Management, Student Private 1-on-1 Check-Ins, Daily Mood Check-Ins, and Admin SMS Escalation monitoring.

### Hardening & Reliability
- Standardized global JSON error handling (`GlobalExceptionHandler`) covering `400`, `401`, `403`, `404`, `405`, `409`, `423`, and `500` with zero stack traces in responses.
- Pagination (`Pageable`) on growing list endpoints (chat messages, crisis incidents, mood check-ins).
- Strict CORS origin allowlist (no `*`), DTO-only API responses (no password/email hash leaks), and frontend `NotFoundPage` (`*` route), confirmation dialogs, and duplicate-submit protection.
- External integration resilience with configurable connect/read timeouts, structured backend error logging, and graceful fallbacks when Gemini AI or Twilio SMS is unreachable or returns errors.

> See [docs/SRS_v1.1_Change_Note.md](docs/SRS_v1.1_Change_Note.md) for the SRS v1.1 change note.

---

## Project Structure
```text
IT342-G02-Pescante-MindHaven/
├── backend/                 # Spring Boot 4.1 (Java 21) REST API, WebSockets & Spring Security
│   ├── pom.xml
│   └── src/
│       ├── main/java/edu/cit/pescante/mindhaven/
│       │   ├── auth/        # Registration, Login, Refresh, Logout, Password Reset/Change
│       │   ├── chat/        # Topic Rooms, Messages, WebSocket Real-Time Hub
│       │   ├── common/      # ApiError, GlobalExceptionHandler, HealthController
│       │   ├── config/      # AppProperties, CorsConfig, WebSocketConfig, AdminBootstrap
│       │   ├── dashboard/   # Student, Counselor & Admin dashboard APIs
│       │   ├── profile/     # Self-profile read/update + ownership guards
│       │   ├── security/    # SecurityConfig, JwtService, JwtAuthenticationFilter, EmailHashService
│       │   ├── triage/      # CrisisTriageService (Gemini + rules), SmsEscalationService (Twilio), Queue
│       │   ├── user/        # Entities, Repositories, PseudonymGenerator, AuditLogService
│       │   └── wellness/    # Daily Mood Check-Ins
│       └── test/java/edu/cit/pescante/mindhaven/
│           ├── AuthAndRbacIntegrationTest.java
│           ├── ProfileAndPasswordManagementIntegrationTest.java
│           ├── CoreChatAndCrisisTriageIntegrationTest.java
│           ├── CoreFeatureHardeningTest.java
│           └── SecurityAndErrorContractTest.java
├── frontend/                # React 18 + Vite SPA
├── docs/                    # SRS notes and completion/hardening reports
├── .env.example             # Environment variable template (never commit .env)
└── README.md
```

---

## Prerequisites
- **Java:** JDK 21 LTS
- **Maven:** Apache Maven 3.8+ (tested with Maven 3.9.9)
- **Node.js:** v20 LTS + npm 10+
- **Database:** Supabase PostgreSQL (local automated tests run automatically against an isolated in-memory H2 database in PostgreSQL compatibility mode — no live DB required for `mvn test`)

---

## Setup & Execution Instructions

### 1. Configure Environment Variables
Copy `.env.example` to `.env` in the repository root and fill in your Supabase credentials and generated secrets (**never commit `.env`**):

```powershell
Copy-Item .env.example .env
```

Generate strong 256-bit secrets in PowerShell for `JWT_SECRET` and `EMAIL_HASH_PEPPER`:
```powershell
[Convert]::ToBase64String((1..32 | % {Get-Random -Max 256}))
```

Optional external service credentials (stored in `.env` on the backend only):
- `GEMINI_API_KEY` — enables Google Gemini AI crisis classification (falls back to deterministic clinical rules if unset or unavailable).
- `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_FROM_NUMBER` — enables live Twilio SMS alerts (falls back to local escalation logging if unset or unavailable).

### 2. Run the Backend (Spring Boot)
Using the included PowerShell launcher (automatically loads `.env`):
```powershell
.\run-backend.ps1
```

Or manually:
```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]+)=(.*)$') {
        [System.Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}
mvn -f backend/pom.xml spring-boot:run
```
Backend API runs at `http://localhost:8080` (Health check: `GET http://localhost:8080/api/v1/health`).

### 3. Run the Frontend (React + Vite)
In a second terminal:
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173` in your browser. Vite proxies `/api/*` and `/api/v1/ws` directly to `http://localhost:8080`.

---

## Running Backend Automated Tests

All backend automated tests use JUnit 5, `@SpringBootTest`, and `MockMvc` under the `test` Spring profile (`backend/src/test/resources/application-test.yml`), which runs against an isolated in-memory H2 database in PostgreSQL compatibility mode. No external database or live API keys are required.

### Run the full backend test suite
From the repository root:
```powershell
mvn -f backend/pom.xml test
```
Or from inside `backend/`:
```powershell
cd backend
mvn test
```

### Run a specific test class
```powershell
mvn -f backend/pom.xml test -Dtest=CoreFeatureHardeningTest
mvn -f backend/pom.xml test -Dtest=SecurityAndErrorContractTest
```

### Included Backend Test Suites
| Test Suite | Coverage |
|---|---|
| `AuthAndRbacIntegrationTest` | Registration, login/logout, token refresh, RBAC role enforcement (`401`/`403`) |
| `ProfileAndPasswordManagementIntegrationTest` | Self-profile CRUD, cross-user `403` guard, forgot/reset password, change password |
| `CoreChatAndCrisisTriageIntegrationTest` | End-to-end peer chatrooms, acute crisis triage, counselor queue & private check-ins, daily mood check-ins |
| `CoreFeatureHardeningTest` | Valid requests + pagination, `400` validation/UUID errors, `401`/`403`/`404` guards, mock Gemini HTTP 500 & Twilio HTTP 503 outage fallbacks, DTO leak checks |
| `SecurityAndErrorContractTest` | Standardized `ApiError` JSON contract (zero stack traces), strict CORS allowlist verification, duplicate/invalid registration, and 5-attempt `423` account lockout |

---

## Git Branching Workflow
- `main` — stable release code only (updated via Pull Requests from `develop`, no direct commits).
- `develop` — integration branch receiving reviewed Pull Requests from work branches.
- Work branches created from `develop`:
  - `fix/<issue>` — bug fixes and documentation/config fixes
  - `hardening/<area>` — validation, security, data integrity, and external integration resilience
  - `test/<area>` — automated backend test suites
