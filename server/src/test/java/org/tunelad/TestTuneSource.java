package org.tunelad;

import org.tunelad.tune.DanceType;
import org.tunelad.tune.internal.TuneSource;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Mutable thesession.org Tune source shared by API integration tests. */
public final class TestTuneSource implements TuneSource {

    private final Map<Integer, SourceTune> tunes = new ConcurrentHashMap<>();

    public TestTuneSource() {
        reset();
    }

    @Override
    public Mono<SourceTune> fetch(int sourceId) {
        if (sourceId == 500) {
            return Mono.error(new SourceUnavailableException("down", null));
        }
        return Mono.justOrEmpty(tunes.get(sourceId));
    }

    public void put(SourceTune tune) {
        tunes.put(tune.sourceId(), tune);
    }

    public void reset() {
        tunes.clear();
        put(new SourceTune(27, "Cooley's", List.of("Cooley's Reel"), null, DanceType.REEL, "Edorian",
                "X:1\nT:Cooley's\nM:4/4\nL:1/8\nK:Edor\nEBBA B2 EB|"));
        put(new SourceTune(28, "The Kesh", List.of(), null, DanceType.JIG, "Gmajor",
                "X:1\nT:The Kesh\nM:6/8\nL:1/8\nK:G\nGAB c2A|"));
    }
}
