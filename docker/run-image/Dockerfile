# The run image of the application (spring-boot:build-image, profile `image`): the buildpacks' tiny run image with ffmpeg
# and ffprobe, which waveforms and the renditions of formats a browser cannot play need (without them both stay
# pending). That stack has no shell and no package manager, hence static binaries.
FROM mwader/static-ffmpeg:7.1 AS ffmpeg

FROM paketobuildpacks/ubuntu-resolute-run-tiny:latest
USER root
COPY --from=ffmpeg /ffmpeg /ffprobe /usr/local/bin/
USER 1002:1001
