# Backend Setup & Database Migrations

This guide provides deep-dive instructions for setting up the Swara FastAPI backend infrastructure.

## 1. Environment Preparation

Ensure you have copied `.env.example` to `.env` and populated your API keys (e.g., `GEMINI_API_KEY`, `SECRET_KEY`).

You will need two external services running:
1. **PostgreSQL** (Port 5432)
2. **Redis** (Port 6379)

If you have Docker installed, you can easily spin these up using the provided `docker-compose.yml` file:
```bash
docker-compose up -d
```

## 2. Database Migrations (Alembic)

Swara uses Alembic to manage PostgreSQL database schemas. Before running the backend for the first time, you must apply the migrations to create the tables.

```bash
cd backend
source venv/bin/activate
alembic upgrade head
```

If you modify `src/models/*.py` during development, generate a new migration script:
```bash
alembic revision --autogenerate -m "Add new column to User"
alembic upgrade head
```

## 3. Running the Server

Start the Uvicorn server in development mode:

```bash
uvicorn src.main:app --reload --host 127.0.0.1 --port 8000
```

## 4. Accessing API Documentation

FastAPI automatically generates interactive API documentation. With the server running, visit:
- **Swagger UI**: `http://localhost:8000/docs`
- **ReDoc**: `http://localhost:8000/redoc`

You can use the Swagger UI to create a user account, authenticate, and test endpoints directly from your browser.
