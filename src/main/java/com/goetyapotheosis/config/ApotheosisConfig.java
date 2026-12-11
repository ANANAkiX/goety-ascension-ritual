package com.goetyapotheosis.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 仪式时长、环绕镜头、文案等配置。
 */
public final class ApotheosisConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.IntValue DURATION_TICKS;
    public static final ForgeConfigSpec.ConfigValue<String> END_MESSAGE;
    public static final ForgeConfigSpec.IntValue RISE_START_OFFSET;
    public static final ForgeConfigSpec.IntValue HOVER_HEIGHT_ABOVE_CENTER;
    public static final ForgeConfigSpec.DoubleValue OVERHEAD_HEIGHT_ABOVE_HEAD;
    public static final ForgeConfigSpec.IntValue RITUAL_RANGE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMERA_CINEMATIC;
    public static final ForgeConfigSpec.BooleanValue ENABLE_INPUT_LOCK;
    public static final ForgeConfigSpec.DoubleValue FLOAT_SPEED_MULT;
    public static final ForgeConfigSpec.DoubleValue FLOAT_MODEL_SCALE;
    public static final ForgeConfigSpec.DoubleValue FLOAT_ORBIT_DISTANCE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_BLACK_OVERLAY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_PARTICLES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_AMBIENT_SOUND;
    public static final ForgeConfigSpec.IntValue ORBIT_PERIOD_TICKS;
    public static final ForgeConfigSpec.DoubleValue ORBIT_RADIUS;
    public static final ForgeConfigSpec.IntValue APPROACH_TICKS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Ascession ritual timing & anchors").push("ritual");
        DURATION_TICKS = builder
                .comment("Server-side ritual length in ticks (default 100s = 2000)")
                .defineInRange("durationTicks", 2000, 20, 12000);
        RISE_START_OFFSET = builder
                .comment("Ritual start height above altar (1 = standing on top of the altar)")
                .defineInRange("riseStartOffset", 1, 0, 16);
        HOVER_HEIGHT_ABOVE_CENTER = builder
                .comment("Hover height above the altar CENTER during the 60% hold phase (default 3 = center+3)")
                .defineInRange("hoverHeightAboveCenter", 3, 1, 20);
        OVERHEAD_HEIGHT_ABOVE_HEAD = builder
                .comment("Floating items' orbit/merge height above the player's HEAD (default 3 = head+3)")
                .defineInRange("overheadHeightAboveHead", 3.0, 1.0, 20.0);
        RITUAL_RANGE = builder
                .comment("Horizontal search range for dark altar (0 = use Goety RitualRange if loaded, else 16)")
                .defineInRange("ritualRange", 0, 0, 64);
        builder.pop();

        builder.comment("Camera orbit (moon-around-earth style)").push("camera");
        ORBIT_PERIOD_TICKS = builder
                .comment("Ticks per full 360 orbit (200 = 10 seconds)")
                .defineInRange("orbitPeriodTicks", 200, 20, 12000);
        ORBIT_RADIUS = builder
                .comment("Orbit radius in blocks")
                .defineInRange("orbitRadius", 5.0, 1.0, 16.0);
        APPROACH_TICKS = builder
                .comment("Last N ticks: camera closes in and player descends (200 = 10s)")
                .defineInRange("approachTicks", 200, 20, 6000);
        ENABLE_CAMERA_CINEMATIC = builder.comment("Orbit camera").define("cinematicCamera", true);
        ENABLE_INPUT_LOCK = builder.comment("Cancel all keys/mouse including ESC").define("lockInput", true);
        builder.pop();

        builder.comment("Floating ritual items (halo / will / needle / fragments)").push("floatItems");
        FLOAT_SPEED_MULT = builder
                .comment("Orbit speed multiplier at end of ritual (1.0 = no accel; 2.0 = twice as fast)")
                .defineInRange("floatSpeedMult", 2.0, 1.0, 8.0);
        FLOAT_MODEL_SCALE = builder
                .comment("Render scale of floating item models (1.5 ≈ 30% smaller than default 2.2)")
                .defineInRange("floatModelScale", 1.5, 0.5, 4.0);
        FLOAT_ORBIT_DISTANCE = builder
                .comment("Orbit radius (blocks) from player at ritual start; shrinks toward end")
                .defineInRange("floatOrbitDistance", 7.0, 2.0, 32.0);
        builder.pop();

        builder.comment("UI / client presentation").push("client");
        END_MESSAGE = builder
                .comment("Centered title after ritual finishes (halo equipped).")
                .define("endMessage", "登神之路 万般艰苦");
        ENABLE_BLACK_OVERLAY = builder.comment("Fullscreen black fade in/out").define("blackOverlay", true);
        ENABLE_PARTICLES = builder.comment("Custom converging + pedestal stream particles (no FLASH)").define("particles", true);
        ENABLE_AMBIENT_SOUND = builder.comment("Loop ritual drone").define("ambientSound", true);
        builder.pop();

        SPEC = builder.build();
    }

    private ApotheosisConfig() {
    }
}
