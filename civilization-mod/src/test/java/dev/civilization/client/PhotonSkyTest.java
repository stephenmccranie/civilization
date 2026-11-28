package dev.civilization.client;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PhotonSkyTest {
    private static final String COVERAGE="/shaders/include/sky/clouds/coverage_map.glsl",CONSTANTS="/shaders/include/fog/overworld/constants.glsl";
    @Test void photonCoverageCallsTheSharedFieldBeforeItsCallers(){
        String source="const float clouds_coverage_map_distortion = 0.8;\n\nfloat clouds_cumulus_local_coverage(vec2 pos) {\n    return pos.x;\n}\n\nfloat render(vec2 uv) { return clouds_cumulus_local_coverage(uv); }\n";
        String patched=PhotonSky.patch(COVERAGE,source);
        int field=patched.indexOf("float civilization_cloud_density(vec2 offset)"),wrapper=patched.indexOf("float clouds_cumulus_local_coverage(vec2 pos) { return civilization_cloud_density(pos / CLOUDS_SCALE); }");
        assertTrue(field>0&&wrapper>field&&wrapper<patched.indexOf("float render("),"Shared field and wrapper come before Photon's callers");
        assertTrue(patched.contains("float civilization_photon_local_coverage(vec2 pos) {\n    return pos.x;\n}"),"Photon's own coverage is kept under another name");
        assertTrue(patched.contains("uniform float civilizationCloudiness[9];"),"Cloudiness uniforms declared");
        assertFalse(PhotonSky.missing().contains("/include/sky/clouds/coverage_map.glsl"));
    }
    @Test void groundShadowsComeFromTheCumulusLayerAlone(){
        String source="float cloud_shadow = bicubic_filter(cloud_shadow_map, cloud_shadow_pos).x;";
        assertEquals("float cloud_shadow = bicubic_filter(cloud_shadow_map, cloud_shadow_pos).y;",PhotonSky.patch("C:/packs/photon/shaders/include/lighting/cloud_shadows.glsl",source));
    }
    @Test void photonWeatherIsTheServers(){
        String source="float weather_wind() {\n    return 0.5;\n}\n\nWeather get_weather() {\n    Weather weather;\n    return weather;\n}\n";
        String patched=PhotonSky.patch("/shaders/include/weather/core.glsl",source);
        assertTrue(patched.contains("uniform vec3 civilizationWeather;"),"Weather uniform declared");
        assertTrue(patched.contains("Weather get_weather() { return Weather(civilizationWeather.x, civilizationWeather.y, civilizationWeather.z); }"),"Photon's callers get the server's weather");
        assertTrue(patched.contains("Weather civilization_photon_weather() {\n    Weather weather;"),"Photon's own weather is kept under another name");
        assertArrayEquals(new float[]{.6f,.2f,.5f},PhotonSky.weather(17,0,0),1e-6f,"A clear mild afternoon is dry and a little warm");
        assertArrayEquals(new float[]{0,1,.5f},PhotonSky.weather(-25,1,1),1e-6f,"Rain under overcast is saturated, and deep cold is the coldest sky");
        assertEquals(1,PhotonSky.weather(60,.5f,0)[0],"Heat beyond the scale is the hottest sky");
    }
    @Test void mistIsMeasuredFromTheLand(){
        String constants="const float air_fog_volume_top = 320.0;\nconst float air_fog_volume_bottom = SEA_LEVEL - 24.0;\nconst vec2 air_fog_falloff_start =\n    vec2(AIR_FOG_RAYLEIGH_FALLOFF_START, AIR_FOG_MIE_FALLOFF_START) + SEA_LEVEL;\nconst vec2 air_fog_falloff_half_life = vec2(1.0);\n";
        assertEquals("uniform float civilizationLand; // the level the land lies at around the camera\n#define air_fog_volume_top (civilizationLand + 257.0)\n#define air_fog_volume_bottom (civilizationLand - 24.0)\n#define air_fog_falloff_start (vec2(AIR_FOG_RAYLEIGH_FALLOFF_START, AIR_FOG_MIE_FALLOFF_START) + civilizationLand)\nconst vec2 air_fog_falloff_half_life = vec2(1.0);\n",PhotonSky.patch(CONSTANTS,constants));
        String density="    const vec2 mul = -rcp(air_fog_falloff_half_life);\n    const vec2 add = -mul * air_fog_falloff_start;\n    density *= linear_step(air_fog_volume_bottom, SEA_LEVEL, world_pos.y);\n";
        for(String file:new String[]{"/shaders/include/fog/overworld/raymarched.glsl","/shaders/include/fog/overworld/analytic.glsl","/shaders/include/fog/lpv_fog.glsl"})
            assertEquals("    const vec2 mul = -rcp(air_fog_falloff_half_life);\n    vec2 add = -mul * air_fog_falloff_start;\n    density *= linear_step(air_fog_volume_bottom, civilizationLand, world_pos.y);\n",PhotonSky.patch(file,density),file);
    }
    @Test void undergroundIsRockOverheadWhereverPhotonAsks(){
        String program="uniform float biome_cave;\nfloat fade = 1.0 - biome_cave;\n";
        assertEquals("uniform float civilizationCave;\nfloat fade = 1.0 - civilizationCave;\n",PhotonSky.patch("/shaders/program/d4_deferred_shading.fsh",program));
        assertFalse(PhotonSky.missing().contains("biome_cave"));
    }
    @Test void nothingGlowsWhereNoLightReaches(){
        String source="    lighting += material.emission * emission_scale;\n    lighting += 0.15 * CAVE_LIGHTING_I * directional_lighting * ao *\n        (1.0 - light_levels.y * light_levels.y) * (1.0 - 0.7 * darknessFactor);\n    lighting += nightVision * night_vision_scale * directional_lighting * ao;\n";
        assertEquals("    lighting += material.emission * emission_scale;\n    \n    lighting += nightVision * night_vision_scale * directional_lighting * ao;\n",PhotonSky.patch("/shaders/include/lighting/diffuse_lighting.glsl",source));
    }
    @Test void undergroundAirIsDarkAndDampAirIsMistLitAtTheEye(){
        String source="const float cave_fog_density = 0.0033;\nconst vec3 cave_fog_color = vec3(0.033);\n    fog.rgb += cave_fog_color - cave_fog_color * cave_fog;\n";
        assertEquals("uniform vec2 civilizationDamp; // how damp the air is, and the light at the eye, each from 0 to 1\n#define cave_fog_density (0.0033 + 0.03 * civilizationDamp.x)\n#define cave_fog_color (0.18 * civilizationDamp.x * civilizationDamp.y * blocklight_color)\n    fog.rgb += cave_fog_color * (1.0 - spherical_fog(min(view_dist, 12.0), cave_fog_start, cave_fog_density * civilizationCave * float(!sky)));\n",
            PhotonSky.patch("/shaders/include/fog/simple_fog.glsl",source));
    }
    @Test void otherFilesAndUnrecognisedShapesPassUnchanged(){
        String other="float clouds_cumulus_local_coverage(vec2 pos) { return 1.0; }";
        assertSame(other,PhotonSky.patch("/shaders/include/sky/clouds/cumulus.glsl",other));
        assertSame(other,PhotonSky.patch("/shaders/include/sky/clouds/constants.glsl",other),"The clouds' constants are not the fog's");
        String changed="float clouds_cumulus_local_coverage(vec3 pos) { return 1.0; }";
        assertSame(changed,PhotonSky.patch(COVERAGE,changed));
        assertSame(changed,PhotonSky.patch(CONSTANTS,changed));
        assertNull(PhotonSky.patch(COVERAGE,null));
    }
}
