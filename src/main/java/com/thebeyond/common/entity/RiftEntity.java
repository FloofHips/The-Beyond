package com.thebeyond.common.entity;

import com.google.common.collect.MapMaker;
import com.thebeyond.common.entity.util.rift.RiftChances;
import com.thebeyond.common.entity.util.rift.RiftLights;
import com.thebeyond.common.entity.util.rift.RiftLook;
import com.thebeyond.common.entity.util.rift.RiftShape;
import com.thebeyond.common.entity.util.rift.RiftShapeFactory;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Set;

public class RiftEntity extends Entity {

    private static final int OPEN_TICKS = 60;
    private static final int CLOSING_PACE = 2;
    private static final int COOLING_STEPS = 26;
    private static final int LIGHT_AT_FOOT = 10;
    private static final int LIGHT_CHECK_TICKS = 20;

    private static final EntityDataAccessor<Integer> DATA_SEED = SynchedEntityData.defineId(RiftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_COLUMNS = SynchedEntityData.defineId(RiftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ROWS = SynchedEntityData.defineId(RiftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_CLOSING = SynchedEntityData.defineId(RiftEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> DATA_PALETTE = SynchedEntityData.defineId(RiftEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_INTERIOR = SynchedEntityData.defineId(RiftEntity.class, EntityDataSerializers.STRING);
    private static final double VIEW_DISTANCE = 160.0D;

    // weak, since an older NeoForge drops the level of a reconfigured connection without an unload event
    public static final Set<RiftEntity> LOADED = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

    private final RiftLights lights = new RiftLights();
    @Nullable
    private RiftShape shape;
    @Nullable
    private RiftLook look;
    private int openTicks;
    private int lastOpenTicks;
    private int brightness;
    private long closesAt;

    public RiftEntity(final EntityType<?> type, final Level level) {
        super(type, level);
        this.noPhysics = true;
        if (!level.isClientSide) {
            this.entityData.set(DATA_SEED, this.random.nextInt());
        }
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (this.level().isClientSide) {
            LOADED.add(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (this.level().isClientSide) {
            LOADED.remove(this);
        }
    }

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder builder) {
        builder.define(DATA_SEED, 0);
        builder.define(DATA_COLUMNS, 0);
        builder.define(DATA_ROWS, 0);
        builder.define(DATA_CLOSING, false);
        builder.define(DATA_PALETTE, "");
        builder.define(DATA_INTERIOR, "");
    }

    @Override
    public void onSyncedDataUpdated(final EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SEED.equals(key) || DATA_COLUMNS.equals(key) || DATA_ROWS.equals(key)) {
            this.shape = null;
        } else if (DATA_PALETTE.equals(key) || DATA_INTERIOR.equals(key)) {
            this.look = null;
        }
    }

    public int getSeed() {
        return this.entityData.get(DATA_SEED);
    }

    public RiftShape getShape() {
        if (this.shape == null) {
            this.shape = RiftShapeFactory.create(this.getSeed(), this.entityData.get(DATA_COLUMNS), this.entityData.get(DATA_ROWS));
        }
        return this.shape;
    }

    public RiftLook getLook() {
        if (this.look == null) {
            this.look = RiftLook.of(this.entityData.get(DATA_PALETTE), this.entityData.get(DATA_INTERIOR));
        }
        return this.look;
    }

    private void chooseLook() {
        String palette = this.entityData.get(DATA_PALETTE);
        String interior = this.entityData.get(DATA_INTERIOR);
        // the palette is drawn first, since an interior kept to one palette would otherwise make that one open more often
        if (palette.isEmpty()) {
            palette = RiftChances.drawPalette(this, interior).toString();
            this.entityData.set(DATA_PALETTE, palette);
        }
        if (interior.isEmpty()) {
            this.entityData.set(DATA_INTERIOR, RiftChances.drawInterior(this, palette).toString());
        }
    }

    public boolean isInAir() {
        return this.level().isEmptyBlock(this.getOnPos());
    }

    public float getOpening(final float partialTick) {
        return eased(Mth.lerp(partialTick, this.lastOpenTicks, this.openTicks)) * (RiftShape.LAST_STEP + COOLING_STEPS);
    }

    private static float eased(final float ticks) {
        float open = ticks / OPEN_TICKS;
        return open * (2.0F - open);
    }

    public void close() {
        this.entityData.set(DATA_CLOSING, true);
    }

    public void closeAfter(final int ticks) {
        this.closesAt = this.level().getGameTime() + ticks;
    }

    @Override
    public void kill() {
        this.close();
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide) {
            this.chooseLook();
        } else if (this.entityData.get(DATA_PALETTE).isEmpty() || this.entityData.get(DATA_INTERIOR).isEmpty()) {
            return;
        }
        if (this.closesAt != 0L && this.level().getGameTime() >= this.closesAt) {
            this.close();
        }
        boolean closing = this.entityData.get(DATA_CLOSING);
        if (closing && this.openTicks == 0 && !this.level().isClientSide) {
            this.discard();
            return;
        }
        this.lastOpenTicks = this.openTicks;
        this.openTicks = Mth.clamp(this.openTicks + (closing ? -CLOSING_PACE : 1), 0, OPEN_TICKS);
        int wanted = Math.round(LIGHT_AT_FOOT * eased(this.openTicks));
        if (wanted != this.brightness || this.tickCount % LIGHT_CHECK_TICKS == 0) {
            this.shine(wanted);
        }
    }

    private void shine(final int level) {
        this.brightness = level;
        if (!this.level().isClientSide) {
            this.lights.update(this.level(), this.blockPosition(), this.along(), this.getShape(), level);
        }
    }

    private Vec3 along() {
        return Vec3.directionFromRotation(0.0F, this.getYRot() - 90.0F);
    }

    @Override
    public void remove(final RemovalReason reason) {
        if (reason.shouldDestroy()) {
            this.shine(0);
        }
        super.remove(reason);
    }

    private void setOpenTicks(final int ticks) {
        this.openTicks = Mth.clamp(ticks, 0, OPEN_TICKS);
        this.lastOpenTicks = this.openTicks;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket(final ServerEntity tracker) {
        return new ClientboundAddEntityPacket(this, tracker, this.openTicks);
    }

    @Override
    public void recreateFromPacket(final ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        this.setOpenTicks(packet.getData());
    }

    @Override
    protected void readAdditionalSaveData(final CompoundTag tag) {
        if (!tag.contains("Rotation")) {
            this.setYRot(this.random.nextInt(4) * 90.0F);
        }
        if (tag.contains("Seed")) {
            this.entityData.set(DATA_SEED, tag.getInt("Seed"));
        }
        this.entityData.set(DATA_COLUMNS, clampSize(tag.getInt("Columns"), RiftShapeFactory.MAX_COLUMNS));
        this.entityData.set(DATA_ROWS, clampSize(tag.getInt("Rows"), RiftShapeFactory.MAX_ROWS));
        this.entityData.set(DATA_CLOSING, tag.getBoolean("Closing"));
        this.setOpenTicks(tag.getInt("OpenTicks"));
        this.closesAt = tag.getLong("ClosesAt");
        this.entityData.set(DATA_PALETTE, StringUtil.truncateStringIfNecessary(tag.getString("Palette"), 256, false));
        this.entityData.set(DATA_INTERIOR, StringUtil.truncateStringIfNecessary(tag.getString("Interior"), 256, false));
    }

    @Override
    protected void addAdditionalSaveData(final CompoundTag tag) {
        tag.putInt("Seed", this.getSeed());
        tag.putInt("Columns", this.entityData.get(DATA_COLUMNS));
        tag.putInt("Rows", this.entityData.get(DATA_ROWS));
        tag.putInt("OpenTicks", this.openTicks);
        tag.putBoolean("Closing", this.entityData.get(DATA_CLOSING));
        tag.putLong("ClosesAt", this.closesAt);
        tag.putString("Palette", this.entityData.get(DATA_PALETTE));
        tag.putString("Interior", this.entityData.get(DATA_INTERIOR));
    }

    private static int clampSize(final int size, final int most) {
        return size <= 0 ? 0 : Mth.clamp(size, 2, most);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        RiftShape shape = this.getShape();
        double half = shape.width() * 0.5D / RiftShape.CELLS_PER_BLOCK;
        double bottom = (double) -shape.floor() / RiftShape.CELLS_PER_BLOCK;
        Vec3 along = this.along().scale(half);
        return new AABB(this.position().subtract(along), this.position().add(along))
                .setMinY(this.getY() + bottom).setMaxY(this.getY() + bottom + (double) shape.height() / RiftShape.CELLS_PER_BLOCK)
                .inflate(2.0D);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(final double distance) {
        return distance < Mth.square(VIEW_DISTANCE * getViewScale());
    }

    @Override
    public void move(final MoverType type, final Vec3 movement) {
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean ignoreExplosion(final Explosion explosion) {
        return true;
    }
}
