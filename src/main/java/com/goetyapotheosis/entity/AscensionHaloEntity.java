package com.goetyapotheosis.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 仪式浮空展示物：不可交互、不可选取、不存档、无敌。
 * 通过同步的 ItemStack 决定渲染哪件物品。
 */
public class AscensionHaloEntity extends Entity {

    private static final EntityDataAccessor<ItemStack> DISPLAY_ITEM =
            SynchedEntityData.defineId(AscensionHaloEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> RENDER_SCALE =
            SynchedEntityData.defineId(AscensionHaloEntity.class, EntityDataSerializers.FLOAT);

    public AscensionHaloEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.setInvulnerable(true);
        this.noPhysics = true;
    }

    public void setDisplayItem(ItemStack stack) {
        this.entityData.set(DISPLAY_ITEM, stack.copy());
    }

    public ItemStack getDisplayItem() {
        return this.entityData.get(DISPLAY_ITEM);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DISPLAY_ITEM, ItemStack.EMPTY);
        this.entityData.define(RENDER_SCALE, 1.0F);
    }

    public void setRenderScale(float scale) {
        this.entityData.set(RENDER_SCALE, scale);
    }

    public float getRenderScale() {
        return this.entityData.get(RENDER_SCALE);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public void checkDespawn() {
    }

    @Override
    public boolean ignoreExplosion() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }
}
