package org.tunelad.comment.web;

import org.junit.jupiter.api.Test;
import org.tunelad.account.CurrentAccount;
import org.tunelad.comment.internal.CommentService;
import org.tunelad.infrastructure.BadRequestException;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.stream.IntStream;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class CommentControllerTest {

    private final CommentService comments = mock(CommentService.class);
    private final CurrentAccount currentAccount = mock(CurrentAccount.class);
    private final CommentController controller = new CommentController(comments, currentAccount);

    @Test
    void rejects_empty_or_oversized_count_requests_before_querying() {
        var tooMany = IntStream.range(0, 101).mapToObj(Integer::toString).toList();

        StepVerifier.create(controller.countOfTracks(List.of()))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(controller.countOfTracks(tooMany))
                .expectError(BadRequestException.class)
                .verify();

        verifyNoInteractions(comments, currentAccount);
    }
}
