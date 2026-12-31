# Optional container packaging. Desktop capture/input requires deliberate host display access.
FROM python:3.12-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /app
RUN apt-get update && apt-get install -y --no-install-recommends \
    libx11-6 libxtst6 libxext6 libxrender1 && rm -rf /var/lib/apt/lists/*
COPY requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt
COPY pocketremote ./pocketremote
COPY web ./web
RUN useradd --create-home --uid 10001 pocketremote && chown -R pocketremote:pocketremote /app
USER pocketremote
EXPOSE 8765
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8765/api/health', timeout=3)" || exit 1
CMD ["python", "-m", "pocketremote"]
