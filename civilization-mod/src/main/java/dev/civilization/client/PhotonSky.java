package dev.civilization.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Photon draws the server's sky. Its cumulus coverage comes from {@code cloud_cover.glsl} and ground cloud shadows
 * from that layer alone, so the cloud a player sees shading them is the one the server shades them with. Its weather
 * is the server's ({@link #weather}), so its other cloud layers, haze, rainbows and shafts of light follow the
 * district's. Its mist and haze are measured from the land around the camera, and it is underground wherever rock
 * is overhead ({@link Land}), where the pack measures both from sea level. Where no light reaches it is dark: the
 * glow the pack gives every place without sky light, and the grey of its underground air, are removed. Underground
 * air near water is a mist, thicker the nearer the water, that shows only by the light at the eye. Other packs, and
 * Photon files this does not recognise, pass through unchanged.
 */
public final class PhotonSky {
    private static final Logger LOG = LoggerFactory.getLogger("Civilization/PhotonSky");
    private static final Pattern COVERAGE = Pattern.compile("float\\s+clouds_cumulus_local_coverage\\s*\\(\\s*vec2\\s+pos\\s*\\)");
    private static final String SHADOW = "bicubic_filter(cloud_shadow_map, cloud_shadow_pos).x;";
    private static final String CUMULUS_SHADOW = "bicubic_filter(cloud_shadow_map, cloud_shadow_pos).y;";
    private static final Pattern WEATHER = Pattern.compile("Weather\\s+get_weather\\s*\\(\\s*\\)");
    private static final String FOG_TOP = "const float air_fog_volume_top = 320.0;";
    private static final String FOG_BOTTOM = "const float air_fog_volume_bottom = SEA_LEVEL - 24.0;";
    private static final Pattern FOG_START = Pattern.compile(
            "const\\s+vec2\\s+air_fog_falloff_start\\s*=\\s*(vec2\\(AIR_FOG_RAYLEIGH_FALLOFF_START,\\s*AIR_FOG_MIE_FALLOFF_START\\))\\s*\\+\\s*SEA_LEVEL;");
    private static final String FOG_FALLOFF = "const vec2 add = -mul * air_fog_falloff_start;";
    // Underground air dims what lies far off, and the pack has it glow grey everywhere.
    private static final String CAVE_FOG_DENSITY = "const float cave_fog_density = 0.0033;";
    private static final String CAVE_FOG_COLOR = "const vec3 cave_fog_color = vec3(0.033);";
    private static final String CAVE_FOG_GLOW = "fog.rgb += cave_fog_color - cave_fog_color * cave_fog;";
    private static final Pattern CAVE_GLOW = Pattern.compile("lighting\\s*\\+=\\s*0\\.15\\s*\\*\\s*CAVE_LIGHTING_I[^;]*;");
    // Photon's own measure of how far underground the camera is, which every file that reads it declares for itself.
    private static final String CAVE = "biome_cave";
    private static final String FIELD = read();
    /** The pack files the sky comes from, by the end of their path, each with its rewrite: null for a shape it does not recognise. */
    private static final Map<String, UnaryOperator<String>> REWRITES = Map.of(
            "/include/sky/clouds/coverage_map.glsl", PhotonSky::coverage,
            "/include/lighting/cloud_shadows.glsl", source -> source.contains(SHADOW) ? source.replace(SHADOW, CUMULUS_SHADOW) : null,
            "/include/weather/core.glsl", PhotonSky::serverWeather,
            "/include/lighting/diffuse_lighting.glsl", PhotonSky::dark,
            "/include/fog/simple_fog.glsl", PhotonSky::mist,
            "/include/fog/overworld/constants.glsl", PhotonSky::fogLevels,
            "/include/fog/overworld/raymarched.glsl", PhotonSky::fogFromLand,
            "/include/fog/overworld/analytic.glsl", PhotonSky::fogFromLand,
            "/include/fog/lpv_fog.glsl", PhotonSky::fogFromLand);
    private static final Set<String> patched = ConcurrentHashMap.newKeySet();

    private PhotonSky() {}

    private static String read() {
        try (var in = PhotonSky.class.getResourceAsStream("/assets/civilization/shaders/cloud_cover.glsl")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The source Iris reads for a pack file, rewritten if it is one of the Photon files the sky comes from. */
    public static String patch(String path, String source) {
        if (source == null) return null;
        for (var file : REWRITES.entrySet()) {
            if (!path.endsWith(file.getKey())) continue;
            String rewritten = file.getValue().apply(source);
            if (rewritten == null) LOG.warn("Shared sky incomplete: {} does not have the expected Photon v1.3b shape; the pack draws its own there", path);
            else {
                patched.add(file.getKey());
                source = rewritten;
            }
        }
        if (!source.contains(CAVE)) return source;
        patched.add(CAVE);
        return source.replace(CAVE, "civilizationCave");
    }

    /** What of the sky Photon has not been given so far, by pack file or by the name it reads; it draws the server's sky once there is none. */
    public static Set<String> missing() {
        var missing = new TreeSet<>(REWRITES.keySet());
        missing.add(CAVE);
        missing.removeAll(patched);
        return missing;
    }

    /**
     * Photon's weather where the outdoor air is {@code airC} degrees Celsius, {@code cloudiness} of the sky holds
     * cloud and rain falls at strength {@code rain}: its temperature, humidity and wind, each from 0 to 1. Cloud cover
     * stands for the air's moisture. No wind is simulated, so Photon's middle wind holds.
     */
    public static float[] weather(float airC, float cloudiness, float rain) {
        return new float[] {Math.clamp((airC + 10) / 45, 0, 1), Math.clamp(.2f + .6f * cloudiness + .2f * rain, 0, 1), .5f};
    }

    // Photon's own coverage stays below under another name, so its callers further down see the shared field.
    private static String coverage(String source) {
        var match = COVERAGE.matcher(source);
        if (!match.find()) return null;
        return source.substring(0, match.start()) + FIELD
                + "\nfloat clouds_cumulus_local_coverage(vec2 pos) { return civilization_cloud_density(pos / CLOUDS_SCALE); }\n"
                + "float civilization_photon_local_coverage(vec2 pos)" + source.substring(match.end());
    }

    // Photon's own weather, drawn from noise, stays below under another name.
    private static String serverWeather(String source) {
        var match = WEATHER.matcher(source);
        if (!match.find()) return null;
        return source.substring(0, match.start())
                + "uniform vec3 civilizationWeather; // temperature, humidity and wind, each from 0 to 1\n"
                + "Weather get_weather() { return Weather(civilizationWeather.x, civilizationWeather.y, civilizationWeather.z); }\n"
                + "Weather civilization_photon_weather()" + source.substring(match.end());
    }

    private static String dark(String source) {
        var glow = CAVE_GLOW.matcher(source);
        return glow.find() ? glow.replaceFirst("") : null;
    }

    // Damp air is up to ten times as thick, and glows only as far as a carried light reaches into it.
    private static String mist(String source) {
        if (!source.contains(CAVE_FOG_DENSITY) || !source.contains(CAVE_FOG_COLOR) || !source.contains(CAVE_FOG_GLOW)) return null;
        return source.replace(CAVE_FOG_DENSITY, "uniform vec2 civilizationDamp; // how damp the air is, and the light at the eye, each from 0 to 1\n"
                        + "#define cave_fog_density (0.0033 + 0.03 * civilizationDamp.x)")
                .replace(CAVE_FOG_COLOR, "#define cave_fog_color (0.18 * civilizationDamp.x * civilizationDamp.y * blocklight_color)")
                .replace(CAVE_FOG_GLOW, "fog.rgb += cave_fog_color * (1.0 - spherical_fog(min(view_dist, 12.0), cave_fog_start, cave_fog_density * biome_cave * float(!sky)));");
    }

    // The fog volume keeps its depth and its falloff; only the level they are measured from moves.
    private static String fogLevels(String source) {
        var start = FOG_START.matcher(source);
        if (!source.contains(FOG_TOP) || !source.contains(FOG_BOTTOM) || !start.find()) return null;
        return start.replaceFirst(Matcher.quoteReplacement("#define air_fog_falloff_start (" + start.group(1) + " + civilizationLand)"))
                .replace(FOG_TOP, "uniform float civilizationLand; // the level the land lies at around the camera\n"
                        + "#define air_fog_volume_top (civilizationLand + 257.0)")
                .replace(FOG_BOTTOM, "#define air_fog_volume_bottom (civilizationLand - 24.0)");
    }

    private static String fogFromLand(String source) {
        if (!source.contains(FOG_FALLOFF)) return null;
        return source.replace(FOG_FALLOFF, FOG_FALLOFF.substring("const ".length())).replace("SEA_LEVEL", "civilizationLand");
    }
}
