package org.tunelad;

import org.springframework.context.event.EventListener;
import org.tunelad.tune.event.TuneChanged;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TestTuneChangedRecorder {

    private final List<TuneChanged> events = new CopyOnWriteArrayList<>();

    @EventListener
    public void on(TuneChanged event) {
        events.add(event);
    }

    public List<TuneChanged> events() {
        return List.copyOf(events);
    }

    public void clear() {
        events.clear();
    }
}
