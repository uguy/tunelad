# syntax=docker/dockerfile:1
FROM rust:1-slim AS build
WORKDIR /build
# the dependencies first, so that a change of source does not rebuild them
COPY Cargo.toml Cargo.lock ./
COPY vendor ./vendor
RUN mkdir src && touch src/lib.rs && echo 'fn main() {}' > src/main.rs \
    && cargo build --release --locked && rm -rf src target/release/deps/identification* target/release/identification*
COPY src ./src
RUN touch src/lib.rs src/main.rs && cargo build --release --locked

FROM debian:stable-slim
# ffmpeg decodes whatever audio format a track was uploaded in
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 --home-dir /nonexistent --shell /usr/sbin/nologin identification \
    && mkdir -p /data && chown identification /data
COPY --from=build /build/target/release/identification /usr/local/bin/identification
# The tune index (about 33 MB) is downloaded on first start and kept on this volume
ENV INDEX_DIR=/data PORT=8090
VOLUME /data
USER identification
EXPOSE 8090
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=6 \
    CMD ["identification", "--healthcheck"]
ENTRYPOINT ["identification"]
