package dev.noen.swvehicles;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.UUID;

/** Клон-солдат: выполняет приказы отряда, стреляет и ездит в технике. */
public class CloneEntity extends PathfinderMob {
    public enum Order { FREE, FOLLOW, HOLD, BOARD }

    private static final EntityDataAccessor<Boolean> AIMING = SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> KNEEL = SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> PLATING = SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.FLOAT);
    private int talkCooldown = 200, replyDelay, lastSpoke = -100;
    private String reply;
    public static final byte FIRE = 90, RELOAD = 91, SALUTE = 92, SIGNAL = 93, ROLL = 94;
    private static final EntityDataAccessor<Integer> WEAPON = SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.INT);
    /** Выданное оружие; в руках может временно быть пистолет. */
    private Weapon primary;
    /** Клиент: сглаженная поза и счётчик выстрелов (для пары пистолетов). */
    public float[][] shownPose;
    public float shownAt;
    public int shots;

    public final Clone clone;
    private UUID owner;
    private Order order = Order.FREE;
    private BlockPos post;
    private boolean followedIntoVehicle;
    private int ammo, reload, cooldown, rollCooldown;

    /** Клиент: тик начала разовых анимаций. */
    public int fireSince = -100, reloadSince = -100, saluteSince = -100, signalSince = -100, rollSince = -100;

    public CloneEntity(EntityType<? extends CloneEntity> type, Level level, Clone clone) {
        super(type, level);
        this.clone = clone;
        arm(clone.weapon);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes(Clone clone) {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, clone.health)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(AIMING, false);
        entityData.define(WEAPON, 0);
        entityData.define(KNEEL, false);
        entityData.define(PLATING, MAX_PLATING);
    }

    public boolean aiming() { return entityData.get(AIMING); }
    public boolean kneeling() { return entityData.get(KNEEL); }
    public static final float MAX_PLATING = 30;
    /** Прочность брони. */
    public float plating() { return entityData.get(PLATING); }

    /** Пока броня цела, она принимает 60% урона и изнашивается. */
    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        if (!source.is(DamageTypeTags.BYPASSES_ARMOR) && plating() > 0) {
            float blocked = Math.min(plating(), amount * 0.6f);
            entityData.set(PLATING, plating() - blocked);
            amount -= blocked;
            if (plating() <= 0) bark("armor", Voice.ARMOR_COUNT);
        }
        super.actuallyHurt(source, amount);
    }

    // ---------- голос ----------

    private void say(String line) {
        int i = Voice.index("voice_" + line);
        if (i < 0) return;
        float pitch = new float[]{0.96f, 1.02f, 0.91f, 1.07f}[clone.ordinal()];
        level().playSound(null, getX(), getY() + 1.6, getZ(), SWVehicles.VOICES.get(i).get(), SoundSource.NEUTRAL, 1.2f, pitch);
        lastSpoke = tickCount;
        talkCooldown = 600 + random.nextInt(600);
    }

    /** Боевая реплика; молчим, если кто-то рядом только что говорил. */
    public void bark(String key, int count) {
        if (level().isClientSide || !isAlive()) return;
        for (CloneEntity mate : level().getEntitiesOfClass(CloneEntity.class, getBoundingBox().inflate(16))) {
            if (mate.tickCount - mate.lastSpoke < 30) return;
        }
        say(key + random.nextInt(count));
    }

    private void chatter() {
        if (talkCooldown > 0) talkCooldown--;
        if (replyDelay > 0 && --replyDelay == 0 && getTarget() == null) say(reply);
        if (talkCooldown > 0 || tickCount % 20 != 0 || getTarget() != null || random.nextInt(3) != 0) return;
        for (CloneEntity mate : level().getEntitiesOfClass(CloneEntity.class, getBoundingBox().inflate(8))) {
            if (mate == this || mate.getTarget() != null || mate.talkCooldown > 0) continue;
            int talk = random.nextInt(Voice.TALKS);
            say("talk" + talk + "_0");
            int first = Voice.index("voice_talk" + talk + "_0");
            mate.reply = "talk" + talk + "_1";
            mate.replyDelay = Voice.TICKS[first] + 8;
            mate.talkCooldown = 600 + random.nextInt(600);
            getLookControl().setLookAt(mate, 30, 30);
            mate.getLookControl().setLookAt(this, 30, 30);
            return;
        }
    }

    public Weapon weapon() { return Weapon.values()[Mth.clamp(entityData.get(WEAPON), 0, Weapon.values().length - 1)]; }

    private void draw(Weapon weapon) {
        entityData.set(WEAPON, weapon.ordinal());
        ammo = weapon.magazine;
        reload = 0;
        cooldown = 10;
    }

    public void arm(Weapon weapon) {
        primary = weapon;
        draw(weapon);
    }

    /** Вплотную длинную винтовку меняем на пистолет и обратно, когда враг отошёл. */
    private void chooseWeapon(double distance) {
        if (!primary.longRifle()) return;
        if (weapon() == primary && distance < 5) draw(Weapon.DC17);
        else if (weapon() != primary && distance > 9) draw(primary);
    }

    public boolean wounded() { return getHealth() < getMaxHealth() * 0.3f; }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new BlasterGoal());
        goalSelector.addGoal(3, new OrderGoal());
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override public boolean canUse() { return order == Order.FREE && super.canUse(); }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Mob.class, 15, true, false,
                e -> e instanceof Enemy && !(e instanceof EnderMan) && !(e instanceof ZombifiedPiglin)));
    }

    // ---------- свои и чужие ----------

    /** По игрокам и другим клонам не стреляем никогда. */
    private static boolean friendly(Entity e) { return e instanceof CloneEntity || e instanceof Player; }

    @Override
    public void setTarget(LivingEntity target) {
        if (target != null && friendly(target)) return;
        boolean alert = target != null && getTarget() == null && !level().isClientSide;
        super.setTarget(target);
        if (alert) {
            level().broadcastEntityEvent(this, SIGNAL);
            bark("contact", Voice.CONTACT_COUNT);
            for (CloneEntity mate : level().getEntitiesOfClass(CloneEntity.class, getBoundingBox().inflate(24))) {
                if (mate != this && mate.getTarget() == null) mate.setTarget(target);
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        if (attacker instanceof CloneEntity || (attacker != null && attacker.getUUID().equals(owner))) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && random.nextInt(3) == 0) bark("hurt", Voice.HURT_COUNT);
        // перекат в сторону от огня
        if (hurt && !level().isClientSide && !isPassenger() && onGround() && rollCooldown == 0 && random.nextInt(3) == 0) {
            Vec3 side = Vec3.directionFromRotation(0, getYRot() + (random.nextBoolean() ? 90 : -90)).scale(0.7);
            setDeltaMovement(side.x, 0.25, side.z);
            level().broadcastEntityEvent(this, ROLL);
            rollCooldown = 80;
        }
        return hurt;
    }

    // ---------- приказы ----------

    public boolean takesOrdersFrom(Player player) { return owner == null || owner.equals(player.getUUID()); }

    public void command(Player player, Order newOrder) {
        owner = player.getUUID();
        order = newOrder;
        followedIntoVehicle = false;
        post = blockPosition();
        if (newOrder == Order.HOLD || newOrder == Order.FREE) stopRiding();
        getNavigation().stop();
        level().broadcastEntityEvent(this, SALUTE);
        bark("ack", Voice.ACK_COUNT);
    }

    public void dismount(Player player) {
        command(player, Order.HOLD);
    }

    private Player commander() { return owner == null ? null : level().getPlayerByUUID(owner); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof WeaponItem gun && takesOrdersFrom(player)) {
            if (!level().isClientSide) {
                arm(gun.weapon);
                bark("ack", Voice.ACK_COUNT);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (held.is(SWVehicles.BACTA.get()) && (getHealth() < getMaxHealth() || plating() < MAX_PLATING)) {
            if (!level().isClientSide) {
                heal(20);
                entityData.set(PLATING, MAX_PLATING);
                held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                bark("heal", Voice.HEAL_COUNT);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || !takesOrdersFrom(player)) {
            return super.mobInteract(player, hand);
        }
        if (!level().isClientSide) {
            if (player.isSecondaryUseActive()) {
                // Shift + ПКМ пустой рукой: убрать бойца обратно в инвентарь
                ItemStack egg = new ItemStack(SWVehicles.CLONE_EGGS.get(clone).get());
                if (!player.getInventory().add(egg)) spawnAtLocation(egg);
                discard();
            } else {
                command(player, order == Order.FOLLOW ? Order.HOLD : Order.FOLLOW);
                player.displayClientMessage(Component.translatable("order.swvehicles." + order.name().toLowerCase(java.util.Locale.ROOT)), true);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) return;
        if (rollCooldown > 0) rollCooldown--;
        if (cooldown > 0) cooldown--;
        if (reload > 0 && --reload == 0) ammo = weapon().magazine;
        if (getTarget() == null && weapon() != primary) draw(primary);
        if (getTarget() != null && !getTarget().isAlive()) {
            setTarget(null);
            bark("kill", Voice.KILL_COUNT);
        }
        chatter();
        if (getTarget() == null) {
            entityData.set(AIMING, false);
            entityData.set(KNEEL, false);
            if (tickCount % 40 == 0) heal(2);
        }
        if (tickCount % 10 == 0) vehicleLogic();
    }

    private static boolean hasRoom(VehicleEntity v) {
        return !v.isDestroyed() && v.getPassengers().size() < v.kind.seats.length;
    }

    /** Посадка: по приказу - в ближайшую машину, при следовании - в ту, где командир. */
    private void vehicleLogic() {
        Player boss = commander();
        if (isPassenger()) {
            if (order == Order.FOLLOW && followedIntoVehicle && boss != null && boss.getVehicle() != getVehicle()) stopRiding();
            return;
        }
        VehicleEntity wanted = null;
        if (order == Order.FOLLOW && boss != null && boss.getVehicle() instanceof VehicleEntity v && hasRoom(v)) {
            wanted = v;
        } else if (order == Order.BOARD) {
            wanted = level().getEntitiesOfClass(VehicleEntity.class, getBoundingBox().inflate(32), v -> hasRoom(v))
                    .stream().min(Comparator.comparingDouble((VehicleEntity v) -> distanceToSqr(v))).orElse(null);
        }
        if (wanted == null || distanceTo(wanted) > 32) return;
        if (distanceTo(wanted) < wanted.getBbWidth() / 2 + 2.5) {
            followedIntoVehicle = order == Order.FOLLOW;
            getNavigation().stop();
            startRiding(wanted);
        } else {
            getNavigation().moveTo(wanted, 1.3);
        }
    }

    /** Следование за командиром и удержание позиции. */
    private class OrderGoal extends Goal {
        OrderGoal() { setFlags(EnumSet.of(Flag.MOVE)); }

        private Vec3 destination() {
            if (isPassenger() || getTarget() != null) return null;
            Player boss = commander();
            if (order == Order.FOLLOW && boss != null && !(boss.getVehicle() instanceof VehicleEntity)) {
                // каждый держит своё место в строю
                double angle = (clone.ordinal() - 1.5) * 0.7;
                Vec3 back = Vec3.directionFromRotation(0, boss.getYRot()).scale(-3).yRot((float) angle);
                Vec3 spot = boss.position().add(back);
                return position().distanceTo(spot) > 3 ? spot : null;
            }
            if (order == Order.HOLD && post != null && !post.closerToCenterThan(position(), 3)) return Vec3.atBottomCenterOf(post);
            return null;
        }

        @Override public boolean canUse() { return destination() != null; }

        @Override
        public void tick() {
            Vec3 d = destination();
            if (d == null) return;
            Player boss = commander();
            if (order == Order.FOLLOW && boss != null && boss.onGround() && distanceTo(boss) > 40) {
                teleportTo(boss.getX(), boss.getY(), boss.getZ());
            } else if (tickCount % 5 == 0 || getNavigation().isDone()) {
                getNavigation().moveTo(d.x, d.y, d.z, wounded() ? 0.8 : distanceToSqr(d) > 64 ? 1.35 : 1.0);
            }
        }

        @Override public void stop() { getNavigation().stop(); }
    }

    // ---------- бой ----------

    private class BlasterGoal extends Goal {
        BlasterGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() { return getTarget() != null && getTarget().isAlive(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null) return;
            boolean sight = getSensing().hasLineOfSight(target);
            double distance = distanceTo(target);
            chooseWeapon(distance);
            getLookControl().setLookAt(target, 30, 30);
            entityData.set(AIMING, sight || isPassenger());
            entityData.set(KNEEL, order == Order.HOLD && !isPassenger() && sight && getNavigation().isDone());
            if (!isPassenger()) {
                setYRot(yHeadRot);
                setYBodyRot(yHeadRot);
                if (order == Order.HOLD) {
                    getNavigation().stop();
                } else if (!sight || distance > weapon().range * 0.65) {
                    if (tickCount % 10 == 0) getNavigation().moveTo(target, wounded() ? 0.8 : 1.2);
                } else {
                    getNavigation().stop();
                    // держим дистанцию: отходим от близких, иначе смещаемся в сторону
                    if (distance < 7) getMoveControl().strafe(-0.6f, 0);
                    else getMoveControl().strafe(0, (tickCount / 40 + clone.ordinal()) % 2 == 0 ? 0.35f : -0.35f);
                }
            }
            if (sight && distance < weapon().range && reload == 0 && cooldown == 0) shoot(target);
        }

        @Override
        public void stop() {
            entityData.set(AIMING, false);
            entityData.set(KNEEL, false);
            getNavigation().stop();
        }
    }

    private void shoot(LivingEntity target) {
        ServerLevel server = (ServerLevel) level();
        Weapon weapon = weapon();
        Vec3 eye = getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter().subtract(eye).normalize();
        Vec3 from = eye.add(aim.scale(0.8)).add(0, -0.25, 0);
        Vec3 dir = target.getBoundingBox().getCenter().subtract(from).normalize()
                .add(random.nextGaussian() * weapon.spread, random.nextGaussian() * weapon.spread, random.nextGaussian() * weapon.spread).normalize();
        Vec3 to = from.add(dir.scale(weapon.range + 8));
        HitResult block = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level(), this, from, to, new AABB(from, to).inflate(1),
                e -> e instanceof LivingEntity && e.isPickable() && !friendly(e));
        if (hit != null) {
            to = hit.getLocation();
            hit.getEntity().hurt(damageSources().mobAttack(this), weapon.damage);
        }
        var dust = new DustParticleOptions(new Vector3f(0.2f, 0.55f, 1f), 0.8f);
        double length = from.distanceTo(to);
        for (double d = 0; d < length; d += 0.8) {
            Vec3 p = from.lerp(to, d / length);
            server.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        server.playSound(null, getX(), getY() + 1.4, getZ(), SWVehicles.GUN_SOUNDS.get(weapon).get(), SoundSource.NEUTRAL,
                1.5f, 0.95f + random.nextFloat() * 0.1f);
        server.broadcastEntityEvent(this, FIRE);
        cooldown = weapon.delay + (--ammo % 5 == 0 ? 10 : 0); // очереди по пять выстрелов
        if (ammo <= 0) {
            reload = 32;
            server.broadcastEntityEvent(this, RELOAD);
            bark("reload", Voice.RELOAD_COUNT);
        }
    }

    @Override
    public void handleEntityEvent(byte id) {
        switch (id) {
            case FIRE -> {
                fireSince = tickCount;
                shots++;
            }
            case RELOAD -> reloadSince = tickCount;
            case SALUTE -> saluteSince = tickCount;
            case SIGNAL -> signalSince = tickCount;
            case ROLL -> rollSince = tickCount;
            default -> super.handleEntityEvent(id);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("Order", order.name());
        tag.putFloat("Plating", plating());
        tag.putString("Weapon", primary.name());
        if (post != null) tag.putLong("Post", post.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
        for (Order o : Order.values()) if (o.name().equals(tag.getString("Order"))) order = o;
        if (tag.contains("Plating")) entityData.set(PLATING, tag.getFloat("Plating"));
        for (Weapon w : Weapon.values()) if (w.name().equals(tag.getString("Weapon"))) arm(w);
        if (tag.contains("Post")) post = BlockPos.of(tag.getLong("Post"));
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }
}
