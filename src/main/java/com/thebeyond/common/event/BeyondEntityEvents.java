package com.thebeyond.common.event;

import com.thebeyond.BeyondConfig;
import com.thebeyond.TheBeyond;
import com.thebeyond.common.block.AuroraciteBlock;
import com.thebeyond.common.deafening.Deafening;
import com.thebeyond.common.registry.BeyondBlocks;
import com.thebeyond.common.registry.BeyondEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@EventBusSubscriber(modid = TheBeyond.MODID)
public class BeyondEntityEvents {

    @SubscribeEvent
    public static void onChorusFruitTeleport(EntityTeleportEvent.ChorusFruit event) {
        if (sinksInAuroracite(event)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEndermanTeleport(EntityTeleportEvent.EnderEntity event) {
        if (!(event.getEntity() instanceof EnderMan enderman)) return;

        BlockPos target = BlockPos.containing(event.getTargetX(), event.getTargetY(), event.getTargetZ());
        boolean insideFloor = enderman.level().getBlockState(target).is(BeyondBlocks.AURORACITE.get());
        if (insideFloor || sinksInAuroracite(event)) event.setCanceled(true);
    }

    private static boolean sinksInAuroracite(EntityTeleportEvent event) {
        Entity entity = event.getEntity();
        if (AuroraciteBlock.canEntityWalkOn(entity)) return false;

        Level level = entity.level();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(
                event.getTargetX(), event.getTargetY(), event.getTargetZ());
        int min = level.getMinBuildHeight();

        while (cursor.getY() > min) {
            BlockState below = level.getBlockState(cursor.below());
            if (below.blocksMotion()) return below.is(BeyondBlocks.AURORACITE.get());
            cursor.move(0, -1, 0);
        }
        return false;
    }

    /** A deafened mob acquires the player only through its FOV cone, via setTarget and StartAttacking (not the Warden). */
    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        if (mob.level().isClientSide) return;
        if (!(event.getNewAboutToBeSetTarget() instanceof Player player)) return;
        if (Deafening.isImmune(mob)) return;
        if (!Deafening.isDeafened(mob)) return;
        if (mob.getLastHurtByMob() == player) return;

        boolean nonVisual = Deafening.sensesViaVibration(mob);
        if (!nonVisual && Deafening.canSeeInFov(mob, player)) return;

        event.setCanceled(true);
        if (Deafening.TRACE && mob.tickCount % 20 == 0) {
            TheBeyond.LOGGER.debug("[Deafening] {} kept from targeting player (deaf; {})",
                    mob.getType().getDescriptionId(), nonVisual ? "non-visual hunter" : "outside FOV cone/LOS");
        }
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob)) return;
        if (mob.level().isClientSide) return;
        Deafening.tickStartle(mob);  // after the AI, so the stare wins over the look goals
        if (mob.tickCount % 10 != 0) return;
        if (!(mob.getTarget() instanceof Player player)) return;
        if (!BeyondConfig.DEAFENING_DISENGAGE.get()) return;
        if (Deafening.isImmune(mob) || Deafening.sensesViaVibration(mob)) return;
        if (!Deafening.isDeafened(mob)) return;
        if (mob.getLastHurtByMob() == player) return;
        if (Deafening.canSeeInFov(mob, player)) return;

        // goal mobs drop through setTarget (its null event is ignored above), brain mobs through the memory module
        mob.setTarget(null);
        mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        if (Deafening.TRACE) TheBeyond.LOGGER.debug("[Deafening] {} dropped player target (deaf + player left FOV cone/LOS)",
                mob.getType().getDescriptionId());
    }

    @SubscribeEvent
    public static void onEntityHurt(LivingDamageEvent.Post event) {
        Entity entity = event.getSource().getEntity();
        if (entity == null || entity == event.getEntity()) return;

        if (entity instanceof LivingEntity livingEntity && !livingEntity.hasEffect(BeyondEffects.EMPATHY)) return;
        entity.hurt(event.getSource(), event.getNewDamage());
    }
}
