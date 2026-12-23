package com.cobbleascend.domain.v1;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A structure with a goal (docs/EXPEDITIONS-DESIGN.md): a few steps, each finished by collecting named marks (a generator started, a symbol found, a
 * boss beaten), and some hidden chests that are only ever counted. Pure rules with no Minecraft types: the mod reports what a player did, and this says
 * whether it counted, which step they are on, what the tracker reads and when a hint is due. Progress is one player's, at one structure.
 * {@code knownFor} names loot no other expedition has, said on arrival: the reason to seek out this one.
 */
public record Expedition(String id, String name, String goal, String knownFor, List<Step> steps, Set<String> secrets) {
    /** Steps every expedition ends with, and the mark of a step that has only one. Written into saves: never rename. */
    public static final String LEAD = "lead", VAULT = "vault", DONE = "done";

    /**
     * @param id        written into saves: never rename
     * @param task      what the tracker says, an order to the player: "Restart the generators"
     * @param marks     what has to be collected, in any order; written into saves: never rename
     * @param needs     steps that must be finished before this one's marks count
     * @param settledBy a later step that makes this one moot when finished ("" for none): a clue hunt is over once the puzzle it feeds is solved
     * @param hints     from a nudge to the plain answer
     */
    public record Step(String id, String task, Set<String> marks, Set<String> needs, String settledBy, List<String> hints) {
        public Step {
            marks = Set.copyOf(marks);
            needs = Set.copyOf(needs);
            hints = List.copyOf(hints);
            if (marks.isEmpty()) throw new IllegalArgumentException("Step " + id + " can never be finished: it has no marks");
            if (hints.isEmpty()) throw new IllegalArgumentException("Step " + id + " has no hint for a player who is stuck");
        }
    }

    /** What one player has done at one structure: the marks of every step, and the hidden chests, by name. */
    public record Progress(Map<String, Set<String>> marks, Set<String> secrets) {
        public static final Progress NONE = new Progress(Map.of(), Set.of());

        public Progress {
            var copy = new TreeMap<String, Set<String>>();
            marks.forEach((step, found) -> copy.put(step, Set.copyOf(found)));
            marks = java.util.Collections.unmodifiableMap(copy);
            secrets = Set.copyOf(secrets);
        }

        public Set<String> of(String step) { return marks.getOrDefault(step, Set.of()); }
    }

    /** What reporting a mark did. {@code missing} names the unfinished step that stood in the way, for the message the player gets. */
    public record Outcome(Progress progress, boolean counted, Optional<Step> finished, boolean complete, Optional<Step> missing) {}

    public Expedition {
        steps = List.copyOf(steps);
        secrets = Set.copyOf(secrets);
        if (steps.isEmpty()) throw new IllegalArgumentException("An expedition needs a step");
        var earlier = new HashSet<String>();
        var all = new HashSet<String>();
        for (var step : steps) if (!all.add(step.id())) throw new IllegalArgumentException("Step twice: " + step.id());
        for (var step : steps) {
            if (!earlier.containsAll(step.needs())) throw new IllegalArgumentException(step.id() + " needs a step that does not come before it");
            earlier.add(step.id());
            if (!step.settledBy().isEmpty() && (!all.contains(step.settledBy()) || earlier.contains(step.settledBy())))
                throw new IllegalArgumentException(step.id() + " must be settled by a later step");
        }
        for (var step : steps)
            for (var other : steps)
                if (step.settledBy().equals(other.id()) && other.needs().contains(step.id()))
                    throw new IllegalArgumentException(other.id() + " cannot both need and settle " + step.id());
    }

    public Step step(String stepId) {
        for (var step : steps) if (step.id().equals(stepId)) return step;
        throw new IllegalArgumentException("No step " + stepId + " in " + id);
    }

    public boolean finished(Step step, Progress progress) {
        return progress.of(step.id()).containsAll(step.marks())
                || !step.settledBy().isEmpty() && finished(step(step.settledBy()), progress);
    }

    public boolean complete(Progress progress) {
        return current(progress).isEmpty();
    }

    /** The step the tracker shows: the first unfinished one. Empty once everything is done. */
    public Optional<Step> current(Progress progress) {
        return steps.stream().filter(step -> !finished(step, progress)).findFirst();
    }

    /** The first unfinished step that has to come before {@code step}, if there is one. */
    public Optional<Step> missing(Step step, Progress progress) {
        return steps.stream().filter(other -> step.needs().contains(other.id()) && !finished(other, progress)).findFirst();
    }

    /** Reports that the player did something. A mark of a step whose turn has not come counts too, unless that step needs one that is not finished. */
    public Outcome mark(Progress progress, String stepId, String mark) {
        var step = step(stepId);
        if (!step.marks().contains(mark)) throw new IllegalArgumentException("No mark " + mark + " in " + stepId);
        var missing = missing(step, progress);
        if (missing.isPresent() || progress.of(stepId).contains(mark))
            return new Outcome(progress, false, Optional.empty(), complete(progress), missing);
        boolean before = finished(step, progress);
        var marks = new TreeMap<>(progress.marks());
        var found = new TreeSet<>(progress.of(stepId));
        found.add(mark);
        marks.put(stepId, found);
        var after = new Progress(marks, progress.secrets());
        return new Outcome(after, true, !before && finished(step, after) ? Optional.of(step) : Optional.empty(), complete(after), Optional.empty());
    }

    /** Records a hidden chest. The same progress comes back if it was known. */
    public Progress secret(Progress progress, String secret) {
        if (!secrets.contains(secret)) throw new IllegalArgumentException("No hidden chest " + secret + " in " + id);
        if (progress.secrets().contains(secret)) return progress;
        var found = new HashSet<>(progress.secrets());
        found.add(secret);
        return new Progress(progress.marks(), found);
    }

    // ---- what the player reads
    /** "Restart the generators 1/2"; a step with a single mark shows no count, and a finished expedition how many hidden chests are known. */
    public String tracker(Progress progress) {
        var now = current(progress);
        if (now.isEmpty()) return name + ": complete. " + secretsLine(progress);
        var step = now.get();
        return step.marks().size() == 1 ? step.task() : step.task() + " " + progress.of(step.id()).size() + "/" + step.marks().size();
    }

    /** How full the tracker's bar is, 0 to 1: every step weighs the same, and a part-done step counts for its share. */
    public float share(Progress progress) {
        double sum = 0;
        for (var step : steps) sum += finished(step, progress) ? 1 : (double) progress.of(step.id()).size() / step.marks().size();
        return (float) (sum / steps.size());
    }

    public String secretsLine(Progress progress) {
        return "Secrets found " + progress.secrets().size() + "/" + secrets.size();
    }

    // ---- hints
    /** Time inside the structure without progress before the first hint (five minutes), and between one hint and the next (three). */
    public static final int FIRST_HINT_TICKS = 5 * 60 * 20;
    public static final int NEXT_HINT_TICKS = 3 * 60 * 20;

    /** How many of a step's hints a player has earned after this long inside without progress. */
    public static int hintsDue(int idleTicks, int hints) {
        if (idleTicks < FIRST_HINT_TICKS) return 0;
        return Math.min(hints, 1 + (idleTicks - FIRST_HINT_TICKS) / NEXT_HINT_TICKS);
    }
}
