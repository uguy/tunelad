package org.tunelad.track.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.account.AccountRef;
import org.tunelad.account.CurrentAccount;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.internal.TrackBatchService;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;
import org.tunelad.track.TrackService;
import org.tunelad.track.command.AddTrackCommand;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TrackControllerTest {

    private final TrackService service = mock(TrackService.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final TrackController controller = new TrackController(service, mock(TrackBatchService.class), currentAccount, mock(JsonMapper.class));

    @ParameterizedTest
    @CsvSource({
            "tune.mp3, MP3",
            "tune.m4a, M4A",
            "tune.ogg, OGG",
            "tune.flac, FLAC",
            "tune.wav, WAV",
            "tune.wma, WMA",
            "TUNE.FLAC, FLAC"
    })
    void upload_passes_the_format_from_the_filename_to_the_service(String filename, TrackFormat expected) {
        var account = new AccountRef("account-alice", "Alice Liddell", false);
        var file = mock(FilePart.class);
        var saved = new TrackDTO("track-1", "Tune", null, null, null, expected,
                new TrackOwner(account.id(), account.displayName()), null, List.of());
        when(file.filename()).thenReturn(filename);
        when(file.content()).thenReturn(Flux.empty());
        when(currentAccount.get()).thenReturn(Mono.just(account));
        when(service.execute(any(AddTrackCommand.class))).thenReturn(Mono.just(saved));

        StepVerifier.create(controller.create(null, null, null, null, null, null, null, null, null, null, null, file))
                .assertNext(response -> assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED))
                .verifyComplete();

        var command = ArgumentCaptor.forClass(AddTrackCommand.class);
        verify(service).execute(command.capture());
        assertThat(command.getValue().format()).isEqualTo(expected);
    }

    @Test
    void unsupported_extension_fails_before_authentication_or_storage() {
        var file = mock(FilePart.class);
        when(file.filename()).thenReturn("notes.txt");

        StepVerifier.create(controller.create(null, null, null, null, null, null, null, null, null, null, null, file))
                .expectErrorMatches(error -> error instanceof ResponseStatusException exception
                        && exception.getStatusCode().equals(HttpStatus.UNSUPPORTED_MEDIA_TYPE))
                .verify();

        verifyNoInteractions(currentAccount, service);
    }
}
