# The application image of the buildpack (./mvnw -pl server -DskipTests spring-boot:build-image) with ffmpeg and ffprobe
# on top. Its "tiny" stack has no shell and no package manager, hence static binaries: waveforms and the renditions of
# formats a browser cannot play need them (without them both stay pending).
ARG BASE
FROM mwader/static-ffmpeg:7.1 AS ffmpeg

FROM ${BASE}
USER root
COPY --from=ffmpeg /ffmpeg /ffprobe /usr/local/bin/
USER 1002:1001
