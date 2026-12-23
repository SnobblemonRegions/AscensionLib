package com.cobbleascend.domain.v1;

import java.util.Objects;

/** One modifier rolled on a Charter: its catalog id and its level, I to III, or IV on a warped Charter. */
public record CharterModifier(String id, int level) {
    public static final int MAX_LEVEL = 3;
    public static final int WARPED_MAX_LEVEL = 4;

    public CharterModifier {
        Objects.requireNonNull(id);
        if (level < 1 || level > WARPED_MAX_LEVEL) throw new IllegalArgumentException("Invalid modifier level: " + level);
    }
}
