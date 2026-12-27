package com.dirges.kaleidoscope.tavern.mixology;

/** Optional batch facts, never a source of quality or effects. Empty/zero means not recorded. */
public record BrewOrigin(String brewer, int year) {
    public static final BrewOrigin UNKNOWN = new BrewOrigin("", 0);
    private static final long YEAR_TICKS = 365L * 24_000;

    public BrewOrigin {
        brewer = clean(brewer);
        year = Math.max(0, year);
    }

    private static String clean(String name) {
        if (name == null || name.length() > 32) return "";
        int end = name.length();
        while (end > 0) {
            int point = name.codePointBefore(end);
            if (point != '_' && point != '-' && point != '.' && !Character.isLetterOrDigit(point)) return "";
            end -= Character.charCount(point);
        }
        return name;
    }

    public BrewOrigin started(long fullTime) {
        int vintage = fullTime < 0 || fullTime >= YEAR_TICKS * Integer.MAX_VALUE
                ? 0 : (int) (fullTime / YEAR_TICKS) + 1;
        if (vintage == year) return this;
        if (vintage == 0 && brewer.isEmpty()) return UNKNOWN;
        return new BrewOrigin(brewer, vintage);
    }

    static BrewOrigin fromTags(Object brewer, Object year) {
        String name = brewer instanceof String text ? text : "";
        int vintage = year instanceof Integer value ? value : 0;
        if (name.isEmpty() && vintage <= 0) return UNKNOWN;
        return new BrewOrigin(name, vintage);
    }
}
