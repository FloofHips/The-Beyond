package com.thebeyond.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thebeyond.common.entity.EnadrakeEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(Mob.class)
public abstract class MobLootScanMixin {
    @WrapOperation(method = "aiStep", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private <T extends Entity> List<T> the_beyond$skipIdleEnadrakeScan(Level level, Class<T> type, AABB area,
                                                                     Operation<List<T>> original) {
        if ((Object) this instanceof EnadrakeEntity e && !e.wantsLootScan()) {
            return List.of();
        }
        return original.call(level, type, area);
    }
}
