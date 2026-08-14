package com.experimental.glyphgiftoy;

/**
 * Single source of truth for the list of built-in animations and their indices.
 * AnimationGenerator#getFrame(index, tick) switches on these same indices.
 * MainActivity, AddRuleActivity and RuleAdapter all read from here so the
 * three previously-hardcoded copies of animNames can never drift out of sync
 * with each other or with AnimationGenerator again.
 */
public final class AnimationRegistry {

    private AnimationRegistry() {}

    // Index positions matter - they are persisted in GlyphRule.animationIndex
    // and in GifGlyphToyService.selectedAnimation. Only append to the end;
    // never reorder or remove without a migration.
    public static final int ANIM_PULSE = 0;
    public static final int ANIM_SNOWFLAKES = 1;
    public static final int ANIM_RAIN = 2;
    public static final int ANIM_SPARKLES = 3;
    public static final int ANIM_ROTATING_FISH = 4;
    public static final int ANIM_RIPPLE = 5;
    public static final int ANIM_ORBIT = 6;
    public static final int ANIM_STARFIELD = 7;
    public static final int ANIM_PLASMA = 8;

    public static final String[] NAMES = {
            "Pulse",
            "Snowflakes",
            "Rain",
            "Sparkles",
            "Rotating Fish",
            "Ripple",
            "Orbit",
            "Starfield",
            "Plasma"
    };

    public static final int COUNT = NAMES.length;

    public static String nameFor(int index) {
        if (index < 0 || index >= NAMES.length) return "Unknown";
        return NAMES[index];
    }
}
