package com.thebeyond.common.entity.util.rift;

public final class RiftShape {

    public static final int CELLS_PER_BLOCK = 4;
    public static final int LAST_STEP = 255;

    private final int width;
    private final int height;
    private final int floor;
    private final byte[] steps;

    RiftShape(final int width, final int height, final int floor, final byte[] steps) {
        this.width = width;
        this.height = height;
        this.floor = floor;
        this.steps = steps;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    public int floor() {
        return this.floor;
    }

    public int stepAt(final int x, final int y) {
        return x < 0 || y < 0 || x >= this.width || y >= this.height ? 0 : this.steps[y * this.width + x] & 0xFF;
    }

    public boolean isOpen(final int x, final int y, final int step) {
        int opensAt = this.stepAt(x, y);
        return opensAt != 0 && opensAt <= step;
    }
}
