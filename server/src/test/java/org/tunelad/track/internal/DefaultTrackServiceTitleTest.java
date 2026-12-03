package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.TrackFormat;
import org.tunelad.track.TrackOwner;
import org.tunelad.track.command.AddTrackCommand;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultTrackServiceTitleTest {

    @Test
    void uses_the_filename_without_its_directory_or_extension() {
        assertThat(titleFrom(null, "folder\\Knees_Up.MP3")).isEqualTo("Knees_Up");
    }

    @Test
    void uses_untitled_when_the_filename_has_no_basename() {
        assertThat(titleFrom(null, "folder/")).isEqualTo("Untitled");
    }

    @Test
    void blank_title_uses_the_filename() {
        assertThat(titleFrom("  ", "folder/Knees_Up.mp3")).isEqualTo("Knees_Up");
    }

    @Test
    void truncates_a_filename_derived_title_to_eighty_characters() {
        assertThat(titleFrom(null, "a".repeat(120) + ".mp3")).isEqualTo("a".repeat(80));
    }

    @Test
    void preserves_a_supplied_title() {
        assertThat(titleFrom("A deliberately long title", "ignored.mp3")).isEqualTo("A deliberately long title");
    }

    private static String titleFrom(String title, String fileName) {
        var command = new AddTrackCommand(title, fileName, null, null, null, null, null, Flux.empty(),
                TrackFormat.MP3, new TrackOwner("account-alice", "Alice Liddell"));
        return DefaultTrackService.titleOf(command);
    }
}
