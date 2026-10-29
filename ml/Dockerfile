# syntax=docker/dockerfile:1.7
#
# CPU image by default. The checkpoint is mounted at /models, not baked in:
# it is ignored by git and can be large. For the GPU variant, use
# docker-compose.reranker-gpu.yml (see ml/README.md).
ARG BASE_IMAGE=python:3.11-slim
FROM ${BASE_IMAGE}

# The CUDA base already contains PyTorch; the CPU image installs it below.
ARG INSTALL_TORCH=1
ARG TORCH_INDEX_URL=https://download.pytorch.org/whl/cpu

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    HF_HOME=/tmp/huggingface

WORKDIR /app

# libgomp is needed by the CPU torch wheel. The CUDA base already has it, but
# installing it there too is harmless and keeps one Dockerfile.
RUN apt-get update \
    && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt ./
RUN python -m pip install --upgrade pip \
    && python -m pip install -r requirements.txt \
    && if [ "$INSTALL_TORCH" = "1" ]; then \
         python -m pip install torch --index-url "$TORCH_INDEX_URL"; \
       fi

COPY common.py serve.py ./
RUN useradd --create-home --uid 10001 pelagic \
    && mkdir -p /models \
    && chown -R pelagic:pelagic /app /models

USER pelagic
EXPOSE 8090

HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=3 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8090/health', timeout=4)"

# RERANKER_MODEL, RERANKER_TOKEN and RERANKER_DEVICE are read by serve.py.
CMD ["python", "serve.py", "--host", "0.0.0.0", "--port", "8090"]
