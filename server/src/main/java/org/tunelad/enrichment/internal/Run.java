package org.tunelad.enrichment.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What happened to the sources during one enrichment run: the ones that failed, and the ones asked and not yet
 * answered, which the total deadline of a request counts as unreachable too. Shared by the steps of one run.
 */
final class Run {

    private final Set<String> failed = new LinkedHashSet<>();

    private final Set<String> pending = new LinkedHashSet<>();

    synchronized void started(String source) {
        pending.add(source);
    }

    synchronized void finished(String source) {
        pending.remove(source);
    }

    synchronized void failed(String source) {
        pending.remove(source);
        failed.add(source);
    }

    /** The sources that failed or did not answer in time, in the order they did. */
    synchronized List<String> unreachable() {
        return List.copyOf(failed);
    }

    /** The sources that failed, and those still running: after a deadline they are all out of reach. */
    synchronized List<String> unreachableAtDeadline() {
        var all = new ArrayList<>(failed);
        pending.stream().filter(source -> !failed.contains(source)).forEach(all::add);
        return List.copyOf(all);
    }
}
