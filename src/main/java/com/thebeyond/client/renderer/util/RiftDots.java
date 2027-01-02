package com.thebeyond.client.renderer.util;

import com.thebeyond.common.entity.util.rift.RiftShape;
import net.minecraft.util.Mth;

/** The dots of a rift's place that one view needs. On the sheet a frame pixel is {@code parts} wide, a dot {@code across}. */
public record RiftDots(int left, int bottom, int columns, int rows, int parts, int across, float grain) {

    public static final int FRAME_PIXELS = RiftShape.CELLS_PER_BLOCK * RiftMesh.CELL_PIXELS;

    private static final float FINER_FROM = 8.0F;
    private static final float USUAL_ZOOM = 1.428F;
    private static final float NEAREST = 0.2F;
    private static final double GAIN = 0.2;
    private static final float CLOSE_ENOUGH = 1.12F;

    public static float perBlock(final float away, final float zoom) {
        float near = FINER_FROM / Math.max(away * USUAL_ZOOM / zoom, NEAREST);
        return FRAME_PIXELS * near * (float) Math.pow(Mth.clamp(near, 1.0F, FINER_FROM), GAIN);
    }

    public static float halfSizeFrom(final float away) {
        return 2.0F * Math.max(away, NEAREST);
    }

    public static RiftDots over(final RiftMesh.Cells cells, final float wanted) {
        float share = wanted / FRAME_PIXELS;
        int parts = Mth.ceil(share);
        int across = 1;
        for (int next = 2; parts > CLOSE_ENOUGH * share * across; next++) {
            int need = Mth.ceil(share * next - 0.001F);
            if (need * across < parts * next) {
                parts = need;
                across = next;
            }
        }
        int perCell = RiftMesh.CELL_PIXELS * parts;
        int left = cells.left * perCell / across;
        int bottom = cells.bottom * perCell / across;
        return new RiftDots(left, bottom, Mth.positiveCeilDiv(cells.right * perCell, across) - left,
                Mth.positiveCeilDiv(cells.top * perCell, across) - bottom, parts, across, 1.0F / wanted);
    }

    public float perBlock() {
        return (float) FRAME_PIXELS * this.parts / this.across;
    }

    public int sheetWidth() {
        return this.columns * this.across;
    }

    public int sheetHeight() {
        return this.rows * this.across;
    }

    public RiftMesh.Layout onSheet(final int width, final int height) {
        return new RiftMesh.Layout(RiftMesh.CELL_PIXELS * this.parts, this.left * this.across, this.bottom * this.across,
                width, height);
    }

    public RiftMesh.Layout oneTexelEach(final int width, final int height) {
        return new RiftMesh.Layout((float) RiftMesh.CELL_PIXELS * this.parts / this.across, this.left, this.bottom,
                width, height);
    }
}
