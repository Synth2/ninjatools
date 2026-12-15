package net.homer.ninjatools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A model taken from a 1.12 addon (tools/model112.py turns its compiled ModelBiped into
 * assets/ninjatools/models/imported/<name>.json): root parts by name, each built into ModelParts with the same pivots,
 * rotations and cubes (1.12's ModelBox and 1.20's Cube share UV layout and mirroring). Client only.
 *
 * SRG names: f_104200_..f_104202_ x/y/z, f_104203_..f_104205_ xRot/yRot/zRot.
 */
final class ImportedModel {
    private static final Logger LOG = LogManager.getLogger("ninjatools/imported");
    final Map<String, ModelPart> parts = new HashMap<>();

    private ImportedModel() {
    }

    /** Null (logged) if the file is missing or broken. */
    static ImportedModel load(String name) {
        String path = "/assets/ninjatools/models/imported/" + name + ".json";
        try (InputStream in = ImportedModel.class.getResourceAsStream(path)) {
            if (in == null) {
                LOG.error("No imported model {}", path);
                return null;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            float texW = root.get("texW").getAsFloat(), texH = root.get("texH").getAsFloat();
            ImportedModel model = new ImportedModel();
            int cubes = 0;
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("parts").entrySet()) {
                ModelPart part = part(e.getValue().getAsJsonObject(), texW, texH);
                model.parts.put(e.getKey(), part);
                cubes += count(e.getValue().getAsJsonObject());
            }
            LOG.info("Imported model {}: {} parts, {} cubes", name, model.parts.size(), cubes);
            return model;
        } catch (Exception ex) {
            LOG.error("Imported model {} failed to load", name, ex);
            return null;
        }
    }

    private static int count(JsonObject p) {
        int n = p.getAsJsonArray("cubes").size();
        for (JsonElement c : p.getAsJsonArray("children")) {
            n += count(c.getAsJsonObject());
        }
        return n;
    }

    private static ModelPart part(JsonObject p, float texW, float texH) {
        List<ModelPart.Cube> cubes = new ArrayList<>();
        for (JsonElement el : p.getAsJsonArray("cubes")) {
            JsonArray c = el.getAsJsonArray();
            float grow = c.get(8).getAsFloat();
            cubes.add(new ModelPart.Cube(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsFloat(), c.get(3).getAsFloat(),
                    c.get(4).getAsFloat(), c.get(5).getAsFloat(), c.get(6).getAsFloat(), c.get(7).getAsFloat(), grow, grow, grow,
                    c.get(9).getAsBoolean(), texW, texH, EnumSet.allOf(Direction.class)));
        }
        Map<String, ModelPart> children = new HashMap<>();
        int i = 0;
        for (JsonElement el : p.getAsJsonArray("children")) {
            children.put("c" + i++, part(el.getAsJsonObject(), texW, texH));
        }
        ModelPart part = new ModelPart(cubes, children);
        JsonArray pivot = p.getAsJsonArray("pivot"), rot = p.getAsJsonArray("rot");
        part.f_104200_ = pivot.get(0).getAsFloat();
        part.f_104201_ = pivot.get(1).getAsFloat();
        part.f_104202_ = pivot.get(2).getAsFloat();
        part.f_104203_ = rot.get(0).getAsFloat();
        part.f_104204_ = rot.get(1).getAsFloat();
        part.f_104205_ = rot.get(2).getAsFloat();
        return part;
    }

    /** Draws root part `name` posed like `like` (a part of the player's model), if it exists. */
    void draw(String name, ModelPart like, com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer out,
              int light) {
        ModelPart part = parts.get(name);
        if (part != null) {
            part.m_104315_(like);
            part.m_104301_(pose, out, light, net.minecraft.client.renderer.texture.OverlayTexture.f_118083_);
        }
    }

    /** A single box part (texture w x h), for simple overlays. */
    static ModelPart box(int u, int v, float x, float y, float z, float w, float h, float d, float grow, float texW, float texH) {
        List<ModelPart.Cube> cubes = new ArrayList<>();
        cubes.add(new ModelPart.Cube(u, v, x, y, z, w, h, d, grow, grow, grow, false, texW, texH, EnumSet.allOf(Direction.class)));
        return new ModelPart(cubes, new HashMap<>());
    }
}
