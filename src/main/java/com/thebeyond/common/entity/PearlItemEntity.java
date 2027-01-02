package com.thebeyond.common.entity;

import com.thebeyond.common.registry.*;
import com.thebeyond.data.BeyondDataMaps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class PearlItemEntity extends ThrowableItemProjectile {
    public PearlItemEntity(EntityType<? extends ThrowableItemProjectile> entityType, Level level) {
        super(entityType, level);
        noPhysics = false;
    }

    @Override
    protected void onHit(HitResult result) {
        HitResult.Type type = result.getType();

        if (!this.level().isClientSide) {
            Vec3 motion = this.getDeltaMovement();
            if (type == HitResult.Type.ENTITY) {
                EntityHitResult entityHit = (EntityHitResult) result;
                if (motion.length() > 0.1) {
                    double v = (isInFluidType() ? 1 : 0.6);
                    this.setDeltaMovement(motion.multiply(-v, 0.4, -v));
                    if (entityHit.getEntity().isPushable()) entityHit.getEntity().setDeltaMovement(motion.multiply(v, 0.4, v));
                    if (this.isInFluidType()) {
                        this.playSound(BeyondSoundEvents.PEARL_CLINK.get(), 0.8F, 1 + level().random.nextFloat());
                        ServerLevel serverlevel = (ServerLevel)this.level();

                        AABB attackBox = new AABB(this.blockPosition()).inflate(10f);
                        List<Player> entities = level().getEntitiesOfClass(Player.class, attackBox);

                        for (Player entity : entities) {
                            if (entity instanceof ServerPlayer serverPlayer) {
                                BeyondCriteriaTriggers.CLINAMEN.get().trigger(serverPlayer);
                            }
                        }

                        serverlevel.sendParticles(ParticleTypes.SPLASH, getX(), getY(), getZ(), 4 + this.random.nextInt(10), 0.1F, 0.0, 0.1F, 0.0);

                    } else {
                        this.playSound(BeyondSoundEvents.PEARL_IMPACT.get(), 0.8F, 1.2F);
                    }

                } else {
                    this.setDeltaMovement(motion.multiply(-0.3, 0.1, -0.3));
                }
                this.hasImpulse = true;
            } else if (this.getDeltaMovement().length() > 0.1 && type == HitResult.Type.BLOCK) {
                BlockHitResult blockHit = (BlockHitResult) result;
                Direction face = blockHit.getDirection();
                if (level().getBlockState(blockHit.getBlockPos()).is(Blocks.WATER)) return;
                if (face == Direction.UP) {
                    float y = Math.abs(motion.y)<0.1 ? 0 : (float) (motion.y * -0.5f);
                    this.setDeltaMovement(motion.x, y, motion.z);
                    this.setOnGround(true);
                    this.playSound(BeyondSoundEvents.PEARL_IMPACT.get(), 0.5F, 1.5F);
                } else if (face == Direction.DOWN) {
                    this.setDeltaMovement(motion.x * 0.8, -Math.abs(motion.y) * 0.5, motion.z * 0.8);
                    this.playSound(BeyondSoundEvents.PEARL_IMPACT.get(), 0.6F, 1.0F);
                } else {
                    if (this.onGround() && this.canStepOnto(blockHit, motion)) return;
                    double bounceX = (face.getStepX() != 0) ? -motion.x * (isInFluidType() ? 1 : 0.7) : motion.x;
                    double bounceZ = (face.getStepZ() != 0) ? -motion.z * (isInFluidType() ? 1 : 0.7) : motion.z;
                    this.setDeltaMovement(bounceX, motion.y * 0.5, bounceZ);
                    this.playSound(BeyondSoundEvents.PEARL_IMPACT.get(), 0.7F, 1.0F);
                }
                this.hasImpulse = true;
            }
        }
    }

    private boolean canStepOnto(BlockHitResult hit, Vec3 motion) {
        BlockPos pos = hit.getBlockPos();
        VoxelShape shape = this.level().getBlockState(pos).getCollisionShape(this.level(), pos, CollisionContext.of(this));
        if (shape.isEmpty()) return false;
        double rise = pos.getY() + shape.max(Direction.Axis.Y) - this.getY();
        return rise <= this.maxUpStep() && this.level().noCollision(this, this.getBoundingBox().move(motion.x, rise + 1.0E-5, motion.z));
    }

    @Override
    public float maxUpStep() {
        return 0.125F;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.AMBIENT;
    }

    public BlockPos getBlockPosBelowThatAffectsMyMovement() {
        return this.getOnPos(0.999999F);
    }

    @Override
    public void tick() {
        this.baseTick();

        this.xo = this.getX();
        this.yo = this.getY();
        this.zo = this.getZ();
        Vec3 vec3 = this.getDeltaMovement();
        FluidType fluidType = this.getMaxHeightFluidType();

        if (tickCount%20 == 0 && level().random.nextInt(5) < 1) {
            if (fluidType == BeyondFluids.GELLID_VOID_TYPE.get()) {
                BaubleEntity bauble = new BaubleEntity(BeyondEntityTypes.BAUBLE.get(), level());
                int mul = level().random.nextInt(3) + 1;
                bauble.setDepth((byte) (2 * mul));
                bauble.setWidth((byte) (2 * mul));
                bauble.setHeight((byte) (2 * mul));
                bauble.setPos(this.position());
                bauble.setDeltaMovement(new Vec3(0.1f - random.nextFloat()*0.2, random.nextFloat()*0.2f, 0.1f - random.nextFloat()*0.2));
                level().addFreshEntity(bauble);
                bauble.setPersistenceRequired();

                if (this.level() instanceof ServerLevel serverLevel) {
                    for (ServerPlayer player : serverLevel.getPlayers(p -> p.distanceToSqr(this.getOnPos().getCenter()) < 8 * 8)) {
                        BeyondCriteriaTriggers.CREATE_BAUBLE.get().trigger(player);
                    }
                }

                this.discard();
            }
        }

        if (!fluidType.isAir() && !fluidType.isVanilla() && this.getFluidTypeHeight(fluidType) > (double)0.1F) {
            this.setUnderliquidMovement(0.99F);
        } else if (this.isInWater() && this.getFluidHeight(FluidTags.WATER) > (double)0.1F) {
            this.setUnderliquidMovement(1);
            this.setDeltaMovement(getDeltaMovement().multiply(1,0,1));
        } else if (this.isInLava() && this.getFluidHeight(FluidTags.LAVA) > (double)0.1F) {
            this.setUnderliquidMovement(0.95F);
        } else {
            this.applyGravity();
        }

        if (this.level().isClientSide) {
            this.noPhysics = false;
        } else {
            this.noPhysics = !this.level().noCollision(this, this.getBoundingBox().deflate(1.0E-7));
            if (this.noPhysics) {
                this.moveTowardsClosestSpace(this.getX(), (this.getBoundingBox().minY + this.getBoundingBox().maxY) / (double)2.0F, this.getZ());
            }
        }

        if (!this.onGround() || this.getDeltaMovement().horizontalDistanceSqr() > (double)1.0E-5F || (this.tickCount + this.getId()) % 4 == 0) {
            this.move(MoverType.SELF, this.getDeltaMovement());
            float f = 0.98F;

            if (this.onGround()) {
                BlockPos groundPos = this.getBlockPosBelowThatAffectsMyMovement();
                f = Math.min(this.level().getBlockState(groundPos).getFriction(this.level(), groundPos, this) * 1.5F, 1);
            }

            this.setDeltaMovement(this.getDeltaMovement().multiply((double)f, 0.98, (double)f));
            if (this.onGround()) {
                Vec3 vec31 = this.getDeltaMovement();
                if (vec31.y < (double)0.0F) {
                    this.setDeltaMovement(vec31.multiply((double)1.0F, (double)-0.5F, (double)1.0F));
                }
            }
        }

        this.hasImpulse |= this.updateInWaterStateAndDoFluidPushing();
        if (!this.level().isClientSide) {
            double d0 = this.getDeltaMovement().subtract(vec3).lengthSqr();
            if (d0 > 0.01) {
                this.hasImpulse = true;
            }
        }

        if (this.getDeltaMovement().length() < 0.01 && this.isInWater() && this.getFluidHeight(FluidTags.WATER) > (double)0.1F) {
            this.setDeltaMovement(getDeltaMovement().add(0.1 - random.nextFloat()*0.2, 0, 0.1 - random.nextFloat()*0.2));
        }

        HitResult hitresult = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hitresult.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hitresult)) {
            this.hitTargetOrDeflectSelf(hitresult);
        }

        this.checkInsideBlocks();

    }

    private void setUnderliquidMovement(float horizontalMovement) {
        Vec3 vec3 = this.getDeltaMovement();
        this.setDeltaMovement(vec3.x * horizontalMovement, vec3.y + (double)(vec3.y < (double)0.06F ? 5.0E-4F : 0.0F), vec3.z * horizontalMovement);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (target instanceof PearlItemEntity) {
            return true;
        }
        return super.canHitEntity(target);
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    @Override
    protected Item getDefaultItem() {
        return BeyondItems.PEARL_BEAD.asItem();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (tickCount < 20) return super.interact(player, hand);
        ItemStack pearl = this.getItem();
        player.addItem(pearl);
        player.playSound(SoundEvents.ITEM_PICKUP, 0.2F, ((level().random.nextFloat() - level().random.nextFloat()) * 0.7F + 1.0F) * 2.0F);

        if (player instanceof ServerPlayer serverPlayer) {
            BeyondCriteriaTriggers.COLLECT_PEARL.get().trigger(serverPlayer);
        }

        this.discard();
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isAttackable() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public @Nullable ItemStack getPickResult() {
        return getItem();
    }

    @Override
    public boolean mayInteract(Level level, BlockPos pos) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity()==null) return super.hurt(source, amount);
        Vec3 push = source.getEntity().position().subtract(this.position()).normalize().scale(-amount*0.5);
        setDeltaMovement(push);
        return super.hurt(source, amount);
    }

    @Override
    public float getPickRadius() {
        return 0.1f;
    }
}