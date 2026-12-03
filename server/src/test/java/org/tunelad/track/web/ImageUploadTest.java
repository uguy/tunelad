package org.tunelad.track.web;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.tunelad.infrastructure.BadRequestException;
import reactor.test.StepVerifier;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** The rules of an image sent as a body: its type is decided by its bytes, and its size is bounded. */
class ImageUploadTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 1, 2, 3};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

    private static MockServerHttpRequest request(String declaredType, byte[] body) {
        return MockServerHttpRequest.put("/image").header(HttpHeaders.CONTENT_TYPE, declaredType).body(
                reactor.core.publisher.Flux.just(new org.springframework.core.io.buffer.DefaultDataBufferFactory().wrap(body)));
    }

    private static byte[] withSize(byte[] head, int size) {
        return Arrays.copyOf(head, size);
    }

    @Test
    void the_type_comes_from_the_bytes_not_from_the_declared_type() {
        StepVerifier.create(ImageUpload.read(request("image/png", JPEG)))
                .assertNext(image -> assertThat(image.contentType()).isEqualTo("image/jpeg")).verifyComplete();
        StepVerifier.create(ImageUpload.read(request("application/octet-stream", WEBP)))
                .assertNext(image -> assertThat(image.contentType()).isEqualTo("image/webp")).verifyComplete();
        StepVerifier.create(ImageUpload.read(request("image/jpeg", PNG)))
                .assertNext(image -> assertThat(image.contentType()).isEqualTo("image/png")).verifyComplete();
    }

    @Test
    void text_and_gif_are_not_images_of_an_accepted_type() {
        StepVerifier.create(ImageUpload.read(request("image/jpeg", "this is text".getBytes()))).expectError(BadRequestException.class).verify();
        StepVerifier.create(ImageUpload.read(request("image/gif", "GIF89a......".getBytes()))).expectError(BadRequestException.class).verify();
    }

    @Test
    void an_empty_body_is_refused() {
        StepVerifier.create(ImageUpload.read(MockServerHttpRequest.put("/image").build())).expectError(BadRequestException.class).verify();
    }

    @Test
    void the_largest_size_is_accepted_and_a_larger_one_is_cut_off() {
        StepVerifier.create(ImageUpload.read(request("image/png", withSize(PNG, ImageUpload.MAX_BYTES))))
                .assertNext(image -> assertThat(image.bytes()).hasSize(ImageUpload.MAX_BYTES)).verifyComplete();
        StepVerifier.create(ImageUpload.read(request("image/png", withSize(PNG, ImageUpload.MAX_BYTES + 1))))
                .expectError(DataBufferLimitException.class).verify();
    }
}
