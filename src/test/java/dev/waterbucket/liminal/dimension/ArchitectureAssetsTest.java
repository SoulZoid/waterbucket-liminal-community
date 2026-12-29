package dev.waterbucket.liminal.dimension;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.waterbucket.liminal.generation.ArchitecturalProfiles;
import dev.waterbucket.liminal.generation.Surface;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ArchitectureAssetsTest {
    private static final String ROOT = "/assets/waterbucket_liminal/";

    @Test
    void everySurfaceShipsItsModelAndAllReferencedTextures() throws IOException {
        JsonObject geometry = resource("geometry.json");
        for (Surface surface : Surface.values()) {
            // These surfaces resolve to vanilla blockstates in LiminalBlocks.
            if (surface == Surface.AIR || surface == Surface.WATER || surface == Surface.OFFICE_DIRECTORY
                    || surface == Surface.OFFICE_LIGHT_SOURCE) continue;
            String id = surface.name().toLowerCase(Locale.ROOT);
            JsonObject variants = resource("blockstates/" + id + ".json").getAsJsonObject("variants");
            Set<String> expected = new HashSet<>();
            boolean profile = ArchitecturalProfiles.collisionBoxes(surface) != null;
            String geometryId = switch (surface) {
                case OFFICE_CONTROL -> "wall_panel";
                case OFFICE_FIXTURE -> "fluorescent";
                default -> id;
            };
            if (!geometry.has(geometryId) && !profile) {
                expected.add("");
            } else {
                for (String direction : Set.of("north", "east", "south", "west")) {
                    if (surface == Surface.FLUORESCENT_FAULT || surface == Surface.OFFICE_FIXTURE
                            || surface == Surface.LIFT_CALL) {
                        expected.add("facing=" + direction + ",lit=false");
                        expected.add("facing=" + direction + ",lit=true");
                    } else {
                        expected.add("facing=" + direction);
                    }
                }
            }
            assertEquals(expected, variants.keySet(), id);
            var checked = new HashSet<String>();
            for (String key : variants.keySet()) {
                String modelId = variants.getAsJsonObject(key).get("model").getAsString();
                if (profile) {
                    // One empty model keeps native profile meshes free of overlaid voxel geometry.
                    assertEquals("waterbucket_liminal:block/profile_collision", modelId);
                } else if (surface == Surface.OFFICE_CONTROL) {
                    assertEquals("waterbucket_liminal:block/wall_panel", modelId);
                } else if (surface == Surface.OFFICE_FIXTURE) {
                    assertEquals("waterbucket_liminal:block/" + (key.endsWith("lit=true") ? "office_fixture_on" : "office_fixture_off"), modelId);
                } else if (surface == Surface.LIFT_CALL) {
                    assertEquals("waterbucket_liminal:block/" + (key.endsWith("lit=true") ? "lift_call_lit" : "lift_call"), modelId);
                } else {
                    assertTrue(modelId.startsWith("waterbucket_liminal:block/" + id), modelId);
                }
                if (checked.add(modelId)) checkTextures(modelId);
            }
        }
    }

    private void checkTextures(String modelId) throws IOException {
        JsonObject model = resource("models/" + modelId.substring(modelId.indexOf(':') + 1) + ".json");
        for (var property : model.getAsJsonObject("textures").entrySet()) {
            String target = property.getValue().getAsString();
            assertTrue(target.startsWith("waterbucket_liminal:block/"), target);
            String file = target.substring(target.indexOf(':') + 1) + ".png";
            try (var stream = getClass().getResourceAsStream(ROOT + "textures/" + file)) {
                assertNotNull(stream, file);
            }
        }
    }

    @Test
    void recessedOfficeFixtureLightsOnlyThePoweredDiffuser() throws IOException {
        var powered = resource("models/block/office_fixture_on.json").getAsJsonArray("elements");
        int emissiveParts = 0;
        for (var element : powered) {
            var part = element.getAsJsonObject();
            assertTrue(part.getAsJsonArray("from").get(1).getAsDouble() >= 15);
            assertTrue(part.getAsJsonArray("to").get(1).getAsDouble() <= 16);
            if (part.has("light_emission")) {
                emissiveParts++;
                assertEquals(15, part.get("light_emission").getAsInt());
                assertFalse(part.get("shade").getAsBoolean());
            }
        }
        assertEquals(1, emissiveParts);
        for (var element : resource("models/block/office_fixture_off.json").getAsJsonArray("elements")) {
            assertFalse(element.getAsJsonObject().has("light_emission"));
        }
    }

    @Test
    void fixtureLensEmitsWithoutMakingTheHousingUnlit() throws IOException {
        JsonObject fixture = resource("models/block/fluorescent.json");
        var elements = fixture.getAsJsonArray("elements");
        boolean emissive = false;
        boolean ordinary = false;
        for (var element : elements) {
            var entry = element.getAsJsonObject();
            emissive |= entry.has("light_emission") && entry.get("light_emission").getAsInt() == 15;
            ordinary |= !entry.has("light_emission");
        }
        assertTrue(emissive && ordinary);
        try (var stream = getClass().getResourceAsStream(ROOT + "textures/block/clear_glass.png")) {
            var image = ImageIO.read(stream);
            assertEquals(128, image.getWidth());
            assertEquals(128, image.getHeight());
            int alpha = image.getRGB(64, 64) >>> 24;
            assertTrue(alpha > 0 && alpha < 255, "Glass is genuinely translucent");
        }
    }

    private JsonObject resource(String path) throws IOException {
        try (var stream = getClass().getResourceAsStream(ROOT + path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
