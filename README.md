# DocIntel AI

> **High-Performance Document Intelligence & Retrieval-Augmented Generation (RAG) Platform** with Verified Page-Level Citations, local Ollama support, hosted Groq/Gemini chat fallback, and PostgreSQL pgvector Storage.

---

## 📑 Table of Contents
- [Overview](#overview)
- [Key Features](#key-features)
- [Architecture & Tech Stack](#architecture--tech-stack)
- [Project Directory Structure](#project-directory-structure)
- [Getting Started (Local Development)](#getting-started-local-development)
  - [Prerequisites](#prerequisites)
  - [Backend Setup (Spring Boot)](#backend-setup-spring-boot)
  - [Frontend Setup (Vite + React)](#frontend-setup-vite--react)
- [Running with Docker & Docker Compose](#running-with-docker--docker-compose)
- [Deploying to Render](#deploying-to-render)
- [API Reference](#api-reference)
- [Environment Variables](#environment-variables)
- [Security & Grounding Guarantees](#security--grounding-guarantees)

---

## Overview

DocIntel AI allows users to upload standard PDF documents (contracts, financial reports, technical manuals, scientific research papers) and perform conversational question-answering with strict anti-hallucination grounding.

Unlike generic LLM wrappers, **every claim returned by DocIntel AI includes page-level citations** that display the source filename, page number, and original context snippet.

---

## Key Features

- **🎯 Exact Page-Level Citations**: Interactive citation cards provide verifiable audit trails directly pointing to document pages.
- **⚡ 768-Dimensional Vector Search**: Embeddings stored in PostgreSQL using `pgvector` with a strict `0.5` similarity threshold filtering.
- **🔄 AI Provider Engine**:
  - **Groq** (`openai/gpt-oss-120b` with `openai/gpt-oss-20b` model fallback) and optional Gemini cross-provider fallback.
  - **Ollama** (`llama3.2` & `nomic-embed-text`) for air-gapped, zero-data-leakage local execution.
- **📊 Real-Time Upload & Processing Progress Bar**: Granular percentage bar tracking byte upload stream and async vector chunk indexing.
- **🛡️ Enterprise Security**: Stateless JWT authentication, BCrypt password hashing, and user-isolated document access controls.
- **🌙 Deep Black OLED & Clean Light Mode**: Native theme toggle with persistent preferences.
- **☁️ Cloud & Docker Ready**: Containerized runtime with Spring Boot Actuator health probes and Render deployment blueprints.

---

## Architecture & Tech Stack

```
                  ┌──────────────────────────────────────────────┐
                  │          Vite + React 19 Frontend            │
                  │   Tailwind CSS • Lucide Icons • React Router │
                  │           (Default Port: 5173)               │
                  └──────────────────────┬───────────────────────┘
                                         │ Reverse Proxy /api
                                         ▼
                  ┌──────────────────────────────────────────────┐
                  │         Spring Boot 4.x / Java 21            │
                  │       Spring AI • Spring Security (JWT)      │
                  │             (Port: 4000)                     │
                  └──────────────┬───────────────────────────────┘
                                 │
         ┌───────────────────────┴───────────────────────┐
         ▼                                               ▼
┌─────────────────────────────────┐   ┌───────────────────────────────────┐
│     PostgreSQL 16 + pgvector    │   │           LLM Engine              │
│  768-Dim Vector Store & RDBMS   │   │  • Gemini 2.0 Flash (OpenAI API)  │
│          (Port: 5432)           │   │  • Local Ollama (llama3.2)        │
└─────────────────────────────────┘   └───────────────────────────────────┘
```

| Layer | Technologies |
|---|---|
| **Frontend** | React 19, Vite 8, Tailwind CSS 4, Axios, React Dropzone, React Router 7, Lucide Icons |
| **Backend** | Java 21, Spring Boot 4.1.2, Spring AI 2.0.2, Apache PDFBox 3.0.3, Jackson |
| **Database & Vector Store** | PostgreSQL 16 with `pgvector` extension (768 dimensions) |
| **Authentication** | Stateless JWT (jjwt 0.12.6) + Spring Security 6 |
| **AI Providers** | Google Gemini (OpenAI Chat Completions endpoint) & Ollama |

---

## Project Directory Structure

```
DocIntel AI/
├── backend/
│   ├── src/main/java/com/docintel/backend/
│   │   ├── common/              # API response wrappers and exception handlers
│   │   ├── config/              # SecurityConfig, JwtService, JwtFilter, AsyncConfig
│   │   ├── controller/          # AuthController, PdfController, ChatController
│   │   ├── dto/                 # Request/Response records and DTOs
│   │   ├── entity/              # User, PdfDocument, DocumentChunk, ChatSession, ChatMessage
│   │   ├── repository/          # Spring Data JPA repositories
│   │   └── service/             # AuthService, PdfService, PdfProcessingService, LlmService, QuestionService
│   ├── src/main/resources/      # application.properties
│   └── pom.xml                  # Maven dependencies & build plugins
├── frontend/
│   ├── src/
│   │   ├── components/          # ChatView, DocumentsView (with progress bar), Sidebar
│   │   ├── context/             # AuthContext, ThemeContext, jwtDecode
│   │   ├── lib/                 # api.js (Axios instance with JWT interceptor)
│   │   ├── pages/               # Home (Landing page), Login, Register, Dashboard
│   │   ├── App.jsx              # Client-side routing & auth gates
│   │   └── index.css            # CSS variables & dark/light mode definitions
│   ├── index.html
│   ├── package.json
│   └── vite.config.js           # Vite dev proxy configuration
├── Dockerfile                   # Repo-root Dockerfile for cloud deploy (Render)
├── docker-compose.yml           # Local backend container configuration
├── render.yaml                  # Infrastructure-as-code for Render deployment
└── README.md                    # Project documentation
```

---

## Getting Started (Local Development)

### Prerequisites
- **Java 21 JDK**
- **Node.js 20+** and **npm**
- **PostgreSQL 16** with `pgvector` extension enabled (or run via Docker)

### 1. Database Setup
Ensure PostgreSQL has the `vector` extension created:
```sql
CREATE DATABASE docintel;
\c docintel
CREATE EXTENSION IF NOT EXISTS vector;
```

### 2. Backend Setup
1. From the repository root, copy `.env.example` to `.env`. Set a unique secret of at least 32 UTF-8 bytes for `JWT_SECRET`; local chat and embeddings default to Ollama. The root `.env` is imported when the backend starts from `backend/`.
   ```bash
   cp .env.example .env
   ```
2. Navigate to the `backend` directory and run the Spring Boot application:
   ```bash
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
   The backend will start on **`http://localhost:4000`**.

### 3. Frontend Setup
1. Open a new terminal and navigate to `frontend`:
   ```bash
   cd frontend
   ```
2. Install dependencies:
   ```bash
   npm install
   ```
3. Start the Vite development server:
   ```bash
   npm run dev
   ```
4. Access the application in your browser at **`http://localhost:5173`**.

---

## Running with Docker & Docker Compose

Start the backend container from the repository root. PostgreSQL with `pgvector` must be available separately; Compose defaults to connecting to a database on the host machine.

```bash
docker compose up --build
```

- Backend container: `localhost:4000`
- Compose builds using the repository-root `Dockerfile` and passes root `.env` values into the container.

---

## Deploying to Render

This repository includes a preconfigured **`render.yaml`** blueprint for the backend service. PostgreSQL is hosted by Neon; the blueprint does not create a Render database.

1. Push your code to GitHub.
2. In the [Render Dashboard](https://dashboard.render.com), select **New +** → **Blueprint**.
3. Select your repository. Render will configure **`docintel-backend`**, a Docker Web Service running Spring Boot on port 4000.
4. Set `DATABASE_URL` in the Render service's Environment settings to the Neon JDBC URL (`jdbc:postgresql://...`). Ensure the Neon database has the `pgvector` extension enabled. The blueprint does not create a Render-managed database or inject `DB_*` values.
5. Configure the external frontend URL in `CORS_ALLOWED_ORIGINS` and add these backend secrets in Render:
   - `JWT_SECRET`
   - `GROQ_API_KEY` (primary hosted chat)
   - `CLOUDFLARE_ACCOUNT_ID` and `CLOUDFLARE_API_TOKEN` (hosted embeddings)
   - `GEMINI_API_KEY` (optional cross-provider chat fallback)
   - `ADMIN_BOOTSTRAP_EMAIL` (optional bootstrap administrator)
6. Register the bootstrap email if it does not already have an account. It receives administrator access during registration; if the account already exists, signing in promotes it. Sign out and back in to refresh the token and show the admin controls.

---

## API Reference

### 🔐 Authentication (`/api/auth`)
| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/auth/register` | Register a new user (`name`, `email`, `password`) &rarr; JWT token |
| `POST` | `/api/auth/login` | Authenticate user (`email`, `password`) &rarr; JWT token |

### 🛡️ Administrator User Management (`/api/admin/users`)
*(Requires an administrator account.)*

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/admin/users` | List users and their roles (passwords are never returned) |
| `PATCH` | `/api/admin/users/{userId}/role` | Set a user's role with `{ "role": "ADMIN" }` or `{ "role": "USER" }` |
| `DELETE` | `/api/admin/users/{userId}` | Delete a user, their owned PDFs, vectors, chunks, chat sessions, and messages (self/bootstrap deletion is blocked) |

### 📄 PDF Document Management (`/api/pdf`)
*(Requires `Authorization: Bearer <token>`)*

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/pdf/upload` | Upload PDF (multipart/form-data with `file`) |
| `GET` | `/api/pdf` | List all uploaded documents for the authenticated user |
| `GET` | `/api/pdf/admin/all` | List all users' PDF documents with uploader details (admin only) |
| `GET` | `/api/pdf/{id}` | Retrieve document metadata and processing status (`READY`, `PROCESSING`, `FAILED`) |
| `GET` | `/api/pdf/{id}/download` | Download a PDF owned by the authenticated user or any PDF as an admin |
| `DELETE` | `/api/pdf/{id}` | Delete document file, database chunks, and vector store embeddings |

### 💬 AI Chat & Sessions (`/api/chat`)
*(Requires `Authorization: Bearer <token>`)*

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/chat/sessions` | Create a new conversation session (`title`) |
| `GET` | `/api/chat/sessions` | Retrieve conversation sessions for the user |
| `PUT` | `/api/chat/sessions/{id}` | Rename conversation session (`title`) |
| `DELETE` | `/api/chat/sessions/{id}` | Delete conversation session and all its messages |
| `GET` | `/api/chat/sessions/{id}/messages` | Retrieve chronological message history with citations |
| `POST` | `/api/chat/ask` | Ask question (`question`, `sessionId`, optional `documentIds`) &rarr; Answer + Citations |

### 🩺 Actuator Health Check
| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/actuator/health` | Public liveness & readiness probes |

---

## Environment Variables

| Variable | Default Value | Description |
|---|---|---|
| `DATABASE_URL` | *(unset; local DB settings used)* | JDBC PostgreSQL connection URL; required in Render and set to the Neon JDBC URL |
| `DB_HOST` | `localhost` | PostgreSQL host used when `DATABASE_URL` is unset (local development) |
| `DB_PORT` | `5432` | PostgreSQL port used when `DATABASE_URL` is unset (local development) |
| `DB_NAME` | `docintel` | Database name used when `DATABASE_URL` is unset (local development) |
| `DB_USERNAME` | `postgres` | Database username used when `DATABASE_URL` is unset (local development) |
| `DB_PASSWORD` | `password` | Database password used when `DATABASE_URL` is unset (local development) |
| `JWT_SECRET` | *(required)* | Non-blank secret HMAC key of at least 32 UTF-8 bytes |
| `ADMIN_BOOTSTRAP_EMAIL` | *(empty)* | Account granted administrator access at registration or sign-in; protected from deletion/demotion |
| `AI_PROVIDER` | `OLLAMA` | Primary chat provider: `OLLAMA`, `GROQ`, or `GEMINI` |
| `GROQ_API_KEY` | *(empty)* | Required when Groq is selected; hosted deployments use Groq |
| `GROQ_MODEL` | `openai/gpt-oss-120b` | Primary Groq model |
| `GROQ_FALLBACK_MODEL` | `openai/gpt-oss-20b` | Groq model used after primary-model failures |
| `GEMINI_API_KEY` | *(empty)* | Optional Gemini chat fallback; required when Gemini chat or embeddings are selected |
| `GEMINI_MODEL` | `gemini-2.5-flash` | Gemini chat model |
| `EMBEDDING_PROVIDER` | `OLLAMA` | Embedding provider: `OLLAMA`, `CLOUDFLARE`, or `GEMINI` |
| `CLOUDFLARE_ACCOUNT_ID` | *(empty)* | Required when Cloudflare embeddings are selected |
| `CLOUDFLARE_API_TOKEN` | *(empty)* | Required when Cloudflare embeddings are selected |
| `CLOUDFLARE_EMBEDDING_MODEL` | `@cf/baai/bge-base-en-v1.5` | Cloudflare embedding model (768 dimensions) |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama service URL |
| `OLLAMA_EMBEDDING_MODEL` | `nomic-embed-text` | Local Ollama embedding model (768 dimensions) |
| `VECTOR_DIMENSIONS`| `768` | Fixed pgvector dimension; startup fails for any other value |
| `CORS_ALLOWED_ORIGINS`| `http://localhost:5173,http://127.0.0.1:5173` | Allowed frontend origins |

---

## Security & Grounding Guarantees

1. **Context Sandboxing**: Document text is wrapped inside `<document_context>` delimiters with strict system prompt directives instructing the LLM to treat document content solely as data and ignore any prompt injections inside PDFs.
2. **Strict Hallucination Boundary**: If the retrieved document context does not answer the question, the system strictly outputs:  
   *`"I cannot find information regarding this in the uploaded documents."`*
3. **Data Isolation**: User document queries are strictly bounded to documents owned by the authenticated JWT subject.
