package dev.noen.swvehicles.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.noen.swvehicles.Kind;
import dev.noen.swvehicles.Molang;
import dev.noen.swvehicles.SWVehicles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Загрузка запечённой модели (.bin) и анимаций (формат Bedrock), плюс отрисовка. */
public final class VehicleModel {
    private static final Map<String, VehicleModel> CACHE = new HashMap<>();

    /** quads отсортированы по площади; near - сколько из них видно издали и совсем издали. */
    private record Bone(String name, int parent, float[] pivot, float[] rot, float[] quads, int[] lod) {}
    private record Track(float[] times, Molang.Expr[][] values) {
        float sample(float t, int axis, Map<String, Float> vars) {
            int n = times.length;
            if (t <= times[0]) return values[0][axis].eval(vars);
            for (int i = 1; i < n; i++) {
                if (t <= times[i]) {
                    float f = (t - times[i - 1]) / (times[i] - times[i - 1]);
                    return Mth.lerp(f, values[i - 1][axis].eval(vars), values[i][axis].eval(vars));
                }
            }
            return values[n - 1][axis].eval(vars);
        }
    }
    private record Channel(int bone, Track rotation, Track position, Track scale) {}
    public record Animation(float length, boolean loop, List<Channel> channels) {}

    private final Bone[] bones;
    private final Map<String, Animation> animations = new HashMap<>();

    public static VehicleModel get(Kind kind) { return get(kind.id, kind.id); }

    /** model - имя .bin, anims - имя файла анимаций или null. */
    public static VehicleModel get(String model, String anims) {
        return CACHE.computeIfAbsent(model, id -> new VehicleModel(id, anims));
    }

    public static void clearCache() { CACHE.clear(); }

    private static InputStream open(String path) throws IOException {
        return Minecraft.getInstance().getResourceManager()
                .getResourceOrThrow(new ResourceLocation(SWVehicles.ID, path)).open();
    }

    private VehicleModel(String id, String anims) {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(open("models/" + id + ".bin")))) {
            bones = new Bone[in.readInt()];
            for (int i = 0; i < bones.length; i++) {
                String name = in.readUTF();
                int parent = in.readInt();
                float[] pivot = floats(in, 3), rot = floats(in, 3);
                // на квад: 4 вершины (x,y,z,u,v) + нормаль
                float[] quads = floats(in, in.readInt() * 23);
                bones[i] = new Bone(name, parent, pivot, rot, sortByArea(quads), lodCounts(quads));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < bones.length; i++) index.put(bones[i].name, i);

        if (anims == null) return;

        try (Reader r = new InputStreamReader(open("animations/" + anims + ".animation.json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(r).getAsJsonObject().getAsJsonObject("animations");
            for (var entry : all.entrySet()) {
                JsonObject a = entry.getValue().getAsJsonObject();
                List<Channel> channels = new ArrayList<>();
                for (var b : a.getAsJsonObject("bones").entrySet()) {
                    Integer bone = index.get(b.getKey());
                    if (bone == null) continue;
                    JsonObject o = b.getValue().getAsJsonObject();
                    // знаки осей Bedrock -> Java
                    channels.add(new Channel(bone,
                            track(o.get("rotation"), -1, -1, 1),
                            track(o.get("position"), -1, 1, 1),
                            track(o.get("scale"), 1, 1, 1)));
                }
                String key = entry.getKey().substring(entry.getKey().lastIndexOf('.') + 1);
                boolean loop = a.has("loop") && a.get("loop").getAsJsonPrimitive().isBoolean() && a.get("loop").getAsBoolean();
                animations.put(key, new Animation(a.get("animation_length").getAsFloat(), loop, channels));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static float[] floats(DataInputStream in, int n) throws IOException {
        float[] f = new float[n];
        for (int i = 0; i < n; i++) f[i] = in.readFloat();
        return f;
    }

    /** Дорожка: число, выражение, [x, y, z] или {"время": значение}. */
    private static Track track(JsonElement json, float sx, float sy, float sz) {
        if (json == null) return null;
        TreeMap<Float, Molang.Expr[]> keys = new TreeMap<>();
        if (json.isJsonObject() && !json.getAsJsonObject().has("post")) {
            for (var e : json.getAsJsonObject().entrySet()) {
                keys.put(Float.parseFloat(e.getKey()), vector(e.getValue(), sx, sy, sz));
            }
        } else {
            keys.put(0f, vector(json, sx, sy, sz));
        }
        float[] times = new float[keys.size()];
        Molang.Expr[][] values = new Molang.Expr[keys.size()][];
        int i = 0;
        for (var e : keys.entrySet()) {
            times[i] = e.getKey();
            values[i++] = e.getValue();
        }
        return new Track(times, values);
    }

    private static Molang.Expr[] vector(JsonElement v, float sx, float sy, float sz) {
        if (v.isJsonObject()) v = v.getAsJsonObject().get("post");
        float[] sign = {sx, sy, sz};
        Molang.Expr[] out = new Molang.Expr[3];
        for (int i = 0; i < 3; i++) {
            JsonPrimitive p = (v.isJsonArray() ? v.getAsJsonArray().get(i) : v).getAsJsonPrimitive();
            float s = sign[i];
            if (p.isNumber()) {
                float n = p.getAsFloat() * s;
                out[i] = vars -> n;
            } else {
                Molang.Expr e = Molang.parse(p.getAsString());
                out[i] = vars -> e.eval(vars) * s;
            }
        }
        return out;
    }

    /** Складывает анимацию в позу. pose[кость] = {rx, ry, rz, px, py, pz, масштаб-1 по x, y, z}. */
    public void apply(float[][] pose, String name, float seconds) {
        apply(pose, name, seconds, 1, Map.of());
    }

    public void apply(float[][] pose, String name, float seconds, float weight, Map<String, Float> vars) {
        Animation a = animations.get(name);
        if (a == null || weight <= 0) return;
        float t = a.loop ? seconds % a.length : Math.min(seconds, a.length);
        for (Channel c : a.channels) {
            float[] p = pose[c.bone];
            for (int i = 0; i < 3; i++) {
                if (c.rotation != null) p[i] += c.rotation.sample(t, i, vars) * weight;
                if (c.position != null) p[i + 3] += c.position.sample(t, i, vars) * weight;
                if (c.scale != null) p[i + 6] = (1 + p[i + 6]) * (1 + (c.scale.sample(t, i, vars) - 1) * weight) - 1;
            }
        }
    }

    private static float area(float[] q, int o) {
        Vector3f a = new Vector3f(q[o + 10] - q[o], q[o + 11] - q[o + 1], q[o + 12] - q[o + 2]);
        Vector3f b = new Vector3f(q[o + 15] - q[o + 5], q[o + 16] - q[o + 6], q[o + 17] - q[o + 7]);
        return a.cross(b).length() / 2;
    }

    private static float[] sortByArea(float[] q) {
        Integer[] order = new Integer[q.length / 23];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparingDouble((Integer i) -> -area(q, i * 23)));
        float[] out = new float[q.length];
        for (int i = 0; i < order.length; i++) System.arraycopy(q, order[i] * 23, out, i * 23, 23);
        return out;
    }

    private static int[] lodCounts(float[] q) {
        int[] n = {q.length, 0, 0};
        for (int o = 0; o < q.length; o += 23) {
            float area = area(q, o);
            if (area >= 1) n[1] += 23;
            if (area >= 6) n[2] += 23;
        }
        return n;
    }

    /** Уровень детализации по расстоянию до камеры. */
    public static int detail(double distanceSqr) {
        return distanceSqr < 24 * 24 ? 0 : distanceSqr < 56 * 56 ? 1 : 2;
    }

    public int bone(String name) {
        for (int i = 0; i < bones.length; i++) if (bones[i].name.equals(name)) return i;
        return -1;
    }

    /** Сбрасывает кости перед анимацией, которая заменяет, а не дополняет позу. */
    public void clear(float[][] pose, String... names) {
        for (String name : names) {
            int i = bone(name);
            if (i >= 0) Arrays.fill(pose[i], 0);
        }
    }

    public void add(float[][] pose, String name, float rx, float ry, float rz) {
        int i = bone(name);
        if (i < 0) return;
        pose[i][0] += rx;
        pose[i][1] += ry;
        pose[i][2] += rz;
    }

    public Animation animation(String name) { return animations.get(name); }

    public float[][] newPose() { return new float[bones.length][9]; }

    public void render(PoseStack stack, VertexConsumer out, int light, float[][] pose, int detail) {
        render(stack, out, light, OverlayTexture.NO_OVERLAY, pose, new Matrix4f(), detail);
    }

    /** root - матрица для костей без родителя; возвращает матрицы всех костей. */
    public Matrix4f[] render(PoseStack stack, VertexConsumer out, int light, int overlay, float[][] pose, Matrix4f root, int detail) {
        Matrix4f base = stack.last().pose();
        Matrix3f normals = stack.last().normal();
        Matrix4f[] matrices = new Matrix4f[bones.length];
        Vector3f v = new Vector3f(), n = new Vector3f();
        for (int i = 0; i < bones.length; i++) {
            Bone b = bones[i];
            float[] p = pose[i];
            Matrix4f m = b.parent < 0 ? new Matrix4f(root) : new Matrix4f(matrices[b.parent]);
            m.translate(b.pivot[0] + p[3], b.pivot[1] + p[4], b.pivot[2] + p[5])
                    .rotateZ((b.rot[2] + p[2]) * Mth.DEG_TO_RAD)
                    .rotateY((b.rot[1] + p[1]) * Mth.DEG_TO_RAD)
                    .rotateX((b.rot[0] + p[0]) * Mth.DEG_TO_RAD)
                    .scale(1 + p[6], 1 + p[7], 1 + p[8])
                    .translate(-b.pivot[0], -b.pivot[1], -b.pivot[2]);
            matrices[i] = m;
            float[] q = b.quads;
            // один общий вектор и "быстрый" vertex(): без выделения памяти на каждую вершину
            for (int o = 0, end = b.lod[detail]; o < end; o += 23) {
                m.transformDirection(n.set(q[o + 20], q[o + 21], q[o + 22]));
                normals.transform(n);
                for (int k = o; k < o + 20; k += 5) {
                    base.transformPosition(m.transformPosition(v.set(q[k], q[k + 1], q[k + 2])));
                    out.vertex(v.x, v.y, v.z, 1, 1, 1, 1, q[k + 3], q[k + 4], overlay, light, n.x, n.y, n.z);
                }
            }
        }
        return matrices;
    }
}
