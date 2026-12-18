package com.thebeyond.common.entity;

import com.thebeyond.BeyondConfig;
import com.thebeyond.TheBeyond;
import com.thebeyond.common.block.EnadrakeHutBlock;
import com.thebeyond.common.block.EnatiousTotemSeedBlock;
import com.thebeyond.common.block.ObirootSproutBlock;
import com.thebeyond.common.block.RefugeBlock;
import com.thebeyond.common.block.blockentities.EnadrakeHutBlockEntity;
import com.thebeyond.common.block.blockentities.RefugeBlockEntity;
import com.thebeyond.common.block.blockstates.HutHeightProperty;
import com.thebeyond.common.item.components.Components;
import com.thebeyond.common.registry.*;
import com.thebeyond.common.village.EnadrakeHutVillage;
import com.thebeyond.common.village.EnadrakeVillages;
import com.thebeyond.util.ColorUtils;
import com.thebeyond.util.TeleportUtils;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;

public class EnadrakeEntity extends PathfinderMob {

    static final Predicate<ItemEntity> ALLOWED_ITEMS = (p_350086_) -> !p_350086_.hasPickUpDelay() && p_350086_.isAlive();
    private static final EntityDataAccessor<Byte> DATA_FLAGS_ID = SynchedEntityData.defineId(EnadrakeEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_SCREAM = SynchedEntityData.defineId(EnadrakeEntity.class, EntityDataSerializers.BOOLEAN);
    public int panic;
    public int onAWalkTimer = 0;
    private boolean insideHut = false;
    private BlockPos hutPosition = null;
    private int inHutTime = 0;
    private long restUntil = 0;
    public static final String VILLAGE_TAG = "VillageId";
    private static final int AREA_H = 15, AREA_V = 10;
    private static final int VILLAGE_REACH = 48, VILLAGE_LEAVE = 1200;
    private static final long[] NO_HUTS = new long[0];
    private long villageId = EnadrakeVillages.NONE;
    private int villageAway;
    private long[] villageHuts = NO_HUTS;
    private boolean outsideVillage;
    private boolean villageChecked;
    private double lastHomeDist = Double.MAX_VALUE;
    private boolean wasLeashed;
    private static boolean loggedGriefBypass;
    private static boolean loggedGriefRespected;
    private static boolean lootHookChecked;
    private boolean lootHookSeen;

     private boolean fleeToHut = false;
     public boolean shouldFleeToHut() { return fleeToHut; }
     public void setFleeToHut(boolean flee) { this.fleeToHut = flee; }

    public EnadrakeEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
        setCanPickUpLoot(true);
        this.setPersistenceRequired();
    }

    protected void registerGoals() {
        this.goalSelector.addGoal(0, new EnadrakeSearchForItemsGoal());
        //this.goalSelector.addGoal(0, new EnadrakeAdvanceStairGoal(this, 1.2, 10, 16));
        this.goalSelector.addGoal(0, new EnadrakeReproduceGoal(this, 1.2, 16, 5));
        this.goalSelector.addGoal(1, new EnadrakeStoreInHomeGoal(this, 1.2, 10, 16));
        this.goalSelector.addGoal(0, new EnadrakeBuildRefugeGoal(this, 1.2, 10, 10));
        this.goalSelector.addGoal(1, new EnadrakeEnterHutGoal(this, 1.2, 15, 10));
        this.goalSelector.addGoal(1, new EnadrakeHarvestGoal(this, 1.5, 15, 6));
        this.goalSelector.addGoal(2, new EnadrakeReturnToVillageGoal());
        this.goalSelector.addGoal(2, new MoveTowardsRestrictionGoal(this, 1));
        this.goalSelector.addGoal(2, new EnadrakeStrollGoal());
        this.goalSelector.addGoal(2, new RandomLookAroundGoal(this));
        this.goalSelector.addGoal(0, new EnadrakeHurtGoal(this, 1.5));
        this.goalSelector.addGoal(0, new LookAtPlayerGoal(this, Player.class, 3f));

        this.targetSelector.addGoal(0, new NearestAttackableTargetGoal<>(this, EnderglopEntity.class, true));
    }
    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.20000000298023224);
    }
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_FLAGS_ID, (byte)0);
        builder.define(DATA_SCREAM, false);
    }

    public void setDataScream(boolean i) {
        entityData.set(DATA_SCREAM, i);
    }
    public boolean getDataScream() {
        return entityData.get(DATA_SCREAM);
    }
    public boolean isInsideHut() { return insideHut; }
    public void setInsideHut(boolean inside) { this.insideHut = inside; }
    public BlockPos getHutPosition() { return hutPosition; }
    public void setHutPosition(BlockPos pos) { this.hutPosition = pos; }
    public int getInHutTime() { return inHutTime; }
    public boolean isResting() {
        long left = restUntil - level().getGameTime();
        return left > 0 && left <= BeyondConfig.ENADRAKE_REST_LIMIT;
    }
    public long getVillageId() {
        return villageId;
    }

    public boolean isOutsideVillage() {
        return outsideVillage;
    }

    public void setVillageId(long id) {
        villageId = id;
        villageAway = 0;
        villageChecked = false;
    }

    public long villageOf(EnadrakeVillages reg) {
        long v = reg.resolve(villageId);
        return v != EnadrakeVillages.NONE && reg.exists(v) ? v : EnadrakeVillages.NONE;
    }

    public void settleHome(ServerLevel level, BlockPos hut) {
        if (hutPosition != null) {
            EnadrakeVillages reg = EnadrakeVillages.get(level);
            long v = villageOf(reg);
            if (v != EnadrakeVillages.NONE && reg.hutVillage(hutPosition.asLong()) == v) return;
        }
        hutPosition = hut.immutable();
    }

    public void startRest() {
        int min = BeyondConfig.ENADRAKE_REST_MIN_TICKS.get();
        int max = Math.max(min, BeyondConfig.ENADRAKE_REST_MAX_TICKS.get());
        restUntil = level().getGameTime() + random.nextIntBetweenInclusive(min, max);
    }
    public void setInHutTime(int time) { this.inHutTime = time; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("InsideHut", insideHut);
        if (hutPosition != null) {
            tag.putLong("HutPosition", hutPosition.asLong());
        }
        tag.putInt("InHutTime", inHutTime);
        tag.putLong("RestUntil", restUntil);
        if (villageId != EnadrakeVillages.NONE) tag.putLong(VILLAGE_TAG, villageId);
        if (villageAway > 0) tag.putInt("VillageAway", villageAway);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        insideHut = tag.getBoolean("InsideHut");
        if (tag.contains("HutPosition")) {
            hutPosition = BlockPos.of(tag.getLong("HutPosition"));
        }
        inHutTime = tag.getInt("InHutTime");
        restUntil = tag.getLong("RestUntil");
        villageId = tag.contains(VILLAGE_TAG, Tag.TAG_LONG) ? tag.getLong(VILLAGE_TAG) : EnadrakeVillages.NONE;
        villageAway = tag.getInt("VillageAway");
        villageChecked = false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof LivingEntity) panic=220;
        return super.hurt(source, amount);
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return BeyondSoundEvents.ENADRAKE_DEATH.get();
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource damageSource) {
        return BeyondSoundEvents.ENADRAKE_HURT.get();
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return BeyondSoundEvents.ROOTS_CREAKING.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (panic > 0) panic--;
        if (onAWalkTimer > 0) onAWalkTimer--;
        if (level() instanceof ServerLevel serverLevel) villageTick(serverLevel);
        if (panic > 190) this.setYHeadRot(getYHeadRot()+(random.nextInt(-40, 40)));
        if (panic < 190 && panic > 140) this.setYHeadRot(getYHeadRot()+(random.nextInt(-10, 10)));
        if (panic == 190) scream();
        if (panic == 180) {
            Player player = this.level().getNearestPlayer(this, 16);

            if (player != null) {
                this.lookAt(player, 180, 180);
                // on a player the screech mutes the audio, on a mob DEAFENED is the FOV-stealth state
                player.addEffect(new MobEffectInstance(BeyondEffects.DEAFENED, 1200));
            }
        }
        if (panic == 175) setDataScream(false);
        if (this.navigation.isStuck()) level().addParticle(ColorUtils.dustOptions, this.getX(), this.getY(), this.getZ(), 0,0,0);
    }

    private void villageTick(ServerLevel level) {
        if (isRemoved()) return;
        boolean leashed = isLeashed();
        // a tick check and not a dropLeash override: a lost holder drops the leash through a static path that skips overrides
        if (wasLeashed && !leashed && isAlive()) EnadrakeHutVillage.onUnleash(level, this);
        wasLeashed = leashed;
        if (villageId != EnadrakeVillages.NONE && (!villageChecked || Math.floorMod(tickCount + getId(), 100) == 0)) checkVillage(level);
    }

    private void checkVillage(ServerLevel level) {
        villageChecked = true;
        EnadrakeVillages reg = EnadrakeVillages.get(level);
        villageId = reg.resolve(villageId);
        boolean live = reg.exists(villageId);
        if (live) reg.addResident(villageId, getUUID());
        villageHuts = live ? nearHuts(reg.huts(villageId)) : NO_HUTS;
        BlockPos at = blockPosition();
        boolean inside = inVillageArea(at.getX(), at.getY(), at.getZ());
        outsideVillage = live && !inside;
        if (inside || isLeashed()) {
            if (inside) villageAway = 0;
            lastHomeDist = Double.MAX_VALUE;
            return;
        }
        double d = villageHuts.length == 0 ? Double.MAX_VALUE : Math.sqrt(BlockPos.of(villageHuts[0]).distToCenterSqr(position()));
        boolean closer = d <= VILLAGE_REACH && d <= lastHomeDist - 0.5;
        lastHomeDist = d;
        if (!closer) villageAway += 100;
        if (villageAway >= VILLAGE_LEAVE) {
            reg.removeResident(getUUID());
            setVillageId(EnadrakeVillages.NONE);
            villageHuts = NO_HUTS;
            outsideVillage = false;
        }
    }

    private long[] nearHuts(LongSet huts) {
        LongArrayList near = new LongArrayList();
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (LongIterator it = huts.iterator(); it.hasNext(); ) {
            long h = it.nextLong();
            double dx = BlockPos.getX(h) + 0.5 - getX(), dy = BlockPos.getY(h) + 0.5 - getY(), dz = BlockPos.getZ(h) + 0.5 - getZ();
            double d = dx * dx + dy * dy + dz * dz;
            if (d > 80 * 80) continue;
            if (d < bestD) {
                bestD = d;
                best = near.size();
            }
            near.add(h);
        }
        if (best > 0) near.set(best, near.set(0, near.getLong(best)));
        return near.isEmpty() ? NO_HUTS : near.toLongArray();
    }

    private boolean inVillageArea(int x, int y, int z) {
        for (long h : villageHuts) {
            if (Math.abs(BlockPos.getX(h) - x) <= AREA_H && Math.abs(BlockPos.getZ(h) - z) <= AREA_H && Math.abs(BlockPos.getY(h) - y) <= AREA_V) {
                return true;
            }
        }
        return false;
    }

    /** A villageless enadrake keeps its sprout for the village it joins, where the sprout then counts in the limit. */
    public boolean keepsSprout(ItemStack stack) {
        return stack.is(BeyondBlocks.OBIROOT_SPROUT.asItem()) && level() instanceof ServerLevel sl
                && villageOf(EnadrakeVillages.get(sl)) == EnadrakeVillages.NONE;
    }

    private boolean mayAddToVillage() {
        if (villageId == EnadrakeVillages.NONE || outsideVillage || !(level() instanceof ServerLevel sl)) return false;
        return EnadrakeVillages.get(sl).hasRoom(villageId);
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && !insideHut) leaveVillageRecord();
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        // catches portals and /tp between dimensions, which skips removeAfterChangingDimensions
        if (getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) leaveVillageRecord();
    }

    private void leaveVillageRecord() {
        if (villageId != EnadrakeVillages.NONE && level() instanceof ServerLevel sl && EnadrakeVillages.peek(sl) instanceof EnadrakeVillages reg) {
            reg.removeResident(getUUID());
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        // Mob.aiStep picks nothing up while mobGriefing denies it, so the loop runs here unless the config says to respect it
        if (!level().isClientSide && canPickUpLoot() && isAlive() && !dead && !BeyondConfig.ENADRAKES_RESPECT_MOB_GRIEFING.get()) {
            if (EventHooks.canEntityGrief(level(), this)) {
                if (!lootHookChecked) {
                    lootHookChecked = true;
                    if (!lootHookSeen) TheBeyond.LOGGER.warn("[Beyond] The Enadrake loot hook is missing from Mob.aiStep, Enadrakes scan for items every tick");
                }
                return;
            }
            if (!loggedGriefBypass) {
                loggedGriefBypass = true;
                TheBeyond.LOGGER.info("[Beyond] mobGriefing denies item pickup here, Enadrakes gather anyway (EnadrakesRespectMobGriefing=false)");
            }
            if (!mayPickUpNow()) return;
            Vec3i reach = getPickupReach();
            for (ItemEntity item : level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(reach.getX(), reach.getY(), reach.getZ()))) {
                if (!item.isRemoved() && !item.getItem().isEmpty() && !item.hasPickUpDelay() && wantsToPickUp(item.getItem())) {
                    pickUpItem(item);
                }
            }
        }
    }

    private boolean mayGrief() {
        if (!BeyondConfig.ENADRAKES_RESPECT_MOB_GRIEFING.get() || EventHooks.canEntityGrief(level(), this)) {
            return true;
        }
        if (!loggedGriefRespected) {
            loggedGriefRespected = true;
            TheBeyond.LOGGER.info("[Beyond] mobGriefing denies it here and EnadrakesRespectMobGriefing is on, Enadrakes stop taking items, planting, harvesting and building");
        }
        return false;
    }

    public void scream() {
        level().playSound(this, BlockPos.containing(this.position()), BeyondSoundEvents.ENADRAKE_SCREECH.get(), SoundSource.HOSTILE, 2, 0.8f + random.nextFloat()*0.4f);

        AABB detectionBox = new AABB(getOnPos()).inflate(10);
        TargetingConditions conditions = TargetingConditions.forNonCombat().range(6).ignoreLineOfSight().selector((entity) -> entity instanceof EnadrakeEntity friend && friend.panic == 0);
        EnadrakeEntity friend = (EnadrakeEntity) level().getNearestEntity(EnadrakeEntity.class, conditions, null, position().x, position().y, position().z, detectionBox);

        setDataScream(true);
        BlockPos pos = findNearestSeed();

        if (level() instanceof ServerLevel serverLevel)
            serverLevel.sendParticles(ParticleTypes.ANGRY_VILLAGER, position().x, position().y+0.6, position().z, random.nextInt(3,6), 0.1, 1, 0.1, 0.01);

        if (pos != null) {
            EnatiousTotemSeedBlock seed = (EnatiousTotemSeedBlock) level().getBlockState(pos).getBlock();
            seed.activate(level().getBlockState(pos), level(), pos);
        }

        if (friend != null) {
            friend.panic = 192;
        }

         if (level() instanceof ServerLevel) {
             this.setFleeToHut(true);
         }
    }

    protected BlockPos findNearestSeed() {
        int i = 16;
        int j = 16;
        BlockPos blockpos = this.blockPosition();
        BlockPos.MutableBlockPos blockpos$mutableblockpos = new BlockPos.MutableBlockPos();

        for(int k = 0; k <= j; k = k > 0 ? -k : 1 - k) {
            for(int l = 0; l < i; ++l) {
                for(int i1 = 0; i1 <= l; i1 = i1 > 0 ? -i1 : 1 - i1) {
                    for(int j1 = i1 < l && i1 > -l ? l : 0; j1 <= l; j1 = j1 > 0 ? -j1 : 1 - j1) {
                        blockpos$mutableblockpos.setWithOffset(blockpos, i1, k - 1, j1);
                        if (this.isValidTarget(this.level(), blockpos$mutableblockpos)) {
                            return blockpos$mutableblockpos;
                        }
                    }
                }
            }
        }

        return null;
    }

    protected boolean isValidTarget(LevelReader level, BlockPos pos) {
        if (!level.getBlockState(pos).is(BeyondBlocks.ENATIOUS_TOTEM_SEED.get())) return false;
        return !level.getBlockState(pos).getValue(EnatiousTotemSeedBlock.POWERED);
    }

    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack itemstack = player.getItemInHand(hand);

        if (!level().isClientSide) {
            if (itemstack.is(Items.BONE_MEAL)) {
                itemstack.consume(1, player);
                if(this.level() instanceof ServerLevel level)
                    this.growUp(level);
                return InteractionResult.SUCCESS;
            }

            if (isHoldingItem()) {
                if (!this.getMainHandItem().isEmpty()) this.restUntil = 0;
                ItemEntity itementity = new ItemEntity(this.level(), this.getX(), this.getEyeY(), this.getZ(), this.getMainHandItem());
                itementity.setDeltaMovement(itementity.getDeltaMovement().add(0,0.2,0));
                this.level().addFreshEntity(itementity);
                playSound(BeyondSoundEvents.ROOTS_CREAKING.get());

                if (level() instanceof ServerLevel serverLevel)
                    serverLevel.sendParticles(ParticleTypes.ANGRY_VILLAGER, position().x, position().y+0.6, position().z, random.nextInt(1,3), 0.1, 0.2, 0.1, 0.01);

                this.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                this.setHoldingItem(false);

                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.CONSUME_PARTIAL;
    }

    public boolean isHoldingItem() {
        return this.getFlag(1);
    }

    public void setHoldingItem(boolean holdingItem) {
        this.setFlag(1, holdingItem);
    }

    private void setFlag(int flagId, boolean value) {
        if (value) {
            this.entityData.set(DATA_FLAGS_ID, (byte)((Byte)this.entityData.get(DATA_FLAGS_ID) | flagId));
        } else {
            this.entityData.set(DATA_FLAGS_ID, (byte)((Byte)this.entityData.get(DATA_FLAGS_ID) & ~flagId));
        }

    }

    private boolean getFlag(int flagId) {
        return ((Byte)this.entityData.get(DATA_FLAGS_ID) & flagId) != 0;
    }

    public boolean canHoldItem(ItemStack stack) {
        return this.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
    }

    private boolean mayPickUpNow() {
        return tickCount % 20 == 0 && getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
    }

    public boolean wantsLootScan() {
        lootHookSeen = true;
        return mayPickUpNow();
    }

    @Override
    protected void pickUpItem(ItemEntity itemEntity) {
        ItemStack itemstack = itemEntity.getItem();
        if (mayPickUpNow()) {
            this.onItemPickup(itemEntity);
            this.setItemSlot(EquipmentSlot.MAINHAND, itemstack.split(1));
            this.setGuaranteedDrop(EquipmentSlot.MAINHAND);
            this.take(itemEntity, 1);
            //itemEntity.discard();
            this.setHoldingItem(true);
            Player player = level().getNearestPlayer(this, 32);

            if (player != null && player instanceof ServerPlayer serverPlayer) {
                BeyondCriteriaTriggers.GIFT_ENADRAKE.get().trigger(serverPlayer);
            }
        }
    }

    private void growUp(ServerLevel level) {
        if (this.random.nextInt(3) == 0) {
            this.navigation.stop();
            level.registryAccess().registry(Registries.CONFIGURED_FEATURE).flatMap((p_258973_) -> {
                return p_258973_.getHolder(BeyondFeatures.OBIROOT.getId());
            }).ifPresent((p_255669_) -> {
                if(((ConfiguredFeature)p_255669_.value()).place(level, level.getChunkSource().getGenerator(), random, BlockPos.containing(this.position())))
                    this.discard();
            });
        }
    }


    class EnadrakeHarvestGoal extends MoveToBlockGoal {
        EnadrakeEntity enadrake;
        Boolean reachedTarget = false;
        private final int sproutSearchRange;
        private final int sproutVerticalRange;
        public EnadrakeHarvestGoal(EnadrakeEntity mob, double speedModifier, int searchRange, int verticalSearchRange) {
            super(mob, speedModifier, searchRange, verticalSearchRange);
            enadrake = mob;
            this.sproutSearchRange = searchRange;
            this.sproutVerticalRange = verticalSearchRange;
        }

        @Override
        protected boolean findNearestBlock() {
            Block sprout = BeyondBlocks.OBIROOT_SPROUT.get();
            BlockPos.MutableBlockPos found = spiral(this.mob, this.sproutSearchRange, this.sproutVerticalRange, this.verticalSearchStart,
                    state -> state.is(sprout) && state.getValue(ObirootSproutBlock.AGE) == 0,
                    pos -> this.mob.isWithinRestriction(pos) && this.isValidTarget(this.mob.level(), pos));
            if (found == null) return false;
            this.blockPos = found;
            return true;
        }
        @Override
        public boolean canUse() {
            ItemStack itemstack = enadrake.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!itemstack.isEmpty()) return false;

            return level().isRaining() && !enadrake.isResting() && enadrake.mayGrief() && enadrake.mayAddToVillage() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            ItemStack itemstack = enadrake.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!itemstack.isEmpty()) return false;
            if (!level().isRaining()) return false;

            return super.canContinueToUse();
        }

        public double acceptedDistance() {
            return 2.0F;
        }

        @Override
        protected boolean isValidTarget(LevelReader levelReader, BlockPos blockPos) {
            BlockState blockstate = levelReader.getBlockState(blockPos);
            return blockstate.is(BeyondBlocks.OBIROOT_SPROUT.get()) && blockstate.getValue(ObirootSproutBlock.AGE) == 0
                    && enadrake.inVillageArea(blockPos.getX(), blockPos.getY(), blockPos.getZ());
        }

        protected boolean isReachedTarget() {
            return this.reachedTarget;
        }

        @Override
        public void tick() {
            if (isReachedTarget() && isValidTarget(level(), this.getMoveToTarget().below()) && enadrake.mayAddToVillage()) {
                BlockPos blockpos = this.getMoveToTarget().below();
                BlockState blockstate = level().getBlockState(blockpos);


                if (level() instanceof ServerLevel serverLevel) {
                    Vec3 vec3 = Vec3.atCenterOf(blockpos).add((double)0.0F, (double)1, (double)0.0F);
                    serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, BeyondBlocks.PEEPING_OBIROOT.get().defaultBlockState()), vec3.x, vec3.y, vec3.z, 10, 0.0F, 0.0F, 0.0F, 0.0F);
                }
                level().playSound(enadrake, blockpos, BeyondBlocks.OBIROOT_SPROUT.get().asItem().getBreakingSound(), enadrake.getSoundSource(), 0.5F, 0.8f + random.nextFloat());

                FallingBlockEntity fallingblockentity = FallingBlockEntity.fall(level(), blockpos, blockstate);
                fallingblockentity.disableDrop();
                if (level() instanceof ServerLevel sl) {
                    long village = enadrake.villageOf(EnadrakeVillages.get(sl));
                    if (village != EnadrakeVillages.NONE) fallingblockentity.getPersistentData().putLong(EnadrakeVillages.FALLING_TAG, village);
                }
                enadrake.startRest();
            }

            BlockPos blockpos = new BlockPos(this.getMoveToTarget().getX(), (int) this.mob.position().y, this.getMoveToTarget().getZ());

            if (!blockpos.closerToCenterThan(this.mob.position(), this.acceptedDistance())) {
                this.reachedTarget = false;
                ++this.tryTicks;
                if (this.shouldRecalculatePath()) {
                    this.mob.getNavigation().moveTo((double)blockpos.getX() + (double)0.5F, (double)blockpos.getY(), (double)blockpos.getZ() + (double)0.5F, this.speedModifier);
                }
            } else {
                this.reachedTarget = true;
                --this.tryTicks;
            }
        }
    }

    class EnadrakeSearchForItemsGoal extends Goal {
        private int searchTicks = 0;
        private int stuckTicks = 0;
        private int cooldown = 0;

        public EnadrakeSearchForItemsGoal() {
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        public boolean canUse() {
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            if (EnadrakeEntity.this.onAWalkTimer > 0) return false;
            if (!EnadrakeEntity.this.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) return false;
            if (!EnadrakeEntity.this.mayGrief()) return false;

            List<ItemEntity> list = EnadrakeEntity.this.level().getEntitiesOfClass(ItemEntity.class, EnadrakeEntity.this.getBoundingBox().inflate((double)8.0F, (double)8.0F, (double)8.0F), EnadrakeEntity.ALLOWED_ITEMS);
            return !list.isEmpty() && EnadrakeEntity.this.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
        }

        public boolean canContinueToUse() {
            if (!EnadrakeEntity.this.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) return false;
            if (searchTicks > 100) return false;
            if (!EnadrakeEntity.this.mayGrief()) return false;
            List<ItemEntity> list = EnadrakeEntity.this.level().getEntitiesOfClass(ItemEntity.class, EnadrakeEntity.this.getBoundingBox().inflate((double)8.0F, (double)8.0F, (double)8.0F), EnadrakeEntity.ALLOWED_ITEMS);
            return !list.isEmpty();
        }

        public void start() {
            searchTicks = 0;
            stuckTicks = 0;
            List<ItemEntity> list = EnadrakeEntity.this.level().getEntitiesOfClass(ItemEntity.class, EnadrakeEntity.this.getBoundingBox().inflate((double)8.0F, (double)8.0F, (double)8.0F), EnadrakeEntity.ALLOWED_ITEMS);
            if (!list.isEmpty()) {
                EnadrakeEntity.this.getNavigation().moveTo(list.get(0), 1.2);
            }
        }

        public void tick() {
            searchTicks++;

            if (getNavigation().isStuck()) {
                stuckTicks++;
                if (stuckTicks > 60) {
                    searchTicks = 101;
                    cooldown = 100; // ~5 seconds before retrying
                } else if (stuckTicks % 10 == 0) {
                    List<ItemEntity> list = EnadrakeEntity.this.level().getEntitiesOfClass(ItemEntity.class, EnadrakeEntity.this.getBoundingBox().inflate((double)8.0F, (double)8.0F, (double)8.0F), EnadrakeEntity.ALLOWED_ITEMS);
                    if (list.size() == 1) {
                        ItemEntity item = list.getFirst();
                        level().playSound(item, BlockPos.containing(item.position()), BeyondSoundEvents.ENADRAKE_TELEPORT.get(), SoundSource.BLOCKS,0.58f,1);
                        item.moveTo(EnadrakeEntity.this.position());
                    }
                    if (!list.isEmpty()) {
                        EnadrakeEntity.this.getNavigation().moveTo(list.get(0), 1.2);
                    }
                }
            } else {
                stuckTicks = 0;

                if (searchTicks % 20 == 0) {
                    List<ItemEntity> list = EnadrakeEntity.this.level().getEntitiesOfClass(ItemEntity.class, EnadrakeEntity.this.getBoundingBox().inflate((double)8.0F, (double)8.0F, (double)8.0F), EnadrakeEntity.ALLOWED_ITEMS);
                    ItemStack itemstack = EnadrakeEntity.this.getItemBySlot(EquipmentSlot.MAINHAND);
                    if (itemstack.isEmpty() && !list.isEmpty()) {
                        if (list.size() == 1) {
                            ItemEntity item = list.getFirst();
                            level().playSound(item, BlockPos.containing(item.position()), BeyondSoundEvents.ENADRAKE_TELEPORT.get(), SoundSource.BLOCKS, 0.5f, 1);
                            item.moveTo(EnadrakeEntity.this.position());
                        } else {
                            EnadrakeEntity.this.getNavigation().moveTo(list.get(0), 1.2);
                        }
                    }
                }
            }
        }
    }

    class EnadrakeGoHomeGoal extends Goal {

        @Override
        public boolean canUse() {
            return false;
        }
    }

    class EnadrakeHurtGoal extends PanicGoal {
        EnadrakeEntity mob;
        public EnadrakeHurtGoal(PathfinderMob mob, double speedModifier) {
            super(mob, speedModifier);
            this.mob = (EnadrakeEntity) mob;
        }

        @Override
        protected boolean shouldPanic() {
            return super.shouldPanic() || (mob != null && mob.panic > 0 && mob.panic < 180);
        }

        @Override
        public void start() {
            super.start();
        }
    }

    class EnadrakePlantFriendGoal extends Goal {

        @Override
        public boolean canUse() {
            return false;
        }
    }

    class EnadrakeAdvanceStairGoal extends MoveToBlockGoal {
        EnadrakeEntity entity;
        boolean reachedTarget;
        public EnadrakeAdvanceStairGoal(PathfinderMob mob, double speedModifier, int searchRange, int verticalSearchRange) {
            super(mob, speedModifier, searchRange, verticalSearchRange);
            this.entity = (EnadrakeEntity) mob;
        }

        @Override
        public boolean canUse() {
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!itemstack.isEmpty() && entity.mayGrief()) return super.canUse();
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            return super.canContinueToUse() && !itemstack.isEmpty();
        }

        public double acceptedDistance() {
            return 3.0F;
        }

        @Override
        protected boolean isValidTarget(LevelReader levelReader, BlockPos blockPos) {
            BlockState blockstate = levelReader.getBlockState(blockPos);
            if (blockstate.is(Blocks.END_STONE_BRICK_STAIRS)) {
                Direction d = blockstate.getValue(StairBlock.FACING);
                BlockState state = levelReader.getBlockState(blockPos.offset(d.getStepX(), 0, d.getStepZ()));
                if (state.is((Blocks.END_STONE_BRICK_STAIRS))) return false;
                state = levelReader.getBlockState(blockPos.offset(d.getStepX(), 1, d.getStepZ()));
                if (state.is((Blocks.END_STONE_BRICK_STAIRS))) return false;
                return true;
            }
            return false;
        }

        protected boolean isReachedTarget() {
            return this.reachedTarget;
        }

        @Override
        public void tick() {
            if (isReachedTarget()) {
                BlockPos pos = this.getMoveToTarget().below();
                BlockState b = mob.level().getBlockState(pos);
                if (b.is(Blocks.END_STONE_BRICK_STAIRS)) {
                    Direction d = b.getValue(StairBlock.FACING);
                    BlockState newState = Blocks.END_STONE_BRICK_STAIRS.defaultBlockState();

                    if (b.getValue(StairBlock.HALF) == Half.TOP) {
                        if (level().random.nextFloat() > 0.5) {
                            Direction c = d.getClockWise();
                            //if (level().random.nextFloat() > 0.5) {
                                c = d.getClockWise();
                                newState = newState.setValue(StairBlock.FACING, c);
                            //} else {
                            //    c = d.getCounterClockWise();
                            //    newState = newState.setValue(StairBlock.FACING, c);
                            //}
                            mob.getMainHandItem().shrink(1);
                            mob.level().setBlock(pos.offset(d.getStepX(), 0, d.getStepZ()).offset(c.getStepX(), 1, c.getStepZ()), newState, Block.UPDATE_ALL);
                            return;
                        } else {
                            mob.getMainHandItem().shrink(1);
                            newState = newState.setValue(StairBlock.FACING, b.getValue(StairBlock.FACING));
                            mob.level().setBlock(pos.offset(d.getStepX(), 1, d.getStepZ()), newState, Block.UPDATE_ALL);
                            return;
                        }
                    }

                    if (b.getValue(StairBlock.HALF) == Half.BOTTOM) {
                        newState = newState.setValue(StairBlock.FACING, b.getValue(StairBlock.FACING));
                        if (level().random.nextBoolean()) {
                            mob.getMainHandItem().shrink(1);
                            newState = newState.setValue(StairBlock.HALF, Half.BOTTOM);
                            mob.level().setBlock(pos.offset(d.getStepX(), 1, d.getStepZ()), newState, Block.UPDATE_ALL);
                            return;
                        }
                        else {
                            mob.getMainHandItem().shrink(1);
                            newState = newState.setValue(StairBlock.HALF, Half.TOP);
                            mob.level().setBlock(pos.offset(d.getStepX(), 0, d.getStepZ()), newState, Block.UPDATE_ALL);
                            return;
                        }
                    }
                }
            }

            BlockPos blockpos = new BlockPos(this.getMoveToTarget().getX(), this.getMoveToTarget().getY(), this.getMoveToTarget().getZ());

            if (!blockpos.closerToCenterThan(this.mob.position(), this.acceptedDistance())) {
                this.reachedTarget = false;
                ++this.tryTicks;
                if (this.shouldRecalculatePath()) {
                    this.mob.getNavigation().moveTo((double)blockpos.getX() + (double)0.5F, (double)blockpos.getY(), (double)blockpos.getZ() + (double)0.5F, this.speedModifier);
                }
            } else {
                this.reachedTarget = true;
                --this.tryTicks;
            }
        }
    }

    class EnadrakeStoreInHomeGoal extends MoveToBlockGoal {
        EnadrakeEntity entity;
        boolean reachedTarget;
        public EnadrakeStoreInHomeGoal(PathfinderMob mob, double speedModifier, int searchRange, int verticalSearchRange) {
            super(mob, speedModifier, searchRange, verticalSearchRange);
            this.entity = (EnadrakeEntity) mob;
        }

        @Override
        public boolean canUse() {
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!itemstack.isEmpty() && !entity.isResting() && !entity.outsideVillage && !entity.keepsSprout(itemstack)) return super.canUse();
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            if (itemstack.isEmpty()) return false;
            if (this.getMoveToTarget() == null) return false;

            // Recheck if target hut still has empty slot
            BlockPos targetPos = this.blockPos;
            BlockEntity hut = entity.level().getBlockEntity(targetPos);
            if (hut instanceof EnadrakeHutBlockEntity hutblockentity) {
                if (!hutblockentity.getTheItem().isEmpty()) return false;
            }

            return super.canContinueToUse();
        }

        public double acceptedDistance() {
            return 3.0F;
        }

        @Override
        protected boolean isValidTarget(LevelReader levelReader, BlockPos blockPos) {
            BlockState blockstate = levelReader.getBlockState(blockPos);
            if (!blockstate.is(BeyondBlocks.ENADRAKE_HUT.get())) return false;

            //Block belowBlock = levelReader.getBlockState(blockPos.below()).getBlock();
            //if (belowBlock instanceof EnadrakeHutBlock
            //    || belowBlock == BeyondBlocks.ENADRAKE_FLARE.get()
            //    || belowBlock == BeyondBlocks.ENGRAVED_END_STONE.get()) return false;

            BlockEntity hut = entity.level().getBlockEntity(blockPos);
            if (!(hut instanceof EnadrakeHutBlockEntity hutblockentity)) return false;
            return hutblockentity.getTheItem().isEmpty() && entity.level() instanceof ServerLevel sl && EnadrakeHutVillage.mayStore(sl, entity, hutblockentity);
        }

        @Override
        protected BlockPos getMoveToTarget() {
            if (this.blockPos == null) return super.getMoveToTarget();
            Level level = this.mob.level();

            BlockPos above = this.blockPos.above();
            if (level.getBlockState(above).isAir()) return above;

            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos lateral = this.blockPos.relative(dir);
                if (level.getBlockState(lateral).isAir()
                        && level.getBlockState(lateral.above()).isAir()) {
                    return lateral;
                }
            }

            BlockPos.MutableBlockPos scan = above.mutable();
            for (int i = 0; i < 16; i++) {
                scan.move(Direction.UP);
                if (level.getBlockState(scan).isAir()) return scan.immutable();
            }

            return above;
        }

        protected boolean isReachedTarget() {
            return this.reachedTarget;
        }

        @Override
        public void tick() {
            if (isReachedTarget()) {
                BlockPos pos = this.blockPos;
                BlockEntity hut = level().getBlockEntity(pos);
                if (hut instanceof EnadrakeHutBlockEntity hutblockentity) {
                    ItemStack itemstack1 = hutblockentity.getTheItem();
                    if (itemstack1.isEmpty()) {
                        EnadrakeHutBlock.fillHut(entity.getMainHandItem(), level(), pos, entity, hutblockentity, itemstack1);
                        entity.panic = 50;
                        entity.startRest();
                    } else {
                        this.stop();
                    }
                }
            }

            BlockPos blockpos = new BlockPos(this.getMoveToTarget().getX(), this.getMoveToTarget().getY(), this.getMoveToTarget().getZ());

            if (!blockpos.closerToCenterThan(this.mob.position(), this.acceptedDistance())) {
                this.reachedTarget = false;
                ++this.tryTicks;
                if (this.shouldRecalculatePath()) {
                    this.mob.getNavigation().moveTo((double)blockpos.getX() + (double)0.5F, (double)blockpos.getY(), (double)blockpos.getZ() + (double)0.5F, this.speedModifier);
                }
            } else {
                this.reachedTarget = true;
                --this.tryTicks;
            }
        }
    }

    class EnadrakeBuildRefugeGoal extends MoveToBlockGoal {
        EnadrakeEntity entity;
        boolean reachedTarget;

        public EnadrakeBuildRefugeGoal(PathfinderMob mob, double speedModifier, int searchRange, int verticalSearchRange) {
            super(mob, speedModifier, searchRange, verticalSearchRange);
            this.entity = (EnadrakeEntity) mob;
        }

        @Override
        public boolean canUse() {
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!itemstack.isEmpty() && itemstack.getRarity() != Rarity.EPIC && entity.mayGrief() && !entity.outsideVillage) return super.canUse();
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            return super.canContinueToUse() && !itemstack.isEmpty();
        }

        public double acceptedDistance() {
            return 3.0F;
        }

        @Override
        protected boolean isValidTarget(LevelReader levelReader, BlockPos blockPos) {
            BlockState blockstate = levelReader.getBlockState(blockPos);
            if (blockstate.is(BeyondBlocks.REFUGE.get())) {
                if (!blockstate.getValue(RefugeBlock.POWERED))
                    return entity.villageHuts.length == 0 || entity.inVillageArea(blockPos.getX(), blockPos.getY(), blockPos.getZ());
            }
            return false;
        }

        protected boolean isReachedTarget() {
            return this.reachedTarget;
        }

        @Override
        public void tick() {
            if (isReachedTarget()) {
                BlockPos pos = this.getMoveToTarget().below();
                BlockEntity refuge = level().getBlockEntity(pos);
                if (refuge instanceof RefugeBlockEntity refugeBlockEntity) {
                    refugeBlockEntity.printPattern();
                    entity.getItemBySlot(EquipmentSlot.MAINHAND).shrink(1);
                    entity.panic = 50;
                }
            }

            BlockPos blockpos = new BlockPos(this.getMoveToTarget().getX(), this.getMoveToTarget().getY(), this.getMoveToTarget().getZ());

            if (!blockpos.closerToCenterThan(this.mob.position(), this.acceptedDistance())) {
                this.reachedTarget = false;
                ++this.tryTicks;
                if (this.shouldRecalculatePath()) {
                    this.mob.getNavigation().moveTo((double)blockpos.getX() + (double)0.5F, (double)blockpos.getY(), (double)blockpos.getZ() + (double)0.5F, this.speedModifier);
                }
            } else {
                this.reachedTarget = true;
                --this.tryTicks;
            }
        }
    }

    /** Vanilla's MoveToBlockGoal scan, same order and result, skipping blocks a loaded section shows can never pass the test. */
    @Nullable
    static BlockPos.MutableBlockPos spiral(PathfinderMob mob, int range, int vertical, int start,
                                           Predicate<BlockState> mayPass, Predicate<BlockPos> test) {
        if (range <= 0) {
            return null;
        }
        Level level = mob.level();
        BlockPos center = mob.blockPosition();
        int cx0 = SectionPos.blockToSectionCoord(center.getX() - range + 1);
        int cz0 = SectionPos.blockToSectionCoord(center.getZ() - range + 1);
        int depth = SectionPos.blockToSectionCoord(center.getZ() + range - 1) - cz0 + 1;
        LevelChunk[] chunks = new LevelChunk[(SectionPos.blockToSectionCoord(center.getX() + range - 1) - cx0 + 1) * depth];
        for (int c = 0; c < chunks.length; c++) {
            chunks[c] = level.isDebug() ? null : level.getChunkSource().getChunkNow(cx0 + c / depth, cz0 + c % depth);
        }
        LevelChunkSection[] read = new LevelChunkSection[chunks.length];
        boolean[] viaTest = new boolean[chunks.length];
        boolean plain = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int k = start; k <= vertical; k = k > 0 ? -k : 1 - k) {
            int y = center.getY() + k - 1;
            boolean outside = level.isOutsideBuildHeight(y);
            if (!plain) {
                boolean any = false;
                for (int c = 0; c < chunks.length; c++) {
                    LevelChunk chunk = chunks[c];
                    int index = chunk == null ? -1 : chunk.getSectionIndex(y);
                    // out of height the level gives void air without a chunk, and an unloaded chunk must load as in vanilla
                    viaTest[c] = outside ? mayPass.test(Blocks.VOID_AIR.defaultBlockState())
                            : chunk == null || index < 0 || index >= chunk.getSections().length;
                    read[c] = null;
                    if (!outside && !viaTest[c]) {
                        LevelChunkSection section = chunk.getSection(index);
                        if (section.hasOnlyAir() ? mayPass.test(Blocks.AIR.defaultBlockState()) : section.maybeHas(mayPass)) {
                            read[c] = section;
                        }
                    }
                    any |= viaTest[c] || read[c] != null;
                }
                if (!any) {
                    continue;
                }
            }
            for (int l = 0; l < range; l++) {
                for (int i1 = 0; i1 <= l; i1 = i1 > 0 ? -i1 : 1 - i1) {
                    for (int j1 = i1 < l && i1 > -l ? l : 0; j1 <= l; j1 = j1 > 0 ? -j1 : 1 - j1) {
                        int x = center.getX() + i1;
                        int z = center.getZ() + j1;
                        if (!plain) {
                            int c = (SectionPos.blockToSectionCoord(x) - cx0) * depth + SectionPos.blockToSectionCoord(z) - cz0;
                            if (!viaTest[c]) {
                                LevelChunkSection section = read[c];
                                if (section == null) {
                                    continue;
                                }
                                BlockState state = section.hasOnlyAir() ? Blocks.AIR.defaultBlockState()
                                        : section.getBlockState(x & 15, y & 15, z & 15);
                                if (!mayPass.test(state)) {
                                    continue;
                                }
                            } else if (!outside && chunks[c] == null) {
                                // a chunk load runs queued main-thread tasks that may change blocks already ruled out
                                plain = true;
                            }
                        }
                        pos.set(x, y, z);
                        if (test.test(pos)) {
                            return pos;
                        }
                    }
                }
            }
        }
        return null;
    }

    class EnadrakeEnterHutGoal extends MoveToBlockGoal {
        EnadrakeEntity entity;
        boolean reachedTarget;
        int stuckTicks = 0;
        boolean giveUp;
        private final int hutSearchRange;
        private final int hutVerticalRange;
        // an unreachable home would be retried after every give-up, so one failed trip means nearest huts until the next stay
        private boolean homeFailed;
        private boolean homeTrip;

        public EnadrakeEnterHutGoal(PathfinderMob mob, double speedModifier, int searchRange, int verticalSearchRange) {
            super(mob, speedModifier, searchRange, verticalSearchRange);
            this.entity = (EnadrakeEntity) mob;
            this.hutSearchRange = searchRange;
            this.hutVerticalRange = verticalSearchRange;
        }

        @Override
        protected int nextStartTick(PathfinderMob mob) {
            return reducedTickDelay(20 + mob.getRandom().nextInt(40));
        }

        @Override
        protected boolean findNearestBlock() {
            BlockPos home = homeFailed ? null : entity.hutPosition;
            // a fleeing Enadrake takes the nearest hut, and the home only counts inside the scan window and never loads a chunk
            homeTrip = home != null && !entity.shouldFleeToHut() && inWindow(home)
                    && this.mob.level().getChunkSource().getChunkNow(home.getX() >> 4, home.getZ() >> 4) != null
                    && this.mob.isWithinRestriction(home) && this.isValidTarget(this.mob.level(), home);
            if (homeTrip) {
                this.blockPos = home;
                return true;
            }
            Block hut = BeyondBlocks.ENADRAKE_HUT.get();
            BlockPos.MutableBlockPos found = spiral(this.mob, this.hutSearchRange, this.hutVerticalRange, this.verticalSearchStart,
                    state -> state.is(hut), pos -> this.mob.isWithinRestriction(pos) && this.isValidTarget(this.mob.level(), pos));
            if (found == null) return false;
            this.blockPos = found;
            return true;
        }

        private boolean inWindow(BlockPos p) {
            BlockPos c = this.mob.blockPosition();
            int k = p.getY() - c.getY() + 1;
            return Math.abs(p.getX() - c.getX()) < this.hutSearchRange && Math.abs(p.getZ() - c.getZ()) < this.hutSearchRange
                    && k >= -this.hutVerticalRange && k <= this.hutVerticalRange;
        }

        @Override
        public boolean canUse() {
            if (entity.onAWalkTimer > 0) return false;
            if (entity.panic > 0) return false;
            if (entity.outsideVillage) return false;
            if (entity.shouldFleeToHut()) return super.canUse();
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!itemstack.isEmpty() && !entity.isResting() && !entity.keepsSprout(itemstack)) return false;
            if (!level().isRaining()) return super.canUse();
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            if (giveUp) return false;
            if (level().isRaining()) return false;
            if (this.getMoveToTarget() == null) return false;

            BlockPos targetPos = this.blockPos;
            BlockEntity hut = entity.level().getBlockEntity(targetPos);
            if (hut instanceof EnadrakeHutBlockEntity hutEntity) {
                if (!hutEntity.isAvailable()) return false;
            } else {
                return false;
            }

            return super.canContinueToUse();
        }

        @Override
        public void start() {
            super.start();
            this.stuckTicks = 0;
            this.giveUp = false;

            //BlockPos targetPos = this.getMoveToTarget().below();
            //BlockEntity hut = entity.level().getBlockEntity(targetPos);
            //if (hut instanceof EnadrakeHutBlockEntity hutEntity) {
            //    hutEntity.reserve(entity.getUUID());
            //}
        }

        @Override
        public void stop() {
            this.stuckTicks = 0;
            if (homeTrip && (giveUp || this.tryTicks > 1200)) homeFailed = true;
            //if (this.getMoveToTarget() != null) {
            //    BlockPos targetPos = this.getMoveToTarget().below();
            //    BlockEntity hut = entity.level().getBlockEntity(targetPos);
            //    if (hut instanceof EnadrakeHutBlockEntity hutEntity) {
            //        hutEntity.clearReservation(entity.getUUID());
            //    }
            //}


            super.stop();
        }

        public double acceptedDistance() {
            return 4.0F;
        }

        @Override
        protected boolean isValidTarget(LevelReader levelReader, BlockPos blockPos) {
            BlockState blockstate = levelReader.getBlockState(blockPos);
            if (!blockstate.is(BeyondBlocks.ENADRAKE_HUT.get())) return false;

            //Block belowBlock = levelReader.getBlockState(blockPos.below()).getBlock();
            //if (belowBlock instanceof EnadrakeHutBlock
            //    || belowBlock == BeyondBlocks.ENADRAKE_FLARE.get()
            //    || belowBlock == BeyondBlocks.ENGRAVED_END_STONE.get()) return false;

            BlockEntity hut = entity.level().getBlockEntity(blockPos);
            if (!(hut instanceof EnadrakeHutBlockEntity hutblockentity)) return false;

            return hutblockentity.isAvailable() && entity.level() instanceof ServerLevel sl && EnadrakeHutVillage.mayEnter(sl, entity, hutblockentity);

            //hutblockentity.reserve(entity.getUUID());
            //return true;
        }

        @Override
        protected BlockPos getMoveToTarget() {
            if (this.blockPos == null) return super.getMoveToTarget();
            Level level = this.mob.level();

            BlockPos above = this.blockPos.above();
            if (level.getBlockState(above).isAir()) return above;

            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos lateral = this.blockPos.relative(dir);
                if (level.getBlockState(lateral).isAir()
                        && level.getBlockState(lateral.above()).isAir()) {
                    return lateral;
                }
            }

            BlockPos.MutableBlockPos scan = above.mutable();
            for (int i = 0; i < 16; i++) {
                scan.move(Direction.UP);
                if (level.getBlockState(scan).isAir()) return scan.immutable();
            }

            return above;
        }

        public boolean shouldRecalculatePath() {
            return this.tryTicks % 40 == 0;
        }

        protected boolean isReachedTarget() {
            return this.reachedTarget;
        }

        @Override
        public void tick() {
            BlockPos targetPos = this.getMoveToTarget();
            Vec3 enadrakePos = new Vec3(this.mob.position().x, targetPos.getY(), this.mob.position().z);

            if (!targetPos.closerToCenterThan(enadrakePos, this.acceptedDistance())) {
                this.reachedTarget = false;
                ++this.tryTicks;
                if (this.shouldRecalculatePath()) {
                    this.mob.getNavigation().moveTo((double)targetPos.getX() + (double)0.5F, (double)targetPos.getY(), (double)targetPos.getZ() + (double)0.5F, this.speedModifier);
                }
            } else {
                this.reachedTarget = true;
                --this.tryTicks;
            }

            if (isReachedTarget()) {
                BlockPos pos = this.blockPos;
                BlockEntity hut = level().getBlockEntity(pos);
                if (hut instanceof EnadrakeHutBlockEntity enadrakeHutBlockEntity && level() instanceof ServerLevel sl
                        && EnadrakeHutVillage.mayEnter(sl, entity, enadrakeHutBlockEntity)) {
                    if (!enadrakeHutBlockEntity.tryToEnter(this.entity)) {
                        giveUp = true;
                    }
                } else {
                    giveUp = true;
                }
            }

            // Give up if stuck for too long (e.g. blocked by flares/walls)
            if (mob.getNavigation().isStuck()) {
                stuckTicks++;
                if (stuckTicks > 60) {
                    giveUp = true;
                } else if (stuckTicks % 10 == 0) {
                    BlockPos blockpos = this.getMoveToTarget();
                    this.mob.getNavigation().moveTo(
                            (double)blockpos.getX() + 0.5, (double)blockpos.getY(), (double)blockpos.getZ() + 0.5,
                            this.speedModifier);
                }
            } else {
                stuckTicks = 0;
            }
        }
    }

    class EnadrakeReproduceGoal extends MoveToBlockGoal {
        EnadrakeEntity entity;
        boolean reachedTarget;
        int stuckTicks = 0;
        boolean giveUp;

        public EnadrakeReproduceGoal(PathfinderMob mob, double speedModifier, int searchRange, int verticalSearchRange) {
            super(mob, speedModifier, searchRange, verticalSearchRange);
            this.entity = (EnadrakeEntity) mob;
        }

        @Override
        public boolean canUse() {
            // re-planting at 10% per tick, since canUse is polled every tick and more would re-plant almost on pickup
            ItemStack itemstack = entity.getItemBySlot(EquipmentSlot.MAINHAND);
            if (itemstack.is(BeyondBlocks.OBIROOT_SPROUT.asItem()) && level().random.nextFloat() < 0.1f && !entity.isResting() && entity.mayGrief()
                    && entity.mayAddToVillage()) return super.canUse();
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            if (giveUp) return false;
            if (this.getMoveToTarget() == null) return false;
            if (!isValidTarget(level(), this.getMoveToTarget().below())) return false;
            return super.canContinueToUse();
        }

        @Override
        public void start() {
            super.start();
            //this.stuckTicks = 0;
        }

        @Override
        public void stop() {
            //this.stuckTicks = 0;
            super.stop();
        }

        public double acceptedDistance() {
            return 3.0F;
        }

        @Override
        protected boolean isValidTarget(LevelReader levelReader, BlockPos blockPos) {
            if (!levelReader.getBlockState(blockPos).is(BeyondTags.END_FLOOR_BLOCKS)) return false;
            return levelReader.getBlockState(blockPos.above()).isAir() && entity.inVillageArea(blockPos.getX(), blockPos.getY() + 1, blockPos.getZ());
        }

        @Override
        public void tick() {
            super.tick();

            if (this.isReachedTarget()) {
                BlockPos pos = this.getMoveToTarget(); // blockPos.above() = air above floor
                if (level().getBlockState(pos).isAir() && entity.mayAddToVillage() && level() instanceof ServerLevel sl) {
                    this.mob.getMainHandItem().consume(1, this.entity);
                    if (level().setBlock(pos, BeyondBlocks.OBIROOT_SPROUT.get().defaultBlockState().setValue(ObirootSproutBlock.AGE, 1), 3)) {
                        EnadrakeVillages reg = EnadrakeVillages.get(sl);
                        reg.addSprout(entity.villageOf(reg), pos.asLong());
                    }
                    entity.startRest();
                }
                this.stop();
            }

            // Give up if stuck for too long (e.g. blocked by flares/walls)
            if (mob.getNavigation().isStuck()) {
                stuckTicks++;
                if (stuckTicks > 60) {
                    giveUp = true;
                }
            } else {
                stuckTicks = 0;
            }
        }
    }

    class EnadrakeReturnToVillageGoal extends Goal {
        private double wantedX, wantedY, wantedZ;

        EnadrakeReturnToVillageGoal() {
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!outsideVillage || villageHuts.length == 0 || isLeashed()) return false;
            Vec3 target = DefaultRandomPos.getPosTowards(EnadrakeEntity.this, 16, 7, Vec3.atBottomCenterOf(BlockPos.of(villageHuts[0])), Math.PI / 2);
            if (target == null) return false;
            wantedX = target.x;
            wantedY = target.y;
            wantedZ = target.z;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return !getNavigation().isDone();
        }

        @Override
        public void start() {
            getNavigation().moveTo(wantedX, wantedY, wantedZ, 1);
        }
    }

    class EnadrakeStrollGoal extends RandomStrollGoal {
        EnadrakeStrollGoal() {
            super(EnadrakeEntity.this, 1);
        }

        @Override
        protected Vec3 getPosition() {
            Vec3 pos = super.getPosition();
            if (pos == null || villageHuts.length == 0) return pos;
            BlockPos p = BlockPos.containing(pos);
            return inVillageArea(p.getX(), p.getY(), p.getZ()) ? pos : null;
        }
    }
}
