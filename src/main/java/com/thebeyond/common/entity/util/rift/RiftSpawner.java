package com.thebeyond.common.entity.util.rift;

import com.thebeyond.common.entity.RiftEntity;
import com.thebeyond.common.registry.BeyondEntityTypes;
import com.thebeyond.common.registry.BeyondTags;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class RiftSpawner implements CustomSpawner {

    private static final int ROLL_TICKS = 200;
    private static final float ROLLS_PER_HOUR = 72000.0F / ROLL_TICKS;
    private static final int MAX_TRIES = 30;
    private static final int MIN_STAY = 3600;
    private static final int MAX_STAY = 6000;

    private static final int COLUMNS_TRIED = 12;
    private static final int MIN_DISTANCE = 16;
    private static final int MAX_DISTANCE = 40;
    private static final int GROUND_REACH = 24;
    private static final float AIR_SHARE = 0.25F;
    private static final float LOWEST_RISE = -0.3F;
    private static final float HIGHEST_RISE = 0.7F;
    private static final int CLEAR_BELOW = 6;
    private static final double SPACING = 96.0D;

    private final Object2IntMap<UUID> triesLeft = new Object2IntOpenHashMap<>();
    private int untilRoll = ROLL_TICKS;

    @Override
    public int tick(final ServerLevel level, final boolean spawnEnemies, final boolean spawnFriendlies) {
        if (--this.untilRoll > 0) {
            return 0;
        }
        this.untilRoll = ROLL_TICKS;
        int opened = 0;
        List<ServerPlayer> rolled = new ArrayList<>();
        for (ServerPlayer player : Util.toShuffledList(level.getPlayers(EntitySelector.NO_SPECTATORS).stream(), level.random)) {
            int tries = this.triesLeft.removeInt(player.getUUID());
            // friends in one place roll once, or a base full of players would always have a rift
            if (tries == 0 && rolled.stream().noneMatch(other -> other.closerThan(player, SPACING))) {
                rolled.add(player);
                tries = level.random.nextFloat() * ROLLS_PER_HOUR < RiftChances.perHour(level, player.blockPosition()) ? MAX_TRIES : 0;
            }
            if (tries == 0 || isRiftNear(level, player)) {
                continue;
            }
            if (openNear(level, player)) {
                opened++;
            } else if (tries > 1) {
                // a rift that finds no room waits a few minutes for the player to reach an open place
                this.triesLeft.put(player.getUUID(), tries - 1);
            }
        }
        return opened;
    }

    private static boolean isRiftNear(final ServerLevel level, final ServerPlayer player) {
        return !level.getEntitiesOfClass(RiftEntity.class, player.getBoundingBox().inflate(SPACING)).isEmpty();
    }

    private static boolean openNear(final ServerLevel level, final ServerPlayer player) {
        BlockPos centre = player.blockPosition();
        if (!level.isPositionEntityTicking(centre)) {
            return false;
        }
        RandomSource random = level.random;
        RiftEntity rift = new RiftEntity(BeyondEntityTypes.RIFT.get(), level);
        boolean inAir = random.nextFloat() < AIR_SHARE;
        for (int i = 0; i < COLUMNS_TRIED; i++) {
            float angle = random.nextFloat() * Mth.TWO_PI;
            float distance = Mth.nextFloat(random, MIN_DISTANCE, MAX_DISTANCE);
            BlockPos column = centre.offset(Math.round(Mth.cos(angle) * distance), 0, Math.round(Mth.sin(angle) * distance));
            // at this distance every chunk between two ticking ones is loaded, so nothing below waits for a chunk
            if (level.isPositionEntityTicking(column) && (inAir
                    ? hangs(level, rift, column.above(Math.round(distance * Mth.nextFloat(random, LOWEST_RISE, HIGHEST_RISE))), player)
                    : BlockPos.findClosestMatch(column, 0, GROUND_REACH, foot -> stands(level, rift, foot, player)).isPresent())) {
                rift.closeAfter(Mth.nextInt(random, MIN_STAY, MAX_STAY));
                return level.addFreshEntity(rift);
            }
        }
        return false;
    }

    private static boolean stands(final ServerLevel level, final RiftEntity rift, final BlockPos spot, final ServerPlayer player) {
        return SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, spot, rift.getType()) && fits(level, rift, spot, 1, player);
    }

    private static boolean hangs(final ServerLevel level, final RiftEntity rift, final BlockPos spot, final ServerPlayer player) {
        return !level.isOutsideBuildHeight(spot) && level.getWorldBorder().isWithinBounds(spot) && level.isEmptyBlock(spot)
                && fits(level, rift, spot, -CLEAR_BELOW, player);
    }

    private static boolean fits(final ServerLevel level, final RiftEntity rift, final BlockPos spot, final int clearFrom,
                                final ServerPlayer player) {
        if (!level.getBiome(spot).is(BeyondTags.HAS_RIFTS)) {
            return false;
        }
        Vec3 foot = spot.getBottomCenter();
        float yaw = Direction.getNearest(player.getX() - foot.x, 0.0D, player.getZ() - foot.z).toYRot();
        rift.moveTo(foot.x, foot.y, foot.z, yaw, 0.0F);
        AABB room = rift.getBoundingBoxForCulling().setMinY(foot.y + clearFrom);
        return level.noBlockCollision(rift, room) && player.hasLineOfSight(rift);
    }
}
