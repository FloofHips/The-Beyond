package com.thebeyond.client.renderer.util;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thebeyond.common.entity.util.rift.RiftShape;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** The cells of a rift as quads over one shared lattice of corners, so that no movement can open a gap between two of them. */
public final class RiftMesh {

    public static final int CELL_PIXELS = 4;
    public static final int WALL_PIXELS = 32;

    private static final int GLOW_CELLS = 2;
    private static final int MARKED_CELLS = 4;
    private static final float TIP_LOSS = 0.7F;
    private static final float CELL = 1.0F / RiftShape.CELLS_PER_BLOCK;
    private static final int TOP = 0xFFFFFFFF;
    private static final int SIDE = 0xFFD6D6D6;
    private static final int BOTTOM = 0xFFAAAAAA;

    private final RiftShape shape;
    private final Layout onFrame;
    private final int[] glowSteps;
    private final float[] sway;
    private final float[] lift;
    private final float[] bend;
    private final float[] corners;
    private final Vector3f normal = new Vector3f();
    private final Vector3f point = new Vector3f();
    private final float[] phases = new float[4];
    private final IntList openCells = new IntArrayList();
    private final IntList glowingCells = new IntArrayList();
    private final List<Wall> walls = new ArrayList<>();
    private final Matrix4f placedPose = new Matrix4f();
    private float placedSeconds = Float.NaN;
    private int openedTo = -1;

    public RiftMesh(final RiftShape shape, final int seed) {
        this.shape = shape;
        this.onFrame = new Layout(CELL_PIXELS, 0, 0, this.textureWidth(), this.textureHeight());
        this.glowSteps = new int[shape.width() * shape.height()];
        for (int at = 0; at < this.glowSteps.length; at++) {
            this.glowSteps[at] = nearestStep(shape, at % shape.width(), at / shape.width());
        }
        int columns = shape.width() + 1;
        this.lift = new float[columns];
        this.bend = new float[columns];
        this.sway = new float[columns * (shape.height() + 1)];
        this.corners = new float[this.sway.length * 3];
        for (int at = 0; at < this.sway.length; at++) {
            if (this.isUsed(at % columns, at / columns)) {
                float side = 2.0F * (at % columns) / shape.width() - 1.0F;
                float up = 2.0F * (at / columns) / shape.height() - 1.0F;
                this.sway[at] = 0.35F + 0.65F * Mth.sqrt(side * side + up * up);
            }
        }
        for (int i = 0; i < this.phases.length; i++) {
            this.phases[i] = (seed >>> 8 * i & 0xFF) / 256.0F * Mth.TWO_PI;
        }
    }

    private static int nearestStep(final RiftShape shape, final int x, final int y) {
        int nearest = Integer.MAX_VALUE;
        for (int dy = -GLOW_CELLS; dy <= GLOW_CELLS; dy++) {
            for (int dx = -GLOW_CELLS; dx <= GLOW_CELLS; dx++) {
                int step = shape.stepAt(x + dx, y + dy);
                nearest = step == 0 ? nearest : Math.min(nearest, step);
            }
        }
        return nearest == Integer.MAX_VALUE ? 0 : nearest;
    }

    public int glowStepAt(final int x, final int y) {
        return this.glowSteps[y * this.shape.width() + x];
    }

    private boolean isUsed(final int cornerX, final int cornerY) {
        for (int y = Math.max(cornerY - 1, 0); y <= Math.min(cornerY, this.shape.height() - 1); y++) {
            for (int x = Math.max(cornerX - 1, 0); x <= Math.min(cornerX, this.shape.width() - 1); x++) {
                if (this.glowStepAt(x, y) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public int textureWidth() {
        return this.shape.width() * CELL_PIXELS;
    }

    public int textureHeight() {
        return this.shape.height() * CELL_PIXELS + 2 * WALL_PIXELS;
    }

    /** The shaders repeat this sway in swayAt and inSight leaves room for it, so all three change together. */
    public void place(final Matrix4f pose, final float seconds) {
        if (seconds == this.placedSeconds && pose.equals(this.placedPose)) {
            return;
        }
        this.placedPose.set(pose);
        this.placedSeconds = seconds;
        pose.transformDirection(0.0F, 0.0F, 1.0F, this.normal);
        int columns = this.shape.width() + 1;
        for (int cx = 0; cx < columns; cx++) {
            float x = cx * CELL;
            this.lift[cx] = 0.030F * Mth.sin(1.5F * x - 0.9F * seconds + this.phases[2]) + 0.018F * Mth.sin(2.9F * x + 1.7F * seconds + this.phases[3]);
            this.bend[cx] = 0.070F * Mth.sin(0.9F * x + 1.2F * seconds + this.phases[1]);
        }
        for (int row = 0; row <= this.shape.height(); row++) {
            float y = row * CELL;
            float shift = 0.030F * Mth.sin(1.7F * y + 1.1F * seconds + this.phases[0]) + 0.018F * Mth.sin(3.1F * y - 1.9F * seconds + this.phases[1]);
            float lean = 0.040F * Mth.sin(1.6F * y - 1.5F * seconds + this.phases[2]);
            for (int cx = 0; cx < columns; cx++) {
                int at = row * columns + cx;
                float sway = this.sway[at];
                if (sway != 0.0F) {
                    pose.transformPosition(cx * CELL + sway * shift, y + sway * this.lift[cx], sway * (this.bend[cx] + lean), this.point);
                    this.corners[3 * at] = this.point.x;
                    this.corners[3 * at + 1] = this.point.y;
                    this.corners[3 * at + 2] = this.point.z;
                }
            }
        }
    }

    /** Each ring reaches twice as far as the one before, since its dots are twice as large, and the last one takes the rest. */
    public List<Cells> inSight(final Matrix4f onScreen, final int opening, final Vector3f eye, final float reach,
                               final int rings) {
        this.open(opening);
        List<Cells> found = new ArrayList<>();
        for (int i = 0; i < rings; i++) {
            found.add(new Cells(i == 0 ? 0.0F : reach * (1 << i - 1), i == rings - 1 ? Float.MAX_VALUE : reach * (1 << i)));
        }
        Vector4f seen = new Vector4f();
        Vector4f sway = new Vector4f(0.0F);
        for (int axis = 0; axis < 3; axis++) {
            sway.fma(axis < 2 ? 0.1F + 0.5F * CELL : 0.15F, onScreen.getColumn(axis, seen).absolute());
        }
        for (int i = 0; i < this.openCells.size(); i++) {
            int x = this.openCells.getInt(i) % this.shape.width();
            int y = this.openCells.getInt(i) / this.shape.width();
            float middleX = (x + 0.5F) * CELL;
            float middleY = (y + 0.5F) * CELL;
            onScreen.transform(seen.set(middleX, middleY, 0.0F, 1.0F));
            if (Math.max(Math.abs(seen.x) - sway.x, Math.abs(seen.y) - sway.y) <= seen.w + sway.w) {
                float away = eye.distance(middleX, middleY, 0.0F);
                int ring = 0;
                while (away > found.get(ring).to) {
                    ring++;
                }
                found.get(ring).add(x, y);
            }
        }
        return found;
    }

    public void sheet(final VertexConsumer out, final Cells cells, final Layout layout) {
        for (int i = 0; i < cells.places.size(); i += 2) {
            this.cell(out, cells.places.getInt(i), cells.places.getInt(i + 1), layout);
        }
    }

    public void glow(final VertexConsumer out, final int opening) {
        this.open(opening);
        for (int i = 0; i < this.glowingCells.size(); i++) {
            int at = this.glowingCells.getInt(i);
            this.cell(out, at % this.shape.width(), at / this.shape.width(), this.onFrame);
        }
    }

    public void walls(final VertexConsumer out, final int opening, final Vector3f eye, final float depth, final boolean solid) {
        this.open(opening);
        float eyeX = eye.x * RiftShape.CELLS_PER_BLOCK;
        float eyeY = eye.y * RiftShape.CELLS_PER_BLOCK;
        float v1 = 1.0F - (float) (solid ? WALL_PIXELS : 0) / this.textureHeight();
        for (Wall wall : this.walls) {
            if ((eyeX - wall.x) * wall.sideX + (eyeY - wall.y) * wall.sideY > 0.0F) {
                this.wall(out, wall, depth * wall.rows / WALL_PIXELS, v1);
            }
        }
    }

    private void open(final int opening) {
        if (opening == this.openedTo) {
            return;
        }
        this.openedTo = opening;
        this.openCells.clear();
        this.glowingCells.clear();
        this.walls.clear();
        for (int y = 0; y < this.shape.height(); y++) {
            for (int x = 0; x < this.shape.width(); x++) {
                int glowsAt = this.glowStepAt(x, y);
                if (this.shape.isOpen(x, y, opening)) {
                    this.openCells.add(y * this.shape.width() + x);
                    this.addWall(x, y, -1, 0, opening);
                    this.addWall(x, y, 1, 0, opening);
                    this.addWall(x, y, 0, -1, opening);
                    this.addWall(x, y, 0, 1, opening);
                } else if (glowsAt != 0 && glowsAt <= opening) {
                    this.glowingCells.add(y * this.shape.width() + x);
                }
            }
        }
    }

    private void addWall(final int x, final int y, final int sideX, final int sideY, final int opening) {
        if (this.isWall(x, y, sideX, sideY, opening)) {
            int alongX = Math.abs(sideY);
            int alongY = Math.abs(sideX);
            int ends = (this.isWall(x - alongX, y - alongY, sideX, sideY, opening) ? 0 : 1)
                    + (this.isWall(x + alongX, y + alongY, sideX, sideY, opening) ? 0 : 2);
            int columns = this.shape.width();
            // the texture keeps its last four columns for the motes and for walls with a corner before, after or on both sides
            int column = ends == 0 ? (alongX * (x + 7 * y) + alongY * (y + 7 * x)) % (columns - MARKED_CELLS) : columns - 1 - ends;
            int rows = Math.round(WALL_PIXELS * (1.0F - TIP_LOSS * this.shape.stepAt(x, y) / RiftShape.LAST_STEP));
            this.walls.add(new Wall(x + Math.max(sideX, 0), y + Math.max(sideY, 0), sideX, sideY, column, rows));
        }
    }

    private boolean isWall(final int x, final int y, final int sideX, final int sideY, final int opening) {
        return this.shape.isOpen(x, y, opening) && !this.shape.isOpen(x + sideX, y + sideY, opening);
    }

    public void mote(final Matrix4f pose, final Matrix4f view, final VertexConsumer out, final float x, final float y,
                     final float z, final float size) {
        float u = 1.0F - 0.5F / this.textureWidth();
        float v = 1.0F - 0.5F / this.textureHeight();
        pose.transformPosition(x, y, z, this.point);
        for (int corner = 0; corner < 4; corner++) {
            float right = (corner == 1 || corner == 2 ? 0.5F : -0.5F) * size;
            float up = (corner >= 2 ? 0.5F : -0.5F) * size;
            vertex(out, this.point.x + view.m00() * right + view.m01() * up, this.point.y + view.m10() * right + view.m11() * up,
                    this.point.z + view.m20() * right + view.m21() * up, TOP, u, v);
        }
    }

    private void cell(final VertexConsumer out, final int x, final int y, final Layout layout) {
        float u0 = (x * layout.perCell - layout.left) / layout.width;
        float u1 = ((x + 1) * layout.perCell - layout.left) / layout.width;
        float v0 = (y * layout.perCell - layout.bottom) / layout.height;
        float v1 = ((y + 1) * layout.perCell - layout.bottom) / layout.height;
        this.corner(out, x, y, 0.0F, TOP, u0, v0);
        this.corner(out, x + 1, y, 0.0F, TOP, u1, v0);
        this.corner(out, x + 1, y + 1, 0.0F, TOP, u1, v1);
        this.corner(out, x, y + 1, 0.0F, TOP, u0, v1);
    }

    private void wall(final VertexConsumer out, final Wall wall, final float end, final float v1) {
        float u0 = (float) wall.column / this.shape.width();
        float u1 = (float) (wall.column + 1) / this.shape.width();
        float v0 = v1 - (float) wall.rows / this.textureHeight();
        int x1 = wall.x + Math.abs(wall.sideY);
        int y1 = wall.y + Math.abs(wall.sideX);
        int color = wall.sideY > 0 ? TOP : wall.sideY < 0 ? BOTTOM : SIDE;
        this.corner(out, wall.x, wall.y, 0.0F, color, u0, v0);
        this.corner(out, x1, y1, 0.0F, color, u1, v0);
        this.corner(out, x1, y1, end, color, u1, v1);
        this.corner(out, wall.x, wall.y, end, color, u0, v1);
    }

    private void corner(final VertexConsumer out, final int x, final int y, final float behind, final int color,
                        final float u, final float v) {
        int at = (y * (this.shape.width() + 1) + x) * 3;
        vertex(out, this.corners[at] + behind * this.normal.x, this.corners[at + 1] + behind * this.normal.y,
                this.corners[at + 2] + behind * this.normal.z, color, u, v);
    }

    private static void vertex(final VertexConsumer out, final float x, final float y, final float z, final int color,
                               final float u, final float v) {
        out.addVertex(x, y, z, color, u, v, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
    }

    private record Wall(int x, int y, int sideX, int sideY, int column, int rows) {
    }

    public static final class Cells {
        private final IntList places = new IntArrayList();
        private final float from;
        private final float to;
        int left = Integer.MAX_VALUE;
        int bottom = Integer.MAX_VALUE;
        int right;
        int top;

        private Cells(final float from, final float to) {
            this.from = from;
            this.to = to;
        }

        private void add(final int x, final int y) {
            this.places.add(x);
            this.places.add(y);
            this.left = Math.min(this.left, x);
            this.bottom = Math.min(this.bottom, y);
            this.right = Math.max(this.right, x + 1);
            this.top = Math.max(this.top, y + 1);
        }

        public boolean isEmpty() {
            return this.places.isEmpty();
        }

        public float from() {
            return this.from;
        }

        public float to() {
            return this.to;
        }
    }

    public record Layout(float perCell, int left, int bottom, int width, int height) {
    }
}
