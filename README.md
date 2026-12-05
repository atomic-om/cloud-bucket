<div align="center">

# ☁️ CloudBucket

**Self-hosted cloud storage application** featuring a built-in web drive UI, **Java 21**, **Spring Boot 4**, **Spring Security 7**, **PostgreSQL**, and pluggable **Local Disk / RustFS (S3)** object storage.

[![Java 21](https://img.shields.io/badge/Java-21-orange?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-336791?style=for-the-badge&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![RustFS / S3](https://img.shields.io/badge/RustFS%20%2F%20S3-AWS%20SDK%20v2-232F3E?style=for-the-badge&logo=amazons3&logoColor=white)](https://rustfs.com/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=for-the-badge&logo=docker&logoColor=white)](https://www.docker.com/)

</div>

---

## ✨ Key Features

- 🖥️ **Built-In Web Drive UI & Public Share Page:** Responsive HTML5/CSS/JS dashboard served at `http://localhost:8080/` (with light/dark theme, drag-and-drop uploads, Grid/List views, breadcrumbs, folder picker moves, and quota meter) plus a standalone public share page at `http://localhost:8080/share.html?token=...`.
- 🔐 **JWT Auth & Atomic Storage Quotas:** Stateless JWT authentication with BCrypt password hashing and atomic `reserveStorage` / `releaseStorage` database quota enforcement.
- 📁 **Nested Folders & File Management:** Hierarchical folders with breadcrumb trails, cycle-safe moves, case-insensitive sibling uniqueness, multipart uploads, and UTF-8 `Content-Disposition` downloads.
- 🔗 **Public & Password-Protected Expiring Share Links:** Cryptographically random URL-safe tokens with optional BCrypt passwords, expiration enforcement (`410 Gone`), link revocation, and download counters.
- 🔍 **Unified Search, Pagination & Storage Analytics:** Whitelisted sorting, `LIKE` wildcard-escaped search across folders and MIME categories, and per-category storage usage breakdowns.
- 🪣 **Pluggable Storage Engine:** Switch between `LocalDiskStorageProvider` and `S3StorageProvider` (AWS SDK v2 against RustFS or AWS S3) via configuration.
- 📖 **Interactive Swagger UI / OpenAPI 3 Docs:** Auto-generated API documentation with JWT Bearer authorization support at `/swagger-ui.html`.

---

## 🏗️ Architecture

CloudBucket runs as a unified three-layer flow: **static HTML/CSS/JS UI** (`src/main/resources/static/`) + **Spring Boot 4 REST API** → **PostgreSQL relational metadata** + **pluggable `StorageProvider`** (`LocalDiskStorageProvider` or `S3StorageProvider` via RustFS/S3):

| Layer | Technology | Responsibility |
| --- | --- | --- |
| **Web UI** | Semantic HTML5 + CSS + Vanilla ES2022+ (`src/main/resources/static/`) | Sign-in/register flow, drive explorer, drag-and-drop uploads, share management, and public download landing page |
| **API & Security** | Spring WebMVC + Spring Security 7 + JJWT | Stateless JWT filter, request validation, CORS, and unified JSON error responses (`GlobalExceptionHandler`) |
| **Metadata & Quotas** | PostgreSQL 17 + Spring Data JPA | Users, atomic storage quotas, hierarchical `folders`, `files` metadata (SHA-256, MIME type, UUID `storageKey`), and `share_links` |
| **Blob Storage** | `StorageProvider` (`LocalDisk` / `S3Client`) | Streaming uploads/downloads with SHA-256 digest calculation on local disk or RustFS / S3 |
| **Consistency** | `StorageCleanupUtils` (`TransactionSynchronization`) | Cleans up uploaded blobs on rollback (`afterCompletion != STATUS_COMMITTED`) and defers physical deletes until `afterCommit()` |

---

## 🚀 Quickstart

### 1. Clone & Configure

```powershell
git clone https://github.com/atomic-om/cloud-bucket.git
cd cloud-bucket
cp .env.example .env
```

### 2. Start CloudBucket

**Option A — Local Development (IDE / Gradle + Docker Infra):**

```powershell
docker compose up -d postgres rustfs
.\gradlew.bat bootRun
```

**Option B — Full-Stack Docker Compose:**

```powershell
docker compose up -d --build
```

> **Live Entry Points**
> - 🖥️ **Web Dashboard:** `http://localhost:8080/`
> - 🔗 **Public Share Page:** `http://localhost:8080/share.html?token=...`
> - 📖 **Interactive API Docs (Swagger UI):** `http://localhost:8080/swagger-ui.html`
> - 📄 **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`
> - 🪣 **RustFS Storage Console:** `http://localhost:9001` *(default: `rustfsadmin` / `rustfsadmin`)*

---

## ⚙️ Environment Variables

| Variable | Default | Description |
| --- | --- | --- |
| `DB_HOST` | `localhost` | PostgreSQL hostname for local runs (`postgres` inside Docker Compose) |
| `DB_PORT` | `5432` | PostgreSQL port |
| `DB_NAME` | `cloudbucket` | PostgreSQL database name |
| `DB_USERNAME` | `cloudbucket` | PostgreSQL username |
| `DB_PASSWORD` | `secret` | PostgreSQL password |
| `JWT_SECRET` | `Y2xvdWRidWNrZXQtZGV2LWp3dC1zZWNyZXQta2V5LTI1Ni1iaXRzLTEyMzQ1Ng==` | Base64-encoded HMAC secret (`>= 256` bits) for signing JWT access tokens |
| `JWT_ACCESS_EXPIRATION` | `15m` | Access token lifetime |
| `JWT_REFRESH_EXPIRATION` | `30d` | Refresh token lifetime configuration |
| `DEFAULT_STORAGE_QUOTA` | `5GB` | Default per-user storage quota for newly registered accounts |
| `MAX_FILE_SIZE` | `100MB` | Maximum multipart file upload size |
| `MAX_REQUEST_SIZE` | `100MB` | Maximum multipart HTTP request size |
| `STORAGE_PROVIDER` | `local` | Storage backend (`local` or `s3`; defaults to `s3` in `app` container) |
| `LOCAL_STORAGE_PATH` | `./storage-data` | Root directory for `LocalDiskStorageProvider` |
| `S3_ENDPOINT` | `http://localhost:9000` | S3 / RustFS endpoint URL (`http://rustfs:9000` inside Docker Compose) |
| `S3_REGION` | `us-east-1` | S3 signing region |
| `S3_BUCKET` | `cloudbucket` | Target S3 bucket name |
| `S3_ACCESS_KEY` | `rustfsadmin` | S3 / RustFS access key |
| `S3_SECRET_KEY` | `rustfsadmin` | S3 / RustFS secret key |
| `S3_PATH_STYLE_ACCESS` | `true` | Enable path-style S3 URLs for RustFS / MinIO compatibility |
| `S3_AUTO_CREATE_BUCKET` | `true` | Automatically create `S3_BUCKET` on startup if missing |

---

## 📡 REST API Overview

Explore and test every endpoint interactively in **[Swagger UI](http://localhost:8080/swagger-ui.html)** or manage S3 buckets in the **[RustFS Console](http://localhost:9001)**.

### 🔐 Auth (`/api/v1/auth`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `POST` | `/api/v1/auth/register` | Public | Register a new user account and receive a JWT |
| `POST` | `/api/v1/auth/login` | Public | Authenticate credentials and receive a JWT |
| `GET` | `/api/v1/auth/me` | Bearer JWT | Fetch current user profile and storage usage |

### 📁 Folders (`/api/v1/folders`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `POST` | `/api/v1/folders` | Bearer JWT | Create a folder in root or inside `parentId` |
| `GET` | `/api/v1/folders` | Bearer JWT | List root folders and root files |
| `GET` | `/api/v1/folders/{folderId}` | Bearer JWT | Get folder metadata, breadcrumb trail, child folders, and files |
| `PATCH` | `/api/v1/folders/{folderId}` | Bearer JWT | Rename or move a folder (with cycle prevention) |
| `DELETE` | `/api/v1/folders/{folderId}` | Bearer JWT | Recursively delete folder tree, files, and reclaim quota |

### 📄 Files (`/api/v1/files`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/v1/files` | Bearer JWT | List paginated files across all folders or inside `folderId` |
| `POST` | `/api/v1/files/upload` | Bearer JWT | Multipart file upload with SHA-256 digest and atomic quota check |
| `GET` | `/api/v1/files/{fileId}/download` | Bearer JWT | Stream owned file with safe UTF-8 `Content-Disposition` |
| `PATCH` | `/api/v1/files/{fileId}` | Bearer JWT | Rename or move a file between folders |
| `DELETE` | `/api/v1/files/{fileId}` | Bearer JWT | Delete file, revoke shares, and reclaim storage quota |

### 🔗 Sharing (`/api/v1/shares`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `POST` | `/api/v1/shares` | Bearer JWT | Create a public or password-protected expiring share link |
| `GET` | `/api/v1/shares` | Bearer JWT | List share links created by the authenticated user |
| `DELETE` | `/api/v1/shares/{shareId}` | Bearer JWT | Revoke an existing share link |

### 🌐 Public Shares (`/api/v1/public/shares`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/v1/public/shares/{token}` | Public | Fetch public share metadata without authentication |
| `POST` | `/api/v1/public/shares/{token}/download` | Public | Download shared file (verifies optional password & increments counter) |

### 🔍 Search & Storage Analytics (`/api/v1/search`, `/api/v1/storage/summary`)

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `GET` | `/api/v1/search` | Bearer JWT | Search folders and files (`q`, `type=all\|folders\|images\|documents\|videos\|audio`) |
| `GET` | `/api/v1/storage/summary` | Bearer JWT | Quota, remaining bytes, usage percentage, counts, and category breakdown |

---

## 💖 Support the Project

- ⭐ **Star the repository** on [GitHub](https://github.com/atomic-om/cloud-bucket) if you found CloudBucket useful.
- 🐛 **Report bugs or request features** via [GitHub Issues](https://github.com/atomic-om/cloud-bucket/issues).
- 🤝 **Submit Pull Requests** to [atomic-om/cloud-bucket](https://github.com/atomic-om/cloud-bucket) to contribute improvements.
