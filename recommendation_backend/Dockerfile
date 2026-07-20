# syntax=docker/dockerfile:1
FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

WORKDIR /app

RUN addgroup --system app && adduser --system --ingroup app app

COPY pyproject.toml README.md ./

# Cài PyTorch bản CPU-only (khóa 2.13.0+cpu). Bản mặc định kéo theo ~2.9GB nvidia-* + 652MB
# triton (CUDA GPU) hoàn toàn vô dụng cho inference CPU -> ép +cpu để bỏ toàn bộ, image giảm ~3.5GB.
# --extra-index-url: torch +cpu lấy từ index PyTorch, các dep còn lại vẫn từ PyPI.
# Cache mount: wheel tái dùng giữa các lần build (sửa pyproject/code không phải tải lại).
RUN --mount=type=cache,target=/root/.cache/pip \
    pip install --upgrade pip \
    && pip install --extra-index-url https://download.pytorch.org/whl/cpu torch==2.13.0+cpu \
    && pip install .

COPY app ./app
COPY alembic ./alembic
COPY alembic.ini ./alembic.ini
COPY scripts ./scripts

RUN chmod +x ./scripts/*.sh

USER app
EXPOSE 8000

# Reconcile Alembic state (stamp head if schema exists but is unstamped) then
# upgrade, so an existing DB volume can never crash-loop the container.
CMD ["sh", "-c", "python -m app.core.db_migrate && uvicorn app.main:app --host 0.0.0.0 --port 8000"]
