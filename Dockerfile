# Optional container packaging. Desktop capture/input requires deliberate host display access.
FROM rust:1.88-bookworm AS build
WORKDIR /src
COPY rust ./rust
COPY web ./web
RUN cargo build --manifest-path rust/Cargo.toml --release

FROM debian:bookworm-slim
ENV POCKETREMOTE_HOST=127.0.0.1 POCKETREMOTE_PORT=8765 POCKETREMOTE_SHARE=/data
RUN apt-get update && apt-get install -y --no-install-recommends \
    libx11-6 libxtst6 libxcb1 curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --uid 10001 pocketremote \
    && mkdir -p /data && chown -R pocketremote:pocketremote /data
WORKDIR /app
COPY --from=build /src/rust/target/release/pocketremote /usr/local/bin/pocketremote
USER pocketremote
EXPOSE 8765
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD curl -fsS http://127.0.0.1:8765/api/health >/dev/null || exit 1
CMD ["pocketremote"]
