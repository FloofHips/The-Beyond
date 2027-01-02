package com.thebeyond.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.thebeyond.TheBeyond;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.client.compat.VeilCompat;
import com.thebeyond.common.block.MirrorBlock;
import com.thebeyond.common.block.blockentities.MirrorBlockEntity;
import com.thebeyond.common.entity.RiftEntity;
import com.thebeyond.common.registry.BeyondRenderTypes;
import com.thebeyond.common.registry.BeyondShaders;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MirrorReflection {
    private static final int MAX_PLANES = 32;

    private static final int TINT_R = 202, TINT_G = 222, TINT_B = 234;
    private static final float ALPHA_NEAR = 0.7f;
    private static final float ALPHA_FAR = 0.0f;
    private static final int MAX_REFLECTED_ENTITIES = 16;
    private static final int MAX_SUBDIV = 32;
    private static final float SUBDIV_TARGET_PX = 24.0f; // each piece distorts the picture a bit, too little to see at this size

    private static final float[] LOD_FRACS = {1.0f, 0.5f, 0.25f, 0.125f};
    private static final double[] LOD_BANDS = {5.0, 6.5, 8.0};
    private static final float RENDER_DIST = 11.0f;

    private static final double OCCLUDER_MARGIN = 2.5;
    private static final int MAX_OCCLUDER_BLOCKS = 512;

    private static final int BORDER_DIM = 32;
    private static final boolean[] BORDER_OCC = new boolean[BORDER_DIM * BORDER_DIM * BORDER_DIM];
    private static final float BORDER_SHADE = 0.05f;
    private static final int BLOB_TESS = 8;
    private static final float[] BLOB_AL = new float[(BLOB_TESS + 1) * (BLOB_TESS + 1)];
    private static final float BLOB_PEAK = 0.27f;
    private static final float BLOB_R_NEAR = 1.4f;
    private static final float BLOB_R_FAR = 0.7f;
    private static final float BLOB_GROW_DIST = 5.0f;
    private static final int MAX_BLOB_FACES = 600;
    private static final double NEAR_ENTITY = 0.85;
    private static final boolean DEBUG_SHADE = false;

    private static final int ENTITY_REFRESH_TICKS = 4;

    private static final Vec3[] FACE_NORMALS = new Vec3[6];

    static {
        for (Direction d : Direction.values()) {
            FACE_NORMALS[d.ordinal()] = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
        }
    }

    private static Slot[] slots;

    private static final java.util.Map<BlockState, float[]> OCCLUDER_MODEL_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static final Long2ObjectOpenHashMap<net.minecraft.world.level.chunk.LevelChunk> LOS_CHUNK_CACHE =
            new Long2ObjectOpenHashMap<>();
    private static final Object2IntOpenHashMap<Entity> LIGHT_CACHE = new Object2IntOpenHashMap<>();

    private MirrorReflection() {
    }

    public record PlaneKey(Direction facing, int coord) {
    }

    public static final class Slot {
        private final ResourceLocation texture;
        private final FboTexture fboTexture;
        private TextureTarget target;
        private boolean valid;
        private boolean packPath;
        private float fade;
        private final Matrix4f sampleVP = new Matrix4f();
        private PlaneKey key;
        private List<Entity> reflectedCache;
        private long reflectedTick = Long.MIN_VALUE;
        private PlaneKey reflectedCacheKey;

        private Slot(int index) {
            this.texture = ResourceLocation.fromNamespaceAndPath(TheBeyond.MODID, "mirror_reflection_" + index);
            this.fboTexture = new FboTexture();
        }

        public ResourceLocation texture() {
            return texture;
        }

        public boolean packPath() {
            return packPath;
        }

        public Matrix4f sampleVP() {
            return sampleVP;
        }
    }

    private static final class PlaneInfo {
        Vec3 normal;
        Vec3 point;
        double minDistSq;
        boolean inFrustum;

        PlaneInfo(Vec3 normal, Vec3 point, double minDistSq) {
            this.normal = normal;
            this.point = point;
            this.minDistSq = minDistSq;
        }
    }

    public static PlaneKey planeKey(BlockPos pos, Direction facing) {
        int coord = switch (facing) {
            case DOWN -> pos.getY();
            case UP -> pos.getY() + 1;
            case NORTH -> pos.getZ();
            case SOUTH -> pos.getZ() + 1;
            case WEST -> pos.getX();
            case EAST -> pos.getX() + 1;
        };
        return new PlaneKey(facing, coord);
    }

    public static Slot slotFor(PlaneKey key) {
        if (slots == null) {
            return null;
        }
        for (Slot s : slots) {
            if (s.valid && key.equals(s.key)) {
                return s;
            }
        }
        return null;
    }

    public static void capture(Matrix4f projIn, Matrix4f viewIn, Camera camera, Frustum frustum, float partialTick) {
        if (ShaderCompatLib.isShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LOS_CHUNK_CACHE.clear();
        LIGHT_CACHE.clear();
        if (slots == null) {
            slots = new Slot[MAX_PLANES];
            for (int i = 0; i < MAX_PLANES; i++) {
                slots[i] = new Slot(i);
            }
        }
        for (Slot s : slots) {
            s.valid = false;
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        double px = Mth.lerp(partialTick, player.xOld, player.getX());
        double py = Mth.lerp(partialTick, player.yOld, player.getY());
        double pz = Mth.lerp(partialTick, player.zOld, player.getZ());
        Vec3 pp = new Vec3(px, py, pz);

        Map<PlaneKey, PlaneInfo> planes = new HashMap<>();
        for (MirrorBlockEntity be : MirrorBlockEntity.LOADED) {
            if (!isInChunk(be, mc.level)) {
                MirrorBlockEntity.LOADED.remove(be);
                continue;
            }
            BlockState st = be.getBlockState();
            if (!(st.getBlock() instanceof MirrorBlock)) {
                continue;
            }
            BlockPos pos = be.getBlockPos();
            double bx = pos.getX(), by = pos.getY(), bz = pos.getZ();
            boolean visible = frustum.isVisible(new AABB(bx - 0.5, by - 0.5, bz - 0.5, bx + 1.5, by + 1.5, bz + 1.5));
            for (Direction f : MirrorBlock.reflectiveFaces(st)) {
                Vec3 normal = FACE_NORMALS[f.ordinal()];
                Vec3 faceCenter = new Vec3(bx + 0.5 + normal.x * 0.5, by + 0.5 + normal.y * 0.5, bz + 0.5 + normal.z * 0.5);
                double dsq = faceCenter.distanceToSqr(pp);
                PlaneKey key = planeKey(pos, f);
                PlaneInfo info = planes.get(key);
                if (info == null) {
                    info = new PlaneInfo(normal, faceCenter, dsq);
                    planes.put(key, info);
                } else if (dsq < info.minDistSq) {
                    info.minDistSq = dsq;
                    info.point = faceCenter;
                }
                if (visible) {
                    info.inFrustum = true;
                }
            }
        }
        if (planes.isEmpty()) {
            return;
        }

        List<Map.Entry<PlaneKey, PlaneInfo>> sorted = new ArrayList<>(planes.entrySet());
        sorted.sort(Comparator.comparingDouble(e -> e.getValue().minDistSq));

        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width;
        int h = main.height;
        if (w <= 0 || h <= 0) {
            return;
        }

        double renderDistSq = (double) RENDER_DIST * RENDER_DIST;
        Vec3 eyePos = player.getEyePosition(partialTick);
        List<Map.Entry<PlaneKey, PlaneInfo>> selected = new ArrayList<>();
        for (Map.Entry<PlaneKey, PlaneInfo> e : sorted) {
            if (selected.size() >= MAX_PLANES || e.getValue().minDistSq > renderDistSq) {
                break;
            }
            PlaneInfo info = e.getValue();
            if (!info.inFrustum) {
                continue;
            }
            if (eyePos.subtract(info.point).dot(info.normal) <= 0.0) {
                continue;
            }
            selected.add(e);
        }
        if (selected.isEmpty()) {
            return;
        }

        // each plane keeps its slot from the last frame, so its picture only changes size when the distance asks for it
        Slot[] assign = new Slot[selected.size()];
        boolean[] taken = new boolean[MAX_PLANES];
        for (int i = 0; i < selected.size(); i++) {
            PlaneKey k = selected.get(i).getKey();
            for (int j = 0; j < MAX_PLANES; j++) {
                if (!taken[j] && k.equals(slots[j].key)) {
                    assign[i] = slots[j];
                    taken[j] = true;
                    break;
                }
            }
        }
        for (int i = 0; i < selected.size(); i++) {
            if (assign[i] == null) {
                for (int j = 0; j < MAX_PLANES; j++) {
                    if (!taken[j]) {
                        assign[i] = slots[j];
                        taken[j] = true;
                        break;
                    }
                }
            }
        }

        Vec3 camPos = camera.getPosition();
        boolean packPath = ShaderCompatLib.isShaderPackActive();

        ShaderInstance mirrorShader = BeyondShaders.getMirror();
        if (mirrorShader != null) {
            mirrorShader.safeGetUniform("ScreenSize").set((float) w, (float) h);
        }

        RenderSystem.backupProjectionMatrix();
        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushMatrix();
        EntityRenderDispatcher disp = mc.getEntityRenderDispatcher();
        boolean veilSuspended = VeilCompat.suspendBuffers();
        FabulousLayers.Layers layers = FabulousLayers.hide();

        try {
            for (int i = 0; i < selected.size(); i++) {
                Slot slot = assign[i];
                if (slot == null) {
                    continue;
                }
                PlaneInfo info = selected.get(i).getValue();
                float frac = lodFracFor(Math.sqrt(info.minDistSq));
                int fw = Math.max(16, Math.round(w * frac));
                int fh = Math.max(16, Math.round(h * frac));
                try {
                    ensureSized(slot, fw, fh, mc);
                    capturePlane(slot, selected.get(i).getKey(), info, packPath, mc, disp,
                            projIn, viewIn, camPos, partialTick);
                } catch (Throwable t) {
                    RenderFailureLog.error("Mirror reflection capture failed for one plane", t);
                    slot.valid = false;
                }
            }
        } finally {
            FabulousLayers.show(layers);
            VeilCompat.resumeBuffers(veilSuspended);
            mvStack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            main.bindWrite(true);
        }
    }

    private static boolean isInChunk(MirrorBlockEntity be, ClientLevel level) {
        if (be.isRemoved() || be.getLevel() != level) {
            return false;
        }
        BlockPos pos = be.getBlockPos();
        LevelChunk chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, false);
        return chunk != null && chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) == be;
    }

    private static void ensureSized(Slot slot, int fw, int fh, Minecraft mc) {
        if (slot.target == null) {
            slot.target = new TextureTarget(fw, fh, true, Minecraft.ON_OSX);
            slot.target.setFilterMode(GL11.GL_NEAREST);
            slot.fboTexture.setId(slot.target.getColorTextureId());
            mc.getTextureManager().register(slot.texture, slot.fboTexture);
        } else if (slot.target.width != fw || slot.target.height != fh) {
            slot.target.resize(fw, fh, Minecraft.ON_OSX);
            slot.target.setFilterMode(GL11.GL_NEAREST);
        }
    }

    private static void capturePlane(Slot slot, PlaneKey key, PlaneInfo info, boolean packPath,
                                     Minecraft mc, EntityRenderDispatcher disp,
                                     Matrix4f projIn, Matrix4f viewIn, Vec3 camPos, float partialTick) {
        slot.packPath = packPath;
        slot.key = key;
        slot.fade = fadeFor(Math.sqrt(info.minDistSq));

        Vec3 n = info.normal;
        Vec3 p0rel = info.point.subtract(camPos);
        float dd = (float) -(n.x * p0rel.x + n.y * p0rel.y + n.z * p0rel.z);
        Matrix4f reflect = new Matrix4f().reflection((float) n.x, (float) n.y, (float) n.z, dd);
        Matrix4f proj = new Matrix4f(projIn);
        Matrix4f modelView = new Matrix4f(viewIn).mul(reflect);

        // clip at the mirror plane, or the part of a body that sticks through it would show in front of the mirror
        applyObliqueNearClip(proj, viewIn, n, p0rel);

        if (packPath) {
            slot.sampleVP.set(projIn).mul(viewIn).translate(
                    (float) -camPos.x, (float) -camPos.y, (float) -camPos.z);
        }

        long nowTick = mc.level.getGameTime();
        if (slot.reflectedCache == null || !key.equals(slot.reflectedCacheKey)
                || Math.abs(nowTick - slot.reflectedTick) >= ENTITY_REFRESH_TICKS) {
            slot.reflectedCache = collectReflectedEntities(mc, info, partialTick);
            slot.reflectedTick = nowTick;
            slot.reflectedCacheKey = key;
        } else {
            slot.reflectedCache.removeIf(Entity::isRemoved);
        }
        List<Entity> reflected = slot.reflectedCache;

        slot.target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        slot.target.clear(Minecraft.ON_OSX);
        slot.target.bindWrite(true);

        RenderSystem.setProjectionMatrix(proj, VertexSorting.byDistance(mirroredEye(n, p0rel)));
        Matrix4fStack mvStack = RenderSystem.getModelViewStack();
        mvStack.set(modelView);
        RenderSystem.applyModelViewMatrix();

        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();

        renderOccluderDepth(buf, reflected, camPos, mc, info.normal, info.point);

        setupLevelLighting(mc);
        disp.setRenderShadow(false);
        int held = packPath ? playerHeldLight(mc) : 0;
        // the reflection flips the winding, so without this the culled parts would render inside out
        GL11.glFrontFace(GL11.GL_CW);
        try {
            for (Entity e : reflected) {
                double ex = Mth.lerp(partialTick, e.xOld, e.getX());
                double ey = Mth.lerp(partialTick, e.yOld, e.getY());
                double ez = Mth.lerp(partialTick, e.zOld, e.getZ());
                float eyaw = Mth.rotLerp(partialTick, e.yRotO, e.getYRot());
                int light;
                if (LIGHT_CACHE.containsKey(e)) {
                    light = LIGHT_CACHE.getInt(e);
                } else {
                    light = disp.getPackedLightCoords(e, partialTick);
                    LIGHT_CACHE.put(e, light);
                }
                if (held > 0) {
                    light = withHeldLight(light, e, mc.player, held, partialTick);
                }
                disp.render(e, ex - camPos.x, ey - camPos.y, ez - camPos.z, eyaw, partialTick,
                        new PoseStack(), buf, light);
            }
        } finally {
            buf.endBatch();
            GL11.glFrontFace(GL11.GL_CCW);
            disp.setRenderShadow(true);
        }

        // after the entities, since the shade tests their depth and writes none
        renderOcclusionShade(buf, reflected, info.normal, info.point, camPos, mc);

        slot.target.unbindWrite();
        slot.fboTexture.setId(slot.target.getColorTextureId());
        slot.valid = true;
    }

    public static void renderOccluderDepth(MultiBufferSource.BufferSource buf, List<Entity> reflected,
                                           Vec3 camPos, Minecraft mc, Vec3 n, Vec3 p0) {
        if (reflected.isEmpty()) {
            return;
        }
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        double dMax = 0.0;
        for (Entity e : reflected) {
            AABB b = e.getBoundingBox();
            minX = Math.min(minX, b.minX);
            minY = Math.min(minY, b.minY);
            minZ = Math.min(minZ, b.minZ);
            maxX = Math.max(maxX, b.maxX);
            maxY = Math.max(maxY, b.maxY);
            maxZ = Math.max(maxZ, b.maxZ);
            double far = n.x * ((n.x > 0 ? b.maxX : b.minX) - p0.x)
                    + n.y * ((n.y > 0 ? b.maxY : b.minY) - p0.y)
                    + n.z * ((n.z > 0 ? b.maxZ : b.minZ) - p0.z);
            dMax = Math.max(dMax, far);
        }
        var level = mc.level;
        VertexConsumer vc = buf.getBuffer(BeyondRenderTypes.MIRROR_OCCLUDER);
        boolean modelBased = com.thebeyond.BeyondConfig.MIRROR_OCCLUSION_MODEL_BASED.get();
        BlockPos min = BlockPos.containing(minX - OCCLUDER_MARGIN, minY - OCCLUDER_MARGIN, minZ - OCCLUDER_MARGIN);
        BlockPos max = BlockPos.containing(maxX + OCCLUDER_MARGIN, maxY + OCCLUDER_MARGIN, maxZ + OCCLUDER_MARGIN);
        // the limit further down only counts the blocks drawn, so a huge box has to leave before the walk over its cells
        if (max.getX() - min.getX() > BORDER_DIM || max.getY() - min.getY() > BORDER_DIM
                || max.getZ() - min.getZ() > BORDER_DIM) {
            return;
        }
        int rendered = 0;
        net.minecraft.world.level.chunk.LevelChunk chunk = null;
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (rendered >= MAX_OCCLUDER_BLOCKS) {
                break;
            }
            double d = n.x * (pos.getX() + 0.5 - p0.x)
                    + n.y * (pos.getY() + 0.5 - p0.y)
                    + n.z * (pos.getZ() + 0.5 - p0.z);
            if (d <= 0.0 || d >= dMax) {
                continue;
            }
            int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
            if (chunk == null || cx != chunkX || cz != chunkZ) {
                chunk = level.getChunk(cx, cz);
                chunkX = cx;
                chunkZ = cz;
            }
            BlockState bs = chunk.getBlockState(pos);
            // a mirror counts as see-through, but it still has to hide what is behind it in the reflection of another one
            if (!(bs.getBlock() instanceof MirrorBlock) && !bs.canOcclude()) {
                continue;
            }
            if (modelBased) {
                float[] quads = occluderModelQuads(bs);
                if (quads.length == 0) {
                    continue;
                }
                float ox = (float) (pos.getX() - camPos.x);
                float oy = (float) (pos.getY() - camPos.y);
                float oz = (float) (pos.getZ() - camPos.z);
                for (int qi = 0; qi + 11 < quads.length; qi += 12) {
                    vc.addVertex(quads[qi] + ox, quads[qi + 1] + oy, quads[qi + 2] + oz);
                    vc.addVertex(quads[qi + 3] + ox, quads[qi + 4] + oy, quads[qi + 5] + oz);
                    vc.addVertex(quads[qi + 6] + ox, quads[qi + 7] + oy, quads[qi + 8] + oz);
                    vc.addVertex(quads[qi + 9] + ox, quads[qi + 10] + oy, quads[qi + 11] + oz);
                }
            } else {
                VoxelShape shape = bs.getShape(level, pos);
                if (shape.isEmpty()) {
                    continue;
                }
                double ox = pos.getX() - camPos.x;
                double oy = pos.getY() - camPos.y;
                double oz = pos.getZ() - camPos.z;
                for (AABB box : shape.toAabbs()) {
                    addBox(vc, box, ox, oy, oz);
                }
            }
            rendered++;
        }
        buf.endBatch();
    }

    private static void addBox(VertexConsumer vc, AABB box, double ox, double oy, double oz) {
        float x0 = (float) (box.minX + ox), y0 = (float) (box.minY + oy), z0 = (float) (box.minZ + oz);
        float x1 = (float) (box.maxX + ox), y1 = (float) (box.maxY + oy), z1 = (float) (box.maxZ + oz);
        vc.addVertex(x0, y0, z0); vc.addVertex(x1, y0, z0); vc.addVertex(x1, y0, z1); vc.addVertex(x0, y0, z1);
        vc.addVertex(x0, y1, z0); vc.addVertex(x0, y1, z1); vc.addVertex(x1, y1, z1); vc.addVertex(x1, y1, z0);
        vc.addVertex(x0, y0, z0); vc.addVertex(x0, y1, z0); vc.addVertex(x1, y1, z0); vc.addVertex(x1, y0, z0);
        vc.addVertex(x0, y0, z1); vc.addVertex(x1, y0, z1); vc.addVertex(x1, y1, z1); vc.addVertex(x0, y1, z1);
        vc.addVertex(x0, y0, z0); vc.addVertex(x0, y0, z1); vc.addVertex(x0, y1, z1); vc.addVertex(x0, y1, z0);
        vc.addVertex(x1, y0, z0); vc.addVertex(x1, y1, z0); vc.addVertex(x1, y1, z1); vc.addVertex(x1, y0, z1);
    }

    /** Cached per state, since blocks of the same state mostly differ in their texture and not in their geometry. */
    public static float[] occluderModelQuads(BlockState state) {
        float[] cached = OCCLUDER_MODEL_CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        net.minecraft.util.RandomSource rand = net.minecraft.util.RandomSource.create();
        List<float[]> list = new ArrayList<>();
        int floats = 0;
        Direction[] dirs = Direction.values();
        for (int di = -1; di < dirs.length; di++) {
            Direction face = di < 0 ? null : dirs[di];
            rand.setSeed(42L);
            for (net.minecraft.client.renderer.block.model.BakedQuad q : model.getQuads(state, face, rand)) {
                int[] v = q.getVertices();
                int stride = v.length / 4;
                float[] qp = new float[12];
                for (int k = 0; k < 4; k++) {
                    qp[k * 3] = Float.intBitsToFloat(v[k * stride]);
                    qp[k * 3 + 1] = Float.intBitsToFloat(v[k * stride + 1]);
                    qp[k * 3 + 2] = Float.intBitsToFloat(v[k * stride + 2]);
                }
                list.add(qp);
                floats += 12;
            }
        }
        float[] arr = new float[floats];
        int o = 0;
        for (float[] qp : list) {
            System.arraycopy(qp, 0, arr, o, 12);
            o += 12;
        }
        OCCLUDER_MODEL_CACHE.put(state, arr);
        return arr;
    }

    public static void clearModelCache() {
        OCCLUDER_MODEL_CACHE.clear();
    }

    private static final class ChunkMemo {
        private net.minecraft.world.level.chunk.LevelChunk chunk;
        private int cx = Integer.MIN_VALUE, cz = Integer.MIN_VALUE;

        BlockState get(net.minecraft.world.level.Level level, BlockPos pos) {
            int ncx = pos.getX() >> 4, ncz = pos.getZ() >> 4;
            if (chunk == null || ncx != cx || ncz != cz) {
                chunk = level.getChunk(ncx, ncz);
                cx = ncx;
                cz = ncz;
            }
            return chunk.getBlockState(pos);
        }
    }

    /** Lays a soft dark blob on the blocks next to each body. The shader is a vanilla one because Iris drops ours. */
    public static void renderOcclusionShade(MultiBufferSource.BufferSource buf, List<Entity> reflected,
                                            Vec3 n, Vec3 p0, Vec3 camPos, Minecraft mc) {
        if (reflected.isEmpty()) {
            return;
        }
        var level = mc.level;
        if (level == null) {
            return;
        }
        ChunkMemo memo = new ChunkMemo();
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        double dMax = 0.0;
        for (Entity e : reflected) {
            AABB b = e.getBoundingBox();
            minX = Math.min(minX, b.minX); minY = Math.min(minY, b.minY); minZ = Math.min(minZ, b.minZ);
            maxX = Math.max(maxX, b.maxX); maxY = Math.max(maxY, b.maxY); maxZ = Math.max(maxZ, b.maxZ);
            double far = n.x * ((n.x > 0 ? b.maxX : b.minX) - p0.x)
                    + n.y * ((n.y > 0 ? b.maxY : b.minY) - p0.y)
                    + n.z * ((n.z > 0 ? b.maxZ : b.minZ) - p0.z);
            dMax = Math.max(dMax, far);
        }
        int bx = Mth.floor(minX - OCCLUDER_MARGIN), by = Mth.floor(minY - OCCLUDER_MARGIN), bz = Mth.floor(minZ - OCCLUDER_MARGIN);
        int dx = Mth.floor(maxX + OCCLUDER_MARGIN) - bx + 1;
        int dy = Mth.floor(maxY + OCCLUDER_MARGIN) - by + 1;
        int dz = Mth.floor(maxZ + OCCLUDER_MARGIN) - bz + 1;
        if (dx < 1 || dy < 1 || dz < 1 || dx > BORDER_DIM || dy > BORDER_DIM || dz > BORDER_DIM) {
            return;
        }
        java.util.Arrays.fill(BORDER_OCC, 0, dx * dy * dz, false);
        boolean any = false;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int ix = 0; ix < dx; ix++) {
            for (int iz = 0; iz < dz; iz++) {
                for (int iy = 0; iy < dy; iy++) {
                    int wx = bx + ix, wy = by + iy, wz = bz + iz;
                    double d = n.x * (wx + 0.5 - p0.x) + n.y * (wy + 0.5 - p0.y) + n.z * (wz + 0.5 - p0.z);
                    if (d <= 0.0 || d >= dMax) {
                        continue;
                    }
                    mp.set(wx, wy, wz);
                    BlockState bs = memo.get(level, mp);
                    if (bs.getBlock() instanceof MirrorBlock || bs.isAir()) {
                        continue;
                    }
                    // any block with a shape is shaded, even leaves, since this only gives a hint of depth
                    if (bs.getShape(level, mp).isEmpty()) {
                        continue;
                    }
                    BORDER_OCC[borderIdx(ix, iy, iz, dy, dz)] = true;
                    any = true;
                }
            }
        }
        if (!any) {
            return;
        }
        VertexConsumer vc = buf.getBuffer(BeyondRenderTypes.MIRROR_OUTLINE);
        float c = BORDER_SHADE;
        int blobs = 0;
        for (int ix = 0; ix < dx; ix++) {
            for (int iy = 0; iy < dy; iy++) {
                for (int iz = 0; iz < dz; iz++) {
                    if (!bcell(ix, iy, iz, dx, dy, dz) || blobs >= MAX_BLOB_FACES) {
                        continue;
                    }
                    int wx = bx + ix, wy = by + iy, wz = bz + iz;
                    Entity ne = null;
                    double best = Double.MAX_VALUE;
                    for (Entity e : reflected) {
                        double dd = e.distanceToSqr(wx + 0.5, wy + 0.5, wz + 0.5);
                        if (dd < best) {
                            best = dd;
                            ne = e;
                        }
                    }
                    if (ne == null) {
                        continue;
                    }
                    AABB eb = ne.getBoundingBox();
                    double hcx = wx + 0.5, hcz = wz + 0.5;
                    double hdx = Math.max(Math.max(eb.minX - hcx, hcx - eb.maxX), 0.0);
                    double hdz = Math.max(Math.max(eb.minZ - hcz, hcz - eb.maxZ), 0.0);
                    if (hdx * hdx + hdz * hdz > NEAR_ENTITY * NEAR_ENTITY) {
                        continue;
                    }
                    double eCy = (eb.minY + eb.maxY) * 0.5, eCx = (eb.minX + eb.maxX) * 0.5, eCz = (eb.minZ + eb.maxZ) * 0.5;
                    mp.set(wx, wy, wz);
                    BlockState bs = memo.get(level, mp);
                    VoxelShape vs = bs.getShape(level, mp);
                    AABB sb = vs.bounds();
                    float sMinX = wx + (float) sb.minX, sMaxX = wx + (float) sb.maxX;
                    float sMinY = wy + (float) sb.minY, sMaxY = wy + (float) sb.maxY;
                    float sMinZ = wz + (float) sb.minZ, sMaxZ = wz + (float) sb.maxZ;
                    boolean topOpen;
                    if (sb.maxY < 1.0 - 1.0e-4) {
                        topOpen = true;
                    } else {
                        BlockState up = memo.get(level, mp.set(wx, wy + 1, wz));
                        topOpen = !up.canOcclude() || up.getShape(level, mp).bounds().minY > 1.0e-4;
                        mp.set(wx, wy, wz);
                    }
                    boolean botOpen;
                    if (sb.minY > 1.0e-4) {
                        botOpen = true;
                    } else {
                        BlockState dn = memo.get(level, mp.set(wx, wy - 1, wz));
                        botOpen = !dn.canOcclude() || dn.getShape(level, mp).bounds().maxY < 1.0 - 1.0e-4;
                        mp.set(wx, wy, wz);
                    }
                    if (!topOpen && !botOpen) {
                        continue;
                    }
                    boolean coverLower = (wy + 0.5) < eCy;
                    boolean cutTop = coverLower ? topOpen : !botOpen;
                    float cornerY = cutTop ? sMaxY : sMinY;
                    float cZ = (eCz < wz + 0.5) ? sMinZ : sMaxZ;
                    float cX = (eCx < wx + 0.5) ? sMinX : sMaxX;
                    if (DEBUG_SHADE) {
                        if (!bcell(ix - 1, iy, iz, dx, dy, dz)) debugVFace(vc, true, wx, wz, wz + 1, wy, wy + 1, camPos, 0f, 0.8f, 0.9f);
                        if (!bcell(ix + 1, iy, iz, dx, dy, dz)) debugVFace(vc, true, wx + 1, wz, wz + 1, wy, wy + 1, camPos, 0f, 0.8f, 0.9f);
                        if (!bcell(ix, iy, iz - 1, dx, dy, dz)) debugVFace(vc, false, wz, wx, wx + 1, wy, wy + 1, camPos, 0f, 0.8f, 0.9f);
                        if (!bcell(ix, iy, iz + 1, dx, dy, dz)) debugVFace(vc, false, wz + 1, wx, wx + 1, wy, wy + 1, camPos, 0f, 0.8f, 0.9f);
                        if (!bcell(ix, iy + 1, iz, dx, dy, dz)) debugHFace(vc, wy + 1, wx, wx + 1, wz, wz + 1, camPos, 1f, 0.9f, 0f);
                        if (!bcell(ix, iy - 1, iz, dx, dy, dz)) debugHFace(vc, wy, wx, wx + 1, wz, wz + 1, camPos, 1f, 0.1f, 0.1f);
                        debugMark(vc, cX, cornerY, cZ, camPos);
                        continue;
                    }
                    boolean exNX = !bcell(ix - 1, iy, iz, dx, dy, dz);
                    boolean exPX = !bcell(ix + 1, iy, iz, dx, dy, dz);
                    boolean exNZ = !bcell(ix, iy, iz - 1, dx, dy, dz);
                    boolean exPZ = !bcell(ix, iy, iz + 1, dx, dy, dz);
                    if (!(exNX || exPX || exNZ || exPZ)) {
                        continue;
                    }
                    for (AABB a : vs.toAabbs()) {
                        if (blobs >= MAX_BLOB_FACES) {
                            break;
                        }
                        float aMinX = wx + (float) a.minX, aMaxX = wx + (float) a.maxX;
                        float aMinY = wy + (float) a.minY, aMaxY = wy + (float) a.maxY;
                        float aMinZ = wz + (float) a.minZ, aMaxZ = wz + (float) a.maxZ;
                        float cy = cutTop ? aMaxY : aMinY;
                        double distCam = camPos.distanceTo(new Vec3(eCx, cy, eCz));
                        float rad = Mth.lerp(smootherstep((float) Mth.clamp(distCam / BLOB_GROW_DIST, 0.0, 1.0)), BLOB_R_NEAR, BLOB_R_FAR);
                        blobFace3D(vc, 0, cy, aMinX, aMaxX, aMinZ, aMaxZ, eCx, cy, eCz, rad, camPos, c); blobs++;
                        if (exNX) { blobFace3D(vc, 1, aMinX, aMinZ, aMaxZ, aMinY, aMaxY, eCx, cy, eCz, rad, camPos, c); blobs++; }
                        if (exPX) { blobFace3D(vc, 1, aMaxX, aMinZ, aMaxZ, aMinY, aMaxY, eCx, cy, eCz, rad, camPos, c); blobs++; }
                        if (exNZ) { blobFace3D(vc, 2, aMinZ, aMinX, aMaxX, aMinY, aMaxY, eCx, cy, eCz, rad, camPos, c); blobs++; }
                        if (exPZ) { blobFace3D(vc, 2, aMaxZ, aMinX, aMaxX, aMinY, aMaxY, eCx, cy, eCz, rad, camPos, c); blobs++; }
                    }
                    if (bs.getCollisionShape(level, mp).isEmpty()) {
                        for (Direction sd : Direction.values()) {
                            if (blobs >= MAX_BLOB_FACES) {
                                break;
                            }
                            boolean touch = switch (sd) {
                                case DOWN -> sb.minY <= 0.02;
                                case UP -> sb.maxY >= 0.98;
                                case WEST -> sb.minX <= 0.02;
                                case EAST -> sb.maxX >= 0.98;
                                case NORTH -> sb.minZ <= 0.02;
                                case SOUTH -> sb.maxZ >= 0.98;
                            };
                            if (!touch) {
                                continue;
                            }
                            if (!memo.get(level, mp.set(wx + sd.getStepX(), wy + sd.getStepY(), wz + sd.getStepZ())).canOcclude()) {
                                continue;
                            }
                            int orient;
                            float fx, fa0, fa1, fb0, fb1;
                            double ccx, ccy, ccz;
                            switch (sd) {
                                case DOWN -> { orient = 0; fx = wy;     fa0 = wx; fa1 = wx + 1; fb0 = wz; fb1 = wz + 1; ccx = eCx;     ccy = wy;     ccz = eCz;     }
                                case UP ->   { orient = 0; fx = wy + 1; fa0 = wx; fa1 = wx + 1; fb0 = wz; fb1 = wz + 1; ccx = eCx;     ccy = wy + 1; ccz = eCz;     }
                                case WEST -> { orient = 1; fx = wx;     fa0 = wz; fa1 = wz + 1; fb0 = wy; fb1 = wy + 1; ccx = wx;      ccy = eCy;    ccz = eCz;     }
                                case EAST -> { orient = 1; fx = wx + 1; fa0 = wz; fa1 = wz + 1; fb0 = wy; fb1 = wy + 1; ccx = wx + 1;  ccy = eCy;    ccz = eCz;     }
                                case NORTH -> { orient = 2; fx = wz;    fa0 = wx; fa1 = wx + 1; fb0 = wy; fb1 = wy + 1; ccx = eCx;     ccy = eCy;    ccz = wz;      }
                                default ->   { orient = 2; fx = wz + 1; fa0 = wx; fa1 = wx + 1; fb0 = wy; fb1 = wy + 1; ccx = eCx;     ccy = eCy;    ccz = wz + 1;  }
                            }
                            double dcb = camPos.distanceTo(new Vec3(ccx, ccy, ccz));
                            float radb = Mth.lerp(smootherstep((float) Mth.clamp(dcb / BLOB_GROW_DIST, 0.0, 1.0)), BLOB_R_NEAR, BLOB_R_FAR);
                            blobFace3D(vc, orient, fx, fa0, fa1, fb0, fb1, ccx, ccy, ccz, radb, camPos, c);
                            blobs++;
                        }
                    }
                }
            }
        }
        buf.endBatch();
    }

    private static int borderIdx(int ix, int iy, int iz, int dy, int dz) {
        return (ix * dy + iy) * dz + iz;
    }

    private static boolean bcell(int ix, int iy, int iz, int dx, int dy, int dz) {
        if (ix < 0 || iy < 0 || iz < 0 || ix >= dx || iy >= dy || iz >= dz) {
            return false;
        }
        return BORDER_OCC[borderIdx(ix, iy, iz, dy, dz)];
    }

    private static void blobFace3D(VertexConsumer vc, int orient, float fixed,
                                   float a0, float a1, float b0, float b1,
                                   double px, double py, double pz, float r, Vec3 camPos, float c) {
        int n = BLOB_TESS, w = n + 1;
        float[] al = BLOB_AL;
        for (int i = 0; i <= n; i++) {
            float a = Mth.lerp((float) i / n, a0, a1);
            for (int j = 0; j <= n; j++) {
                float b = Mth.lerp((float) j / n, b0, b1);
                double vx = orient == 1 ? fixed : a;
                double vy = orient == 0 ? fixed : b;
                double vz = orient == 2 ? fixed : (orient == 1 ? a : b);
                double dx = vx - px, dy = vy - py, dz = vz - pz;
                float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                al[i * w + j] = BLOB_PEAK * (1.0f - smootherstep(Mth.clamp(dist / r, 0.0f, 1.0f)));
            }
        }
        float ox = (float) camPos.x, oy = (float) camPos.y, oz = (float) camPos.z;
        for (int i = 0; i < n; i++) {
            float aA = Mth.lerp((float) i / n, a0, a1), aB = Mth.lerp((float) (i + 1) / n, a0, a1);
            for (int j = 0; j < n; j++) {
                float bA = Mth.lerp((float) j / n, b0, b1), bB = Mth.lerp((float) (j + 1) / n, b0, b1);
                float a00 = al[i * w + j], a10 = al[(i + 1) * w + j], a11 = al[(i + 1) * w + j + 1], a01 = al[i * w + j + 1];
                if (a00 + a10 + a11 + a01 < 0.004f) {
                    continue;
                }
                if (a00 + a11 > a10 + a01) { // cut along the other diagonal, or a seam shows in the round shade
                    emit3D(vc, orient, fixed, aB, bA, ox, oy, oz, c, a10);
                    emit3D(vc, orient, fixed, aB, bB, ox, oy, oz, c, a11);
                    emit3D(vc, orient, fixed, aA, bB, ox, oy, oz, c, a01);
                    emit3D(vc, orient, fixed, aA, bA, ox, oy, oz, c, a00);
                } else {
                    emit3D(vc, orient, fixed, aA, bA, ox, oy, oz, c, a00);
                    emit3D(vc, orient, fixed, aB, bA, ox, oy, oz, c, a10);
                    emit3D(vc, orient, fixed, aB, bB, ox, oy, oz, c, a11);
                    emit3D(vc, orient, fixed, aA, bB, ox, oy, oz, c, a01);
                }
            }
        }
    }

    private static void emit3D(VertexConsumer vc, int orient, float fixed, float a, float b,
                               float ox, float oy, float oz, float c, float alpha) {
        float vx = orient == 1 ? fixed : a;
        float vy = orient == 0 ? fixed : b;
        float vz = orient == 2 ? fixed : (orient == 1 ? a : b);
        vc.addVertex(vx - ox, vy - oy, vz - oz).setColor(c, c, c, alpha);
    }

    private static float smootherstep(float t) {
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }

    private static void debugV(VertexConsumer vc, float x, float y, float z, Vec3 camPos,
                               float r, float g, float b, float a) {
        vc.addVertex(x - (float) camPos.x, y - (float) camPos.y, z - (float) camPos.z).setColor(r, g, b, a);
    }

    private static void debugVFace(VertexConsumer vc, boolean isXFace, float fixed,
                                   float o0, float o1, float y0, float y1, Vec3 camPos,
                                   float r, float g, float b) {
        float a = 0.30f;
        debugV(vc, isXFace ? fixed : o0, y0, isXFace ? o0 : fixed, camPos, r, g, b, a);
        debugV(vc, isXFace ? fixed : o1, y0, isXFace ? o1 : fixed, camPos, r, g, b, a);
        debugV(vc, isXFace ? fixed : o1, y1, isXFace ? o1 : fixed, camPos, r, g, b, a);
        debugV(vc, isXFace ? fixed : o0, y1, isXFace ? o0 : fixed, camPos, r, g, b, a);
    }

    private static void debugHFace(VertexConsumer vc, float y, float x0, float x1, float z0, float z1,
                                   Vec3 camPos, float r, float g, float b) {
        float a = 0.30f;
        debugV(vc, x0, y, z0, camPos, r, g, b, a);
        debugV(vc, x1, y, z0, camPos, r, g, b, a);
        debugV(vc, x1, y, z1, camPos, r, g, b, a);
        debugV(vc, x0, y, z1, camPos, r, g, b, a);
    }

    private static void debugMark(VertexConsumer vc, float x, float y, float z, Vec3 camPos) {
        float s = 0.12f;
        debugV(vc, x - s, y - s, z, camPos, 1.0f, 0.0f, 1.0f, 0.95f);
        debugV(vc, x + s, y - s, z, camPos, 1.0f, 0.0f, 1.0f, 0.95f);
        debugV(vc, x + s, y + s, z, camPos, 1.0f, 0.0f, 1.0f, 0.95f);
        debugV(vc, x - s, y + s, z, camPos, 1.0f, 0.0f, 1.0f, 0.95f);
    }

    public static int heldLightEmission(Entity e) {
        if (!(e instanceof LivingEntity le)) {
            return 0;
        }
        int max = 0;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = le.getItemInHand(hand);
            if (stack.getItem() instanceof BlockItem bi) {
                int em = bi.getBlock().defaultBlockState().getLightEmission();
                if (em > max) {
                    max = em;
                }
            }
        }
        return max;
    }

    public static int playerHeldLight(Minecraft mc) {
        return mc.player == null ? 0 : heldLightEmission(mc.player);
    }

    public static int withHeldLight(int packedLight, Entity body, Entity holder, int emission, float partialTick) {
        int lit = emission - (int) Math.floor(Math.sqrt(center(body, partialTick).distanceToSqr(center(holder, partialTick))));
        return lit > LightTexture.block(packedLight) ? LightTexture.pack(lit, LightTexture.sky(packedLight)) : packedLight;
    }

    private static Vec3 center(Entity e, float partialTick) {
        return e.getPosition(partialTick).add(0.0, e.getBbHeight() * 0.5, 0.0);
    }

    /** The eyes tell if a body is in front, since feet touch a floor mirror. Sight is checked, since far walls are not drawn. */
    private static List<Entity> collectReflectedEntities(Minecraft mc, PlaneInfo info, float partialTick) {
        double r = RENDER_DIST;
        AABB box = new AABB(info.point.x - r, info.point.y - r, info.point.z - r,
                info.point.x + r, info.point.y + r, info.point.z + r);
        List<Entity> front = new ArrayList<>();
        for (Entity e : mc.level.getEntities((Entity) null, box, ent -> !ent.isSpectator() && MirrorBlock.showsInImages(ent))) {
            if (e.getEyePosition(partialTick).subtract(info.point).dot(info.normal) <= 0.0) {
                continue;
            }
            front.add(e);
        }
        front.sort(Comparator.<Entity>comparingInt(MirrorReflection::reflectionPriority)
                .thenComparingDouble(e -> e.distanceToSqr(info.point.x, info.point.y, info.point.z)));

        List<Entity> visible = new ArrayList<>();
        int budget = Math.min(front.size(), MAX_REFLECTED_ENTITIES * 3);
        for (int i = 0; i < budget && visible.size() < MAX_REFLECTED_ENTITIES; i++) {
            Entity e = front.get(i);
            if (hasAnyLineOfSight(e, info, partialTick)) {
                visible.add(e);
            }
        }
        visible.sort(Comparator.comparingDouble(
                e -> e instanceof RiftEntity ? -e.position().dot(info.normal) : Double.NEGATIVE_INFINITY));
        return visible;
    }

    private static int reflectionPriority(Entity e) {
        if (e instanceof Player) return 0;
        if (e instanceof LivingEntity) return 1;
        return 2;
    }

    private static boolean hasAnyLineOfSight(Entity e, PlaneInfo info, float partialTick) {
        double ex = Mth.lerp(partialTick, e.xOld, e.getX());
        double ey = Mth.lerp(partialTick, e.yOld, e.getY());
        double ez = Mth.lerp(partialTick, e.zOld, e.getZ());
        double h = e.getBbHeight();
        Vec3 surface = info.point.add(info.normal.scale(0.1));
        for (double f : new double[]{0.1, 0.4, 0.7, 1.0}) {
            Vec3 from = new Vec3(ex, ey + h * f, ez);
            double dd = from.subtract(info.point).dot(info.normal);
            if (dd <= 0.0) {
                continue;
            }
            Vec3 foot = from.subtract(info.normal.scale(dd)).add(info.normal.scale(0.1));
            // a step in front of the wall can block a short body's straight path, so the mirror's own face counts too
            if (hasLineOfSight(e, from, foot) || hasLineOfSight(e, from, surface)) {
                return true;
            }
        }
        return false;
    }

    /** Walks block by block since other mods change clip(), and gives up on a long way since a ship's entity can be far off. */
    private static boolean hasLineOfSight(Entity e, Vec3 eye, Vec3 target) {
        var level = e.level();
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 1.0e-4) {
            return true;
        }
        if (dist > RENDER_DIST * 2.0) {
            return false;
        }
        double inv = 1.0 / dist;
        double sx = dx * inv, sy = dy * inv, sz = dz * inv;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        long lastEnc = Long.MIN_VALUE;
        int steps = (int) Math.ceil(dist / 0.5);
        net.minecraft.world.level.chunk.LevelChunk chunk = null;
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        for (int i = 0; i <= steps; i++) {
            double t = Math.min(i * 0.5, dist);
            mp.set(Mth.floor(eye.x + sx * t), Mth.floor(eye.y + sy * t), Mth.floor(eye.z + sz * t));
            long enc = mp.asLong();
            if (enc == lastEnc) {
                continue;
            }
            lastEnc = enc;
            int cx = mp.getX() >> 4, cz = mp.getZ() >> 4;
            if (chunk == null || cx != chunkX || cz != chunkZ) {
                long ckey = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
                chunk = LOS_CHUNK_CACHE.get(ckey);
                if (chunk == null) {
                    chunk = level.getChunk(cx, cz);
                    LOS_CHUNK_CACHE.put(ckey, chunk);
                }
                chunkX = cx;
                chunkZ = cz;
            }
            BlockState st = chunk.getBlockState(mp);
            if (st.getBlock() instanceof MirrorBlock) {
                continue;
            }
            if (st.canOcclude() && st.isCollisionShapeFullBlock(level, mp)) {
                return false;  // only a full opaque cube culls, since the depth occluder covers partial blocks near the body
            }
        }
        return true;
    }

    private static float fadeFor(double dist) {
        float t = (float) Mth.clamp(dist / RENDER_DIST, 0.0, 1.0);
        return Mth.lerp(t, ALPHA_NEAR, ALPHA_FAR);
    }

    public static void draw(Camera camera, PoseStack poseStack, float partialTick) {
        if (ShaderCompatLib.isShadowPass()) {
            return;
        }
        if (slots == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 camPos = camera.getPosition();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        RenderTarget rt = mc.getMainRenderTarget();

        for (MirrorBlockEntity be : MirrorBlockEntity.LOADED) {
            if (be.isRemoved()) {
                continue;
            }
            BlockState st = be.getBlockState();
            if (!(st.getBlock() instanceof MirrorBlock)) {
                continue;
            }
            List<Direction> faces = MirrorBlock.reflectiveFaces(st);
            if (faces.isEmpty()) {
                continue;
            }
            BlockPos bp = be.getBlockPos();

            poseStack.pushPose();
            poseStack.translate(bp.getX() - camPos.x, bp.getY() - camPos.y, bp.getZ() - camPos.z);
            PoseStack.Pose last = poseStack.last();
            Matrix4f pose = last.pose();

            for (Direction facing : faces) {
                Slot slot = slotFor(planeKey(bp, facing));
                if (slot == null) {
                    continue;
                }
                int alpha = (int) (Mth.clamp(slot.fade, 0.0f, 1.0f) * 255.0f);
                float[][] corners = FACE_QUADS[facing.ordinal()];

                if (slot.packPath()) {
                    VertexConsumer vc = buf.getBuffer(BeyondRenderTypes.mirrorPack(slot.texture()));
                    // under a pack this face is lit once more, so it takes the light of the block in front of it
                    int ambient = LevelRenderer.getLightColor(mc.level, bp.relative(facing));
                    Matrix4f vp = slot.sampleVP();
                    int n = chooseSubdiv(vp, bp, corners, rt.width, rt.height);
                    for (int i = 0; i < n; i++) {
                        for (int j = 0; j < n; j++) {
                            float u0 = (float) i / n, u1 = (float) (i + 1) / n;
                            float v0 = (float) j / n, v1 = (float) (j + 1) / n;
                            addSubVertex(vc, pose, last, facing, corners, bp, vp, alpha, ambient, u0, v0);
                            addSubVertex(vc, pose, last, facing, corners, bp, vp, alpha, ambient, u1, v0);
                            addSubVertex(vc, pose, last, facing, corners, bp, vp, alpha, ambient, u1, v1);
                            addSubVertex(vc, pose, last, facing, corners, bp, vp, alpha, ambient, u0, v1);
                        }
                    }
                } else {
                    VertexConsumer vc = buf.getBuffer(BeyondRenderTypes.mirror(slot.texture()));
                    for (float[] c : corners) {
                        vc.addVertex(pose, c[0], c[1], c[2]).setColor(TINT_R, TINT_G, TINT_B, alpha);
                    }
                }
            }
            poseStack.popPose();
        }
        buf.endBatch();
    }

    private static final Vector4f SCRATCH_V4 = new Vector4f();

    private static int chooseSubdiv(Matrix4f vp, BlockPos bp, float[][] corners, int sw, int sh) {
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] c : corners) {
            Vector4f v = SCRATCH_V4.set(bp.getX() + c[0], bp.getY() + c[1], bp.getZ() + c[2], 1.0f);
            vp.transform(v);
            if (v.w < 1.0e-4f) {
                return MAX_SUBDIV;
            }
            float x = (v.x / v.w * 0.5f + 0.5f) * sw;
            float y = (v.y / v.w * 0.5f + 0.5f) * sh;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        float extent = Math.max(maxX - minX, maxY - minY);
        return Mth.clamp((int) Math.ceil(extent / SUBDIV_TARGET_PX), 1, MAX_SUBDIV);
    }

    private static void addSubVertex(VertexConsumer vc, Matrix4f pose, PoseStack.Pose last, Direction facing,
                                     float[][] corners, BlockPos bp, Matrix4f vp, int alpha, int light, float u, float v) {
        float x = bilerp(corners[0][0], corners[1][0], corners[2][0], corners[3][0], u, v);
        float y = bilerp(corners[0][1], corners[1][1], corners[2][1], corners[3][1], u, v);
        float z = bilerp(corners[0][2], corners[1][2], corners[2][2], corners[3][2], u, v);
        SCRATCH_V4.set(bp.getX() + x, bp.getY() + y, bp.getZ() + z, 1.0f);
        vp.transform(SCRATCH_V4);
        float iw = (Math.abs(SCRATCH_V4.w) < 1.0e-5f) ? 0.0f : 1.0f / SCRATCH_V4.w;
        vc.addVertex(pose, x, y, z)
                .setColor(TINT_R, TINT_G, TINT_B, alpha)
                .setUv(SCRATCH_V4.x * iw * 0.5f + 0.5f, SCRATCH_V4.y * iw * 0.5f + 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(last, facing.getStepX(), facing.getStepY(), facing.getStepZ());
    }

    private static float bilerp(float c0, float c1, float c2, float c3, float u, float v) {
        float bottom = c0 + (c1 - c0) * u;
        float top = c3 + (c2 - c3) * u;
        return bottom + (top - bottom) * v;
    }


    private static final float FACE_INSET = 0.002f;
    private static final float[][][] FACE_QUADS = new float[6][][];

    static {
        for (Direction d : Direction.values()) {
            FACE_QUADS[d.ordinal()] = faceQuad(d, FACE_INSET);
        }
    }

    private static float[][] faceQuad(Direction facing, float e) {
        return switch (facing) {
            case SOUTH -> new float[][]{{0, 0, 1 + e}, {1, 0, 1 + e}, {1, 1, 1 + e}, {0, 1, 1 + e}};
            case WEST -> new float[][]{{-e, 0, 1}, {-e, 0, 0}, {-e, 1, 0}, {-e, 1, 1}};
            case EAST -> new float[][]{{1 + e, 0, 0}, {1 + e, 0, 1}, {1 + e, 1, 1}, {1 + e, 1, 0}};
            case UP -> new float[][]{{0, 1 + e, 0}, {1, 1 + e, 0}, {1, 1 + e, 1}, {0, 1 + e, 1}};
            case DOWN -> new float[][]{{0, -e, 1}, {1, -e, 1}, {1, -e, 0}, {0, -e, 0}};
            default -> new float[][]{{1, 0, -e}, {0, 0, -e}, {0, 1, -e}, {1, 1, -e}};
        };
    }

    private static float lodFracFor(double dist) {
        if (dist <= LOD_BANDS[0]) {
            return LOD_FRACS[0];
        }
        if (dist <= LOD_BANDS[1]) {
            return LOD_FRACS[1];
        }
        if (dist <= LOD_BANDS[2]) {
            return LOD_FRACS[2];
        }
        return LOD_FRACS[3];
    }

    public static void applyObliqueNearClip(Matrix4f proj, Matrix4f viewIn, Vec3 n, Vec3 p0rel) {
        Vector4f plane = viewIn.transform(new Vector4f((float) -n.x, (float) -n.y, (float) -n.z, 0.0f));
        plane.w = (float) (n.x * p0rel.x + n.y * p0rel.y + n.z * p0rel.z);
        // walking, a hit or nausea tilts the projection, so its full inverse is needed, not the short formula for a straight one
        Matrix4f inverse = proj.invert(new Matrix4f());
        Vector4f side = inverse.transformTranspose(new Vector4f(plane));
        Vector4f corner = inverse.transform(new Vector4f(sgn(side.x), sgn(side.y), 1.0f, 1.0f));
        float denom = plane.dot(corner);
        float s = 2.0f / denom;
        if (!Float.isFinite(s) || Math.abs(denom) < 1.0e-4f) {
            return;
        }
        proj.m02(plane.x * s - proj.m03());
        proj.m12(plane.y * s - proj.m13());
        proj.m22(plane.z * s - proj.m23());
        proj.m32(plane.w * s - proj.m33());
    }

    private static float sgn(float a) {
        return a > 0.0f ? 1.0f : (a < 0.0f ? -1.0f : 0.0f);
    }

    public static Vector3f mirroredEye(Vec3 n, Vec3 p0rel) {
        float k = (float) (2.0 * (n.x * p0rel.x + n.y * p0rel.y + n.z * p0rel.z));
        return new Vector3f((float) n.x * k, (float) n.y * k, (float) n.z * k);
    }

    public static void setupLevelLighting(Minecraft mc) {
        // the level binds its light after the captures, until then the one of the last GUI item is still set
        if (mc.level != null && mc.level.effects().constantAmbientLight()) {
            Lighting.setupNetherLevel();
        } else {
            Lighting.setupLevel();
        }
    }
}
