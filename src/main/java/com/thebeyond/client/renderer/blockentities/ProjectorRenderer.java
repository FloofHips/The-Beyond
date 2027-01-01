package com.thebeyond.client.renderer.blockentities;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thebeyond.client.compat.ShaderCompatLib;
import com.thebeyond.common.block.ProjectorBlock;
import com.thebeyond.common.block.blockentities.ProjectorBlockEntity;
import com.thebeyond.common.camera.Grades;
import com.thebeyond.common.data.BeyondDataMapTypes;
import com.thebeyond.common.data.ProjectorTexture;
import com.thebeyond.common.item.components.Components;
import com.thebeyond.common.registry.BeyondComponents;
import com.thebeyond.common.registry.BeyondRenderTypes;
import com.thebeyond.common.registry.BeyondShaders;
import com.thebeyond.compat.offgrid.OffgridCompat;
import com.thebeyond.client.renderer.ItemIconTextures;
import com.thebeyond.TheBeyond;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.*;

import static com.thebeyond.client.renderer.blockentities.ProjectorTunables.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.phys.BlockHitResult;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.common.Tags;
import net.minecraft.world.level.block.TransparentBlock;

public class ProjectorRenderer implements BlockEntityRenderer<ProjectorBlockEntity> {
    public static volatile ProjectorClipFn subLevelClip;

    @FunctionalInterface
    public interface ProjectorClipFn {
        double clip(Level level, BlockPos pos, Vec3 eye, Vec3 forward, double maxThrow);
    }

    public static volatile ProjectorOccFn meshOcc;

    @FunctionalInterface
    public interface ProjectorOccFn {
        double occ(Level level, Vec3 eye, Vec3 p, BlockPos self);
    }

    public static volatile ProjectorOnContraptionFn onContraption;

    @FunctionalInterface
    public interface ProjectorOnContraptionFn {
        boolean test(Level level, BlockPos pos);
    }

    public static volatile ProjectorContraptionFrameFn contraptionFrame;

    @FunctionalInterface
    public interface ProjectorContraptionFrameFn {
        ContraptionFrame resolve(Level level, BlockPos pos, Vec3 camPos, float partialTick);
    }

    public record ContraptionFrame(Matrix4f m, Matrix4f minv, double rpx, double rpy, double rpz) {
    }

    public static volatile ProjectorIntersectingFramesFn intersectingFrames;

    @FunctionalInterface
    public interface ProjectorIntersectingFramesFn {
        List<ContraptionFrame> resolve(Level level, AABB worldBounds, Vec3 camPos, float partialTick);
    }

    static boolean DIAG_CONTRAPTION = false;
    private static final Set<BlockPos> DIAG_LOGGED = ConcurrentHashMap.newKeySet();

    static boolean DIAG_GLASS_TONE = false;
    private static final ConcurrentHashMap<BlockPos, ResourceLocation> DIAG_LAST_TONE = new ConcurrentHashMap<>();
    static boolean DIAG_DRAW = false;
    private static final ConcurrentHashMap<BlockPos, int[]> DIAG_LAST_DRAW = new ConcurrentHashMap<>();
    private static final int DRAW_DEFERRED = 1, DRAW_NO_ITEMS = 2, DRAW_UNLIT = 3, DRAW_NO_SURFACE = 4, DRAW_NO_SLOTS = 5,
            DRAW_NO_TEXTURE = 6, DRAW_OK = 7, DIAG_DRAW_CAP = 12;

    static final double MAX_THROW = 16.0;
    private static final double SURFACE_EPS = 0.003;
    private static final int FULL_BRIGHT = 15728880;
    private static final int CONFORM_GRID = 4;
    private static final double FLAT_TOL = 0.75;
    private static final double CREASE_FRAC = 0.35;
    static final double NEAR_EPS = 0.1;
    private static final double PLANE_EPS = 1.0e-6;
    static final int MAX_SPAN = 40;
    static final int MAX_FACES = 4096;
    private static final int MAX_MESH_FACES = 8192;
    private static final double OCC_EPS = 0.06;
    private static final int MAX_SHADOW_CASTERS = 16;
    private static final int MAX_SUB = 8;
    private static final int OCC_SUB = 4;
    private static final double UV_CELL = 0.035;

    public ProjectorRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    record Pinhole(Vec3 eye, Vec3 forward, Vec3 right, Vec3 up, double coneK) {
    }

    static Pinhole pinhole(ProjectorBlockEntity be) {
        BlockState state = be.getBlockState();
        Direction facing = state.getValue(ProjectorBlock.FACING);
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal()).normalize();
        Vec3 eye = Vec3.atCenterOf(be.getBlockPos()).add(forward.scale(0.5));
        Vec3 worldUp = new Vec3(0, 1, 0);
        Vec3 right = forward.cross(worldUp).normalize();
        Vec3 up = right.cross(forward).normalize();
        return new Pinhole(eye, forward, right, up, BASE_HALF / REF_DIST);
    }

    public static boolean isLightTransmitting(BlockState st) {
        return st.getBlock() instanceof TransparentBlock
                || st.is(Tags.Blocks.GLASS_BLOCKS)
                || st.is(Tags.Blocks.GLASS_PANES);
    }

    static ResourceLocation frontGlassGradeId(ProjectorBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) {
            return Grades.NONE;
        }
        BlockState fg = level.getBlockState(ProjectorBlock.frontOrigin(be.getBlockPos(), be.getBlockState()));
        ResourceLocation id = Grades.glassGradeId(fg);
        ResourceLocation tone = (id != null && isLightTransmitting(fg)) ? id : Grades.NONE;
        if (DIAG_GLASS_TONE && !tone.equals(DIAG_LAST_TONE.put(be.getBlockPos(), tone))) {
            TheBeyond.LOGGER.info("[Projector tone] be@{} front={} -> {}", be.getBlockPos(), fg.getBlock(), tone);
        }
        return tone;
    }

    static boolean isLit(ProjectorBlockEntity be) {
        Level level = be.getLevel();
        if (level == null) {
            return false;
        }
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof ProjectorBlock)) {
            return false;
        }

        return state.getValue(ProjectorBlock.POWERED);
    }

    static AABB coneAABB(Pinhole p) {
        Vec3 fc = p.eye().add(p.forward().scale(MAX_THROW));
        double rk = p.coneK() * MAX_THROW;
        Vec3[] corners = {
                p.eye(),
                fc.add(p.right().scale(rk)).add(p.up().scale(rk)),
                fc.add(p.right().scale(rk)).subtract(p.up().scale(rk)),
                fc.subtract(p.right().scale(rk)).add(p.up().scale(rk)),
                fc.subtract(p.right().scale(rk)).subtract(p.up().scale(rk)),
        };
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (Vec3 c : corners) {
            minX = Math.min(minX, c.x); minY = Math.min(minY, c.y); minZ = Math.min(minZ, c.z);
            maxX = Math.max(maxX, c.x); maxY = Math.max(maxY, c.y); maxZ = Math.max(maxZ, c.z);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static final boolean PACK_PATH = true;

    private static boolean shadersLoaded() {
        return BeyondShaders.getProjectorDist() != null && BeyondShaders.getProjectorDecal() != null;
    }

    public static boolean deferredAvailable() {
        return shadersLoaded()
                && (!ShaderCompatLib.isShaderPackActive() || (PACK_PATH && ShaderCompatLib.isIrisProper()));
    }

    public static boolean packPathActive() {
        return PACK_PATH && shadersLoaded()
                && ShaderCompatLib.isShaderPackActive() && ShaderCompatLib.isIrisProper();
    }

    static boolean isOnContraption(ProjectorBlockEntity be) {
        ProjectorOnContraptionFn fn = onContraption;
        Level lvl = be.getLevel();
        return fn != null && lvl != null && fn.test(lvl, be.getBlockPos());
    }

    @Override
    public void render(ProjectorBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (ShaderCompatLib.isShadowPass()) {
            return;
        }
        if (deferredAvailable() && ProjectorDepthMap.wasCaptured(be)) {
            diagDraw(be, DRAW_DEFERRED, 0, 0);
            return;
        }
        Level level = be.getLevel();
        if (level == null || level != Minecraft.getInstance().level) {
            return;
        }
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof ProjectorBlock)) {
            return;
        }
        NonNullList<ItemStack> items = be.getItems();
        if (allEmpty(items)) {
            diagDraw(be, DRAW_NO_ITEMS, 0, 0);
            return;
        }

        BlockPos pos = be.getBlockPos();
        if (!isLit(be)) {
            diagDraw(be, DRAW_UNLIT, 0, 0);
            return;
        }
        Pinhole ph = pinhole(be);
        Vec3 forward = ph.forward();
        Vec3 eye = ph.eye();
        Vec3 right = ph.right();
        Vec3 up = ph.up();
        Vec3 normal = up.cross(right).normalize();
        double coneK = ph.coneK();

        ProjectorClipFn fn = subLevelClip;

        double centerDist = clipDist(fn, level, pos, eye, forward);
        double cTL = clipDist(fn, level, pos, eye, coneDir(forward, right, up, -coneK, +coneK));
        double cTR = clipDist(fn, level, pos, eye, coneDir(forward, right, up, +coneK, +coneK));
        double cBL = clipDist(fn, level, pos, eye, coneDir(forward, right, up, -coneK, -coneK));
        double cBR = clipDist(fn, level, pos, eye, coneDir(forward, right, up, +coneK, -coneK));
        double minD = Double.MAX_VALUE, maxD = -1.0;
        boolean anyHit = false, allHit = true;
        for (double d : new double[]{centerDist, cTL, cTR, cBL, cBR}) {
            if (d >= 0.0) {
                anyHit = true;
                minD = Math.min(minD, d);
                maxD = Math.max(maxD, d);
            } else {
                allHit = false;
            }
        }
        if (!anyHit) {
            diagDraw(be, DRAW_NO_SURFACE, 0, 0);
            return;
        }
        boolean flat = allHit && (maxD - minD) < FLAT_TOL;

        PoseStack.Pose pose = poseStack.last();
        double ox = pos.getX(), oy = pos.getY(), oz = pos.getZ();

        int mode = be.getMode();
        ResourceLocation gradeId = frontGlassGradeId(be);
        int f = be.filledSlots().length;
        List<ProjectorSlides.Slide> slides = ProjectorSlides.of(be);
        if (slides.isEmpty()) {
            diagDraw(be, DRAW_NO_SLOTS, 0, 0);
            return;
        }

        double flatDist = Math.max(0.5, centerDist - SURFACE_EPS);
        Vec3 flatCenter = eye.add(forward.scale(flatDist));
        float flatHalf = BASE_HALF * (float) Mth.clamp(flatDist / REF_DIST, MIN_SCALE, MAX_SCALE);
        // the wall of a turned ship leans, and the quad leans with it so that no part sinks into the wall
        Vec3 flatRight = right, flatUp = up;
        double reach = centerDist / coneDir(forward, right, up, coneK, coneK).dot(forward);
        double tl = reach / cTL, tr = reach / cTR, bl = reach / cBL, br = reach / cBR;
        if (flat && Math.abs(tl + br - 2.0) < 1.0e-3 && Math.abs(tr + bl - 2.0) < 1.0e-3) {
            flatRight = right.add(forward.scale((tl + bl - tr - br) / (4.0 * coneK)));
            flatUp = up.add(forward.scale((bl + br - tl - tr) / (4.0 * coneK)));
        }

        Faces mesh = KEPT_LIGHT.computeIfAbsent(be, projector -> new KeptLight()).facesOf(be, ph);
        boolean canMesh = mesh.reached;
        if (DIAG_CONTRAPTION && subLevelClip != null && isOnContraption(be) && DIAG_LOGGED.add(pos)) {
            TheBeyond.LOGGER.info(
                    "[Projector M0] contraption be@{} facing={} filled={} anyHit={} centerDist={} meshFaces={} canMesh={} flat={}",
                    pos, state.getValue(ProjectorBlock.FACING), f, anyHit,
                    String.format(Locale.ROOT, "%.2f", centerDist), mesh.count, canMesh, flat);
        }

        int unresolved = 0, drawn = 0;
        for (ProjectorSlides.Slide slide : slides) {
            Resolved base = resolveTexture(slide.stack(), gradeId);
            if (base == null) {
                unresolved++;
                continue;
            }
            int j = slide.index();
            float opacity = base.opacity() * slide.opacity();
            ProjectorTexture.Region region = regionFor(mode, j, slide.count(), base.region());
            VertexConsumer vc = buffers.getBuffer(BeyondRenderTypes.projectorPack(base.texture()));
            double layerDepth = (mode == ProjectorBlockEntity.MODE_MIXUP) ? j * LAYER_DEPTH : 0.0;
            if (canMesh) {
                emitMeshSlot(vc, pose, mesh, region, opacity, base.flipV(), layerDepth, forward, ox, oy, oz);
            } else if (flat) {
                Vec3 quadCenter = flatCenter;
                if (mode == ProjectorBlockEntity.MODE_MIXUP) {
                    quadCenter = quadCenter.subtract(forward.scale(j * LAYER_DEPTH));
                    if (isFull(region)) {
                        double fan = j * LAYER_FAN * flatHalf;
                        quadCenter = quadCenter.add(flatRight.scale(fan)).add(flatUp.scale(fan));
                    }
                }
                emitRegionQuad(vc, pose, quadCenter, flatRight, flatUp, normal, flatHalf, region, opacity, base.flipV(), ox, oy, oz);
            } else {
                // the rays stay just inside the light, since one that grazes the edge of a block would pull the picture onto it
                emitConformGrid(vc, pose, eye, forward, right, up, normal, coneK * 0.9999, region,
                        opacity, base.flipV(), layerDepth, fn, level, pos, ox, oy, oz);
            }
            drawn++;
        }
        diagDraw(be, drawn == 0 ? DRAW_NO_TEXTURE : DRAW_OK, f, unresolved);
    }

    private static void diagDraw(ProjectorBlockEntity be, int code, int slots, int unresolved) {
        if (!DIAG_DRAW) {
            return;
        }
        int key = code * 1000 + unresolved;
        int[] last = DIAG_LAST_DRAW.computeIfAbsent(be.getBlockPos(), p -> new int[]{0, 0});
        if (last[0] == key || last[1] >= DIAG_DRAW_CAP) {
            return;
        }
        last[0] = key;
        last[1]++;
        String why = switch (code) {
            case DRAW_DEFERRED -> "drawn by the deferred decal";
            case DRAW_NO_ITEMS -> "not drawn: no items";
            case DRAW_UNLIT -> {
                BlockPos behind = be.getBlockPos().relative(be.getBlockState().getValue(ProjectorBlock.FACING).getOpposite());
                BlockState behindState = be.getLevel().getBlockState(behind);
                yield "not drawn: unlit (behind: " + BuiltInRegistries.BLOCK.getKey(behindState.getBlock())
                        + ", light " + behindState.getLightEmission(be.getLevel(), behind) + ")";
            }
            case DRAW_NO_SURFACE -> "not drawn: no surface within reach";
            case DRAW_NO_SLOTS -> "not drawn: no filled slot";
            case DRAW_NO_TEXTURE -> "not drawn: " + unresolved + " of " + slots + " slot(s) without an image";
            default -> "drawing " + slots + " slot(s), " + unresolved + " without an image";
        };
        TheBeyond.LOGGER.info("[Projector draw] be@{} {}", be.getBlockPos().toShortString(), why);
    }

    private static boolean isFull(ProjectorTexture.Region r) {
        return r.u0() == 0f && r.v0() == 0f && r.u1() == 1f && r.v1() == 1f;
    }

    static ProjectorTexture.Region regionFor(int mode, int j, int f, ProjectorTexture.Region itemRegion) {
        switch (mode) {
            case ProjectorBlockEntity.MODE_MIXUP:
                return itemRegion;
            case ProjectorBlockEntity.MODE_LINE: {
                float cell = 1f / f;
                float u0 = j * cell;
                float u1 = (j + 1) * cell;
                float v0 = 0.5f - cell / 2f;
                float v1 = 0.5f + cell / 2f;
                return new ProjectorTexture.Region(u0, v0, u1, v1);
            }
            case ProjectorBlockEntity.MODE_QUADRANT:
                return quadrantRegion(j, f);
            case ProjectorBlockEntity.MODE_CAROUSEL:
            default:
                return ProjectorTexture.Region.FULL;
        }
    }

    private static ProjectorTexture.Region quadrantRegion(int j, int f) {
        if (f == 1) {
            return new ProjectorTexture.Region(0.25f, 0.25f, 0.75f, 0.75f);
        }
        if (f == 2) {
            return j == 0
                    ? new ProjectorTexture.Region(0f, 0.25f, 0.5f, 0.75f)
                    : new ProjectorTexture.Region(0.5f, 0.25f, 1f, 0.75f);
        }
        if (f == 3) {
            return switch (j) {
                case 0 -> new ProjectorTexture.Region(0f, 0f, 0.5f, 0.5f);
                case 1 -> new ProjectorTexture.Region(0.5f, 0f, 1f, 0.5f);
                default -> new ProjectorTexture.Region(0.25f, 0.5f, 0.75f, 1f);
            };
        }
        int col = j % 2;
        int row = j / 2;
        float u0 = col * 0.5f;
        float v0 = row * 0.5f;
        return new ProjectorTexture.Region(u0, v0, u0 + 0.5f, v0 + 0.5f);
    }

    private static int projectorColor(float opacity) {
        int alpha = Mth.clamp((int) (opacity * PROJECTION_OPACITY * 255f), 0, 255);
        return (alpha << 24) | 0x00FFFFFF;
    }

    private static void emitRegionQuad(VertexConsumer vc, PoseStack.Pose pose, Vec3 c, Vec3 r, Vec3 u, Vec3 n,
                                       float half, ProjectorTexture.Region reg, float opacity, boolean flipV, double ox, double oy, double oz) {
        float qu0 = reg.u0(), qu1 = reg.u1();
        float qTop = 1f - reg.v0(), qBot = 1f - reg.v1();
        int color = projectorColor(opacity);
        float vBot = flipV ? 0f : 1f;
        float vTop = flipV ? 1f : 0f;

        vert(vc, pose, corner(c, r, u, half, qu0, qBot), ox, oy, oz, color, 0f, vBot, n);
        vert(vc, pose, corner(c, r, u, half, qu0, qTop), ox, oy, oz, color, 0f, vTop, n);
        vert(vc, pose, corner(c, r, u, half, qu1, qTop), ox, oy, oz, color, 1f, vTop, n);
        vert(vc, pose, corner(c, r, u, half, qu1, qBot), ox, oy, oz, color, 1f, vBot, n);
    }

    private static Vec3 coneDir(Vec3 forward, Vec3 right, Vec3 up, double su, double sv) {
        return forward.add(right.scale(su)).add(up.scale(sv)).normalize();
    }

    public static final class LightRay extends ClipContext {
        public LightRay(Vec3 from, Vec3 to) {
            super(from, to, Block.COLLIDER, Fluid.NONE, CollisionContext.empty());
        }

        @Override
        public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
            return isLightTransmitting(state) ? Shapes.empty() : super.getBlockShape(state, level, pos);
        }
    }

    private static double clipDist(ProjectorClipFn fn, Level level, BlockPos pos, Vec3 eye, Vec3 dir) {
        if (fn != null) {
            return fn.clip(level, pos, eye, dir, MAX_THROW);
        }
        try {
            BlockHitResult hit = level.clip(new LightRay(eye, eye.add(dir.scale(MAX_THROW))));
            return hit.getType() == HitResult.Type.MISS ? -1.0 : hit.getLocation().distanceTo(eye);
        } catch (RuntimeException e) {
            return -1.0;
        }
    }

    private static void emitConformGrid(VertexConsumer vc, PoseStack.Pose pose, Vec3 eye, Vec3 forward, Vec3 right, Vec3 up,
                                        Vec3 normal, double coneK, ProjectorTexture.Region reg, float opacity, boolean flipV,
                                        double layerDepth, ProjectorClipFn fn, Level level, BlockPos pos,
                                        double ox, double oy, double oz) {
        int color = projectorColor(opacity);
        int n = CONFORM_GRID;
        int stride = n + 1;
        double ru = reg.u1() - reg.u0(), rv = reg.v1() - reg.v0();

        Vec3[] hit = new Vec3[stride * stride];
        for (int gi = 0; gi <= n; gi++) {
            for (int gj = 0; gj <= n; gj++) {
                double iu = reg.u0() + ru * gi / n;
                double iv = reg.v0() + rv * gj / n;
                Vec3 dir = coneDir(forward, right, up, (iu * 2.0 - 1.0) * coneK, (1.0 - iv * 2.0) * coneK);
                double d = clipDist(fn, level, pos, eye, dir);
                if (d >= 0.0) {
                    Vec3 p = eye.add(dir.scale(Math.max(0.25, d - SURFACE_EPS)));
                    if (layerDepth != 0.0) {
                        p = p.subtract(forward.scale(layerDepth));
                    }
                    hit[gi * stride + gj] = p;
                }
            }
        }

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                Vec3 tl = hit[i * stride + j];
                Vec3 tr = hit[(i + 1) * stride + j];
                Vec3 bl = hit[i * stride + (j + 1)];
                Vec3 br = hit[(i + 1) * stride + (j + 1)];
                if (tl == null || tr == null || bl == null || br == null) {
                    continue;
                }
                if (!coplanar(tl, tr, bl, br)) {
                    continue;
                }
                float uL = (float) i / n, uR = (float) (i + 1) / n;
                float vT = flipV ? 1f - (float) j / n : (float) j / n;
                float vB = flipV ? 1f - (float) (j + 1) / n : (float) (j + 1) / n;
                Vec3 nrm = quadNormal(tl, tr, bl, eye, normal);
                vert(vc, pose, bl, ox, oy, oz, color, uL, vB, nrm);
                vert(vc, pose, tl, ox, oy, oz, color, uL, vT, nrm);
                vert(vc, pose, tr, ox, oy, oz, color, uR, vT, nrm);
                vert(vc, pose, br, ox, oy, oz, color, uR, vB, nrm);
            }
        }
    }

    private static Vec3 quadNormal(Vec3 tl, Vec3 tr, Vec3 bl, Vec3 eye, Vec3 def) {
        Vec3 nrm = tr.subtract(tl).cross(bl.subtract(tl));
        double len = nrm.length();
        if (len < 1.0e-6) {
            return def;
        }
        nrm = nrm.scale(1.0 / len);
        return nrm.dot(eye.subtract(tl)) < 0.0 ? nrm.scale(-1.0) : nrm;
    }

    private static boolean coplanar(Vec3 tl, Vec3 tr, Vec3 bl, Vec3 br) {
        Vec3 e1 = tr.subtract(tl);
        Vec3 e2 = bl.subtract(tl);
        Vec3 nrm = e1.cross(e2);
        double nl = nrm.length();
        if (nl < 1.0e-6) {
            return true;
        }
        double dev = Math.abs(br.subtract(tl).dot(nrm) / nl);
        double cell = Math.max(e1.length(), e2.length());
        return dev <= CREASE_FRAC * cell;
    }

    private static final Direction[] DIRS = Direction.values();

    record Plane(Vec3 point, Vec3 normal) {
    }

    private static final class Faces {
        // all corners share one array, since thousands of small objects read back slowly. Each one is x, y, z, u, v and its light
        private double[] data = new double[4096];
        private int end;
        private int count;
        private boolean reached;

        void add(Vec3 normal, double[] corners) {
            if (end + 4 + corners.length > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            data[end] = corners.length;
            data[end + 1] = normal.x;
            data[end + 2] = normal.y;
            data[end + 3] = normal.z;
            System.arraycopy(corners, 0, data, end + 4, corners.length);
            end += 4 + corners.length;
            count++;
        }
    }

    private static final Map<ProjectorBlockEntity, KeptLight> KEPT_LIGHT = new WeakHashMap<>();

    /** Shadow rays cost the most, so their answers are kept, in the order the faces ask, until a block in the light changes. */
    private static final class KeptLight {
        private final List<Object> seen = new ArrayList<>();
        private final BitSet shaded = new BitSet();
        private final Faces faces = new Faces();
        private int known;
        private int next;
        private boolean ready;

        Faces facesOf(ProjectorBlockEntity be, Pinhole ph) {
            Level level = be.getLevel();
            if (!sameBlocksAsBefore(level, be.getBlockPos(), be.getBlockState().getValue(ProjectorBlock.FACING), ph.coneK())) {
                known = 0;
                ready = false;
            }
            gatherShadowCasters(level, coneAABB(ph), ph.eye(), ph.forward());
            if (!ready || !shadowCasters.isEmpty()) {
                next = 0;
                faces.end = 0;
                faces.count = 0;
                faces.reached = false;
                buildMeshDecal(level, ph.eye(), ph.forward(), ph.right(), ph.up(), ph.coneK(), this);
                ready = shadowCasters.isEmpty();
            }
            return faces;
        }

        private boolean sameBlocksAsBefore(Level level, BlockPos pos, Direction facing, double coneK) {
            boolean same = true;
            Direction side = facing.getClockWise();
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            int i = 0;
            try {
                for (int depth = 0; depth < MAX_THROW + 4; depth++) {
                    int reach = Mth.ceil(coneK * depth) + 2;
                    for (int across = -reach; across <= reach; across++) {
                        LevelChunk chunk = level.getChunkAt(at.set(pos).move(facing, depth).move(side, across));
                        for (int y = pos.getY() - reach; y <= pos.getY() + reach; y++) {
                            BlockState state = chunk.getBlockState(at.setY(y));
                            same &= sameAsBefore(i++, state);
                            if (state.hasBlockEntity() || state.getBlock().hasDynamicShape()) {
                                // Create's factory gauge changes its shape without changing its state
                                same &= sameAsBefore(i++, state.getCollisionShape(level, at, CollisionContext.empty()).toAabbs());
                                same &= sameAsBefore(i++, state.getBlockSupportShape(level, at).toAabbs());
                            }
                            Integer placed = OffgridCompat.placedIn(level, at);
                            if (placed != null) {
                                same &= sameAsBefore(i++, placed);
                            }
                        }
                    }
                }
            } catch (RuntimeException e) {
                seen.clear();
                return false;
            }
            return same;
        }

        private boolean sameAsBefore(int i, Object now) {
            if (i == seen.size()) {
                seen.add(null);
            }
            if (now.equals(seen.get(i))) {
                return true;
            }
            seen.set(i, now);
            return false;
        }

        boolean isShaded(Level level, Vec3 eye, Vec3 p, BlockPos self) {
            if (next == known) {
                shaded.set(known++, blockOccluded(level, eye, p, self));
            }
            return shaded.get(next++);
        }
    }

    private static void buildMeshDecal(Level level, Vec3 eye, Vec3 forward, Vec3 right, Vec3 up, double coneK,
                                       KeptLight kept) {
        Plane[] planes = buildFrustumPlanes(eye, forward, right, up, coneK, MAX_THROW);
        AABB box = coneAABB(new Pinhole(eye, forward, right, up, coneK));
        if (box.maxX - box.minX > MAX_SPAN || box.maxY - box.minY > MAX_SPAN || box.maxZ - box.minZ > MAX_SPAN) {
            return;
        }
        BlockPos lo = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos hi = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos np = new BlockPos.MutableBlockPos();
        for (int x = lo.getX(); x <= hi.getX(); x++) {
            for (int y = lo.getY(); y <= hi.getY(); y++) {
                for (int z = lo.getZ(); z <= hi.getZ(); z++) {
                    if (kept.faces.count >= MAX_MESH_FACES) {
                        return;
                    }
                    AABB cell = new AABB(x, y, z, x + 1, y + 1, z + 1);
                    if (aabbOutside(cell, planes)) {
                        continue;
                    }
                    mp.set(x, y, z);
                    BlockState st = level.getBlockState(mp);
                    if (st.isAir() || st.canBeReplaced() || isLightTransmitting(st)) {
                        continue;
                    }
                    for (ModelQuad q : modelQuads(st)) {
                        if (q.cull() >= 0) {
                            Direction cf = Direction.from3DDataValue(q.cull());
                            np.set(x + cf.getStepX(), y + cf.getStepY(), z + cf.getStepZ());
                            BlockState front = level.getBlockState(np);
                            if (front.isFaceSturdy(level, np, cf.getOpposite()) && !isLightTransmitting(front)) {
                                continue;
                            }
                        }
                        emitQuad(level, q, x, y, z, eye, forward, right, up, coneK, kept);
                        if (kept.faces.count >= MAX_MESH_FACES) {
                            return;
                        }
                    }
                }
            }
        }
    }

    /** A quad is cut into small pieces so that the picture does not bend, with an alpha per corner so that their edges match. */
    private static void emitQuad(Level level, ModelQuad mq, double bx, double by, double bz, Vec3 eye, Vec3 forward,
                                 Vec3 right, Vec3 up, double coneK, KeptLight kept) {
        float[] m = mq.pos();
        Vec3[] q = {
                new Vec3(m[0] + bx, m[1] + by, m[2] + bz),
                new Vec3(m[3] + bx, m[4] + by, m[5] + bz),
                new Vec3(m[6] + bx, m[7] + by, m[8] + bz),
                new Vec3(m[9] + bx, m[10] + by, m[11] + bz),
        };
        Vec3 n = new Vec3(mq.nx(), mq.ny(), mq.nz());
        Vec3 center = q[0].add(q[1]).add(q[2]).add(q[3]).scale(0.25);
        if (n.dot(center.subtract(eye)) >= -1.0e-6) {
            return;
        }
        boolean anyFront = false;
        double uMin = 2, uMax = -1, vMin = 2, vMax = -1;
        for (int i = 0; i < 4; i++) {
            if (q[i].subtract(eye).dot(forward) >= NEAR_EPS) {
                anyFront = true;
            }
            double[] uv = billboardUV(q[i], eye, forward, right, up, coneK);
            uMin = Math.min(uMin, uv[0]); uMax = Math.max(uMax, uv[0]);
            vMin = Math.min(vMin, uv[1]); vMax = Math.max(vMax, uv[1]);
        }
        if (!anyFront || uMax < -0.05 || uMin > 1.05 || vMax < -0.05 || vMin > 1.05) {
            return;
        }
        boolean inside = uMax > 1.0e-6 && uMin < 1.0 - 1.0e-6 && vMax > 1.0e-6 && vMin < 1.0 - 1.0e-6;
        double span = Math.max(uMax - uMin, vMax - vMin);
        int sub = (int) Mth.clamp(Math.ceil(span / UV_CELL), 1, MAX_SUB);
        Vec3 e1 = q[1].subtract(q[0]);
        Vec3 e2 = q[3].subtract(q[0]);
        Vec3 warp = q[2].subtract(q[1]).subtract(q[3]).add(q[0]);
        // the shadow is measured on a grid of points, since rays from the four corners alone would miss a thin thing between them
        BlockPos self = BlockPos.containing(bx, by, bz);
        int osub = Math.min(sub, OCC_SUB);
        int ogw = osub + 1;
        double[] occ = new double[ogw * ogw];
        for (int oi = 0; oi <= osub; oi++) {
            for (int oj = 0; oj <= osub; oj++) {
                double os = (double) oi / osub, ot = (double) oj / osub;
                Vec3 op = q[0].add(e1.scale(os)).add(e2.scale(ot)).add(warp.scale(os * ot));
                boolean shaded = kept.isShaded(level, eye, op, self);
                kept.faces.reached |= inside && !shaded;
                occ[oi * ogw + oj] = shaded || entityShadowed(eye, op) ? 0.0 : 1.0;
            }
        }
        int gw = sub + 1;
        double[][] grid = new double[gw * gw][];
        for (int i = 0; i <= sub; i++) {
            double s = (double) i / sub;
            for (int j = 0; j <= sub; j++) {
                double t = (double) j / sub;
                Vec3 p = q[0].add(e1.scale(s)).add(e2.scale(t)).add(warp.scale(s * t));
                double[] uv = billboardUV(p, eye, forward, right, up, coneK);
                double alpha = vertexAlpha(n, p, eye) * sampleOcc(occ, osub, ogw, s, t);
                grid[i * gw + j] = new double[]{p.x, p.y, p.z, uv[0], uv[1], alpha};
            }
        }
        for (int i = 0; i < sub; i++) {
            for (int j = 0; j < sub; j++) {
                double[] c00 = grid[i * gw + j], c10 = grid[(i + 1) * gw + j], c11 = grid[(i + 1) * gw + (j + 1)], c01 = grid[i * gw + (j + 1)];
                if (c00[5] + c10[5] + c11[5] + c01[5] < 0.004) {
                    continue;
                }
                // every face is cut at the same edge of the cone, so that two faces that meet there leave no crack
                kept.faces.add(n, clip(join(c00, c10, c11, c01), 0.0, 0.0, 1.0, 1.0));
            }
        }
    }

    private static double vertexAlpha(Vec3 n, Vec3 p, Vec3 eye) {
        Vec3 rel = p.subtract(eye);
        double dist = rel.length();
        if (dist < 1.0e-4) {
            return 0.0;
        }
        double cos = -n.dot(rel) / dist;
        return cos < GRAZE_MIN ? 0.0 : 1.0;
    }

    private static double sampleOcc(double[] occ, int osub, int ogw, double s, double t) {
        double fs = s * osub, ft = t * osub;
        int is = Math.min((int) fs, osub - 1);
        int it = Math.min((int) ft, osub - 1);
        double ds = fs - is, dt = ft - it;
        double a = occ[is * ogw + it];
        double b = occ[(is + 1) * ogw + it];
        double c = occ[(is + 1) * ogw + (it + 1)];
        double d = occ[is * ogw + (it + 1)];
        return (1 - ds) * (1 - dt) * a + ds * (1 - dt) * b + ds * dt * c + (1 - ds) * dt * d;
    }

    private static final List<AABB> shadowCasters = new ArrayList<>();

    private static void gatherShadowCasters(Level level, AABB cone, Vec3 eye, Vec3 forward) {
        shadowCasters.clear();
        for (Entity e : level.getEntities((Entity) null, cone, ent -> !ent.isSpectator())) {
            AABB box = e.getBoundingBox();
            if (box.getCenter().subtract(eye).dot(forward) > 0.2) {
                shadowCasters.add(box);
                if (shadowCasters.size() >= MAX_SHADOW_CASTERS) {
                    return;
                }
            }
        }
    }

    private static boolean blockOccluded(Level level, Vec3 eye, Vec3 p, BlockPos self) {
        ProjectorOccFn fn = meshOcc;
        if (fn != null) {
            return fn.occ(level, eye, p, self) <= 0.0;
        }
        Vec3 rel = p.subtract(eye);
        double dist = rel.length();
        if (dist < 1.0e-4) {
            return false;
        }
        Vec3 dir = rel.scale(1.0 / dist);
        Vec3 end = eye.add(dir.scale(dist + 0.5));
        try {
            BlockHitResult hit = level.clip(new LightRay(eye, end));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(self)) {
                return false;
            }
            return hit.getLocation().distanceTo(eye) < dist - OCC_EPS;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean entityShadowed(Vec3 eye, Vec3 p) {
        if (shadowCasters.isEmpty()) {
            return false;
        }
        double dist = p.distanceTo(eye);
        for (AABB box : shadowCasters) {
            Optional<Vec3> hit = box.clip(eye, p);
            if (hit.isPresent() && hit.get().distanceTo(eye) < dist - OCC_EPS) {
                return true;
            }
        }
        return false;
    }

    record ModelQuad(int cull, float[] pos, float[] uv, double nx, double ny, double nz) {
    }

    private static final Map<BlockState, ModelQuad[]> MODEL_CACHE = new ConcurrentHashMap<>();

    public static void clearModelCache() {
        MODEL_CACHE.clear();
        KEPT_LIGHT.clear();
    }

    static ModelQuad[] modelQuads(BlockState state) {
        ModelQuad[] cached = MODEL_CACHE.get(state);
        if (cached != null) {
            return cached;
        }
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        RandomSource rand = RandomSource.create();
        List<ModelQuad> list = new ArrayList<>();
        for (int di = -1; di < DIRS.length; di++) {
            Direction face = di < 0 ? null : DIRS[di];
            int cull = face == null ? -1 : face.get3DDataValue();
            rand.setSeed(42L); // a fixed seed will do, since random variants mostly change the texture and not the geometry
            for (BakedQuad bq : model.getQuads(state, face, rand)) {
                int[] v = bq.getVertices();
                int stride = v.length / 4;
                float[] qp = new float[12];
                float[] qt = new float[8];
                for (int k = 0; k < 4; k++) {
                    qp[k * 3] = Float.intBitsToFloat(v[k * stride]);
                    qp[k * 3 + 1] = Float.intBitsToFloat(v[k * stride + 1]);
                    qp[k * 3 + 2] = Float.intBitsToFloat(v[k * stride + 2]);
                    qt[k * 2] = Float.intBitsToFloat(v[k * stride + 4]);
                    qt[k * 2 + 1] = Float.intBitsToFloat(v[k * stride + 5]);
                }
                Direction qd = bq.getDirection();
                list.add(new ModelQuad(cull, qp, qt, qd.getStepX(), qd.getStepY(), qd.getStepZ()));
            }
        }
        ModelQuad[] arr = list.toArray(new ModelQuad[0]);
        MODEL_CACHE.put(state, arr);
        return arr;
    }


    private static void emitMeshSlot(VertexConsumer vc, PoseStack.Pose pose, Faces faces,
                                     ProjectorTexture.Region reg, float opacity, boolean flipV, double layerDepth,
                                     Vec3 forward, double ox, double oy, double oz) {
        double u0 = reg.u0(), v0 = reg.v0(), u1 = reg.u1(), v1 = reg.v1();
        double du = u1 - u0, dv = v1 - v0;
        boolean fullRegion = u0 == 0.0 && v0 == 0.0 && u1 == 1.0 && v1 == 1.0;
        for (int at = 0, size; at < faces.end; at += 4 + size) {
            size = (int) faces.data[at];
            double[] poly = faces.data;
            int first = at + 4, last = first + size - 6;
            if (!fullRegion) {
                poly = clip(Arrays.copyOfRange(poly, first, first + size), u0, v0, u1, v1);
                first = 0;
                last = poly.length - 6;
            }
            if (last - first < 12) {
                continue;
            }
            Vec3 nrm = new Vec3(faces.data[at + 1], faces.data[at + 2], faces.data[at + 3]);
            // each face is lifted along its own normal, since a lift towards the lens would float the upper layers off the block
            Vec3 lift = nrm.scale(SURFACE_EPS + layerDepth);
            Vector3f n = pose.transformNormal((float) nrm.x, (float) nrm.y, (float) nrm.z, new Vector3f());
            for (int i = first + 6; i < last; i += 12) {
                emitMeshVert(vc, pose, poly, first, u0, v0, du, dv, flipV, opacity, n, lift, ox, oy, oz);
                emitMeshVert(vc, pose, poly, i, u0, v0, du, dv, flipV, opacity, n, lift, ox, oy, oz);
                emitMeshVert(vc, pose, poly, i + 6, u0, v0, du, dv, flipV, opacity, n, lift, ox, oy, oz);
                emitMeshVert(vc, pose, poly, Math.min(i + 12, last), u0, v0, du, dv, flipV, opacity, n, lift, ox, oy, oz);
            }
        }
    }

    private static void emitMeshVert(VertexConsumer vc, PoseStack.Pose pose, double[] poly, int at,
                                     double u0, double v0, double du, double dv, boolean flipV, float opacity, Vector3f n,
                                     Vec3 lift, double ox, double oy, double oz) {
        float texU = (float) ((poly[at + 3] - u0) / (du == 0.0 ? 1.0 : du));
        float vReg = (float) ((poly[at + 4] - v0) / (dv == 0.0 ? 1.0 : dv));
        float texV = flipV ? 1f - vReg : vReg;
        int alpha = Mth.clamp((int) (poly[at + 5] * opacity * PROJECTION_OPACITY * 255f), 0, 255);
        int color = (alpha << 24) | 0x00FFFFFF;
        double x = poly[at] + lift.x, y = poly[at + 1] + lift.y, z = poly[at + 2] + lift.z;
        Vector3f p = pose.pose().transformPosition((float) (x - ox), (float) (y - oy), (float) (z - oz), new Vector3f());
        vc.addVertex(p.x, p.y, p.z, color, texU, texV, OverlayTexture.NO_OVERLAY, FULL_BRIGHT, n.x, n.y, n.z);
    }

    private static double[] join(double[]... corners) {
        double[] poly = new double[corners.length * 6];
        for (int i = 0; i < corners.length; i++) {
            System.arraycopy(corners[i], 0, poly, i * 6, 6);
        }
        return poly;
    }

    private static double[] clip(double[] poly, double u0, double v0, double u1, double v1) {
        poly = clipAxis(poly, 3, true, u0);
        poly = clipAxis(poly, 3, false, u1);
        poly = clipAxis(poly, 4, true, v0);
        return clipAxis(poly, 4, false, v1);
    }

    private static double[] clipAxis(double[] in, int comp, boolean keepGreater, double bound) {
        boolean whole = true;
        for (int a = comp; a < in.length; a += 6) {
            whole &= keepGreater ? in[a] >= bound : in[a] <= bound;
        }
        if (whole || in.length < 18) {
            return in;
        }
        double[] out = new double[in.length * 2];
        int n = 0;
        for (int a = 0; a < in.length; a += 6) {
            int b = (a + 6) % in.length;
            boolean ina = keepGreater ? in[a + comp] >= bound : in[a + comp] <= bound;
            boolean inb = keepGreater ? in[b + comp] >= bound : in[b + comp] <= bound;
            if (ina) {
                System.arraycopy(in, a, out, n, 6);
                n += 6;
            }
            if (ina != inb) {
                double denom = in[b + comp] - in[a + comp];
                double t = Math.abs(denom) < 1.0e-12 ? 0.0 : (bound - in[a + comp]) / denom;
                for (int k = 0; k < 6; k++) {
                    out[n++] = in[a + k] + (in[b + k] - in[a + k]) * t;
                }
            }
        }
        return Arrays.copyOf(out, n);
    }

    static Plane[] buildFrustumPlanes(Vec3 eye, Vec3 forward, Vec3 right, Vec3 up, double coneK, double maxThrow) {
        Vec3 interior = eye.add(forward);
        return new Plane[]{
                sidePlane(eye, right.subtract(forward.scale(coneK)), interior),
                sidePlane(eye, right.scale(-1).subtract(forward.scale(coneK)), interior),
                sidePlane(eye, up.subtract(forward.scale(coneK)), interior),
                sidePlane(eye, up.scale(-1).subtract(forward.scale(coneK)), interior),
                new Plane(eye.add(forward.scale(NEAR_EPS)), forward),
                new Plane(eye.add(forward.scale(maxThrow)), forward.scale(-1)),
        };
    }

    private static Plane sidePlane(Vec3 eye, Vec3 raw, Vec3 interior) {
        Vec3 n = raw.normalize();
        if (interior.subtract(eye).dot(n) < 0.0) {
            n = n.scale(-1);
        }
        return new Plane(eye, n);
    }

    static boolean aabbOutside(AABB box, Plane[] planes) {
        for (Plane pl : planes) {
            Vec3 n = pl.normal();
            double px = n.x >= 0 ? box.maxX : box.minX;
            double py = n.y >= 0 ? box.maxY : box.minY;
            double pz = n.z >= 0 ? box.maxZ : box.minZ;
            if ((px - pl.point().x) * n.x + (py - pl.point().y) * n.y + (pz - pl.point().z) * n.z < -PLANE_EPS) {
                return true;
            }
        }
        return false;
    }

    static double[] billboardUV(Vec3 p, Vec3 eye, Vec3 forward, Vec3 right, Vec3 up, double coneK) {
        Vec3 rel = p.subtract(eye);
        double den = rel.dot(forward);
        if (den < 1.0e-6) {
            den = 1.0e-6;
        }
        double su = rel.dot(right) / den;
        double sv = rel.dot(up) / den;
        return new double[]{su / coneK * 0.5 + 0.5, 0.5 - sv / coneK * 0.5};
    }

    private static Vec3 corner(Vec3 c, Vec3 r, Vec3 u, float half, float un, float vn) {
        double ro = (un * 2.0 - 1.0) * half;
        double uo = (vn * 2.0 - 1.0) * half;
        return c.add(r.scale(ro)).add(u.scale(uo));
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose pose, Vec3 p, double ox, double oy, double oz, int color, float u, float v, Vec3 n) {
        vc.addVertex(pose, (float) (p.x - ox), (float) (p.y - oy), (float) (p.z - oz))
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }

    private static boolean allEmpty(NonNullList<ItemStack> items) {
        for (ItemStack s : items) {
            if (!s.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    static Resolved resolveTexture(ItemStack stack, ResourceLocation projectorGradeId) {
        boolean asPhoto = Grades.AS_PHOTO.equals(projectorGradeId);
        Components.SnapshotPixelsComponent px = stack.get(BeyondComponents.SNAPSHOT_PIXELS.get());
        if (px != null && px.width() > 0 && px.rgb().length == px.width() * px.height() * 3) {
            ResourceLocation gradeId = asPhoto ? Grades.photoGrade(stack) : projectorGradeId;
            return new Resolved(SnapshotTextures.get(px, gradeId), ProjectorTexture.Region.FULL, 1f, false);
        }
        ProjectorTexture pt = BeyondDataMapTypes.getProjectorTexture(stack);
        if (pt != null) {
            return new Resolved(pt.texture(), pt.region(), pt.opacity(), false);
        }
        ResourceLocation gradeId = asPhoto ? Grades.NONE : projectorGradeId;
        ResourceLocation icon = ItemIconTextures.get(stack, gradeId);
        // the game draws an icon into a texture that starts at the bottom, so the picture has to be flipped
        return icon != null ? new Resolved(icon, ProjectorTexture.Region.FULL, 1f, true) : null;
    }

    record Resolved(ResourceLocation texture, ProjectorTexture.Region region, float opacity, boolean flipV) {
    }

    @Override
    public AABB getRenderBoundingBox(ProjectorBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(MAX_THROW + 4);
    }

    @Override
    public boolean shouldRenderOffScreen(ProjectorBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
