package com.velorise.staves.element;

import com.velorise.staves.client.ClientAuraTracker;
import com.velorise.staves.config.StavesConfig;
import com.velorise.staves.item.ArcaneStaffItem;
import com.velorise.staves.network.ModNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages Cryo Archon Tsaritsa's weapon mechanics (Tsaritsa's Bow & Spear),
 * including Stellar Reactions (Stellar-Conduct & Polestar Field, Stellar Swirl Lv.2),
 * Bow NA & 3-stage CA (Frostbite Arrow + 3 converging Cryo arrows on hit),
 * Tap E (4-sided Azure Star Crown overhead firing Cryo Star projectiles off-field + +16% CRIT DMG),
 * Hold E (Spear Stance transformation for 12.0s with Cryo melee infusion + +48% CRIT DMG),
 * and Dual Elemental Burst [R] (Support Burst with Starry Snow Dome & Unsealing Burst vs
 * DPS Burst with Trident-Throw Colossal Ice Spear, 10s Staff Seal & 3x Stellar Punishment).
 */
public final class TsaritsaManager {

    public static final int AZURE_CROWN_DURATION_TICKS = 400; // 20.0s
    public static final int AZURE_CROWN_FIRE_INTERVAL_TICKS = 42; // 2.1s (exact video cadence)
    public static final int SPEAR_STANCE_DURATION_TICKS = 240; // 12.0s
    public static final int HOLD_E_CHARGE_TICKS = 16; // 0.8s hold to transform into Spear Stance
    public static final int BOW_FULL_CHARGE_TICKS = 18; // 3 stages: 0..5 (_0), 6..17 (_1), 18+ (_2)

    public static final int BURST_IFRAME_TICKS = 40; // 2.0s (40t) Burst cast I-frame & root
    public static final int BURST_COOLDOWN_TICKS = 300; // 15.0s CD
    public static final int SUPPORT_BURST_DURATION_TICKS = 240; // 12.0s
    public static final int DPS_BURST_SEAL_TICKS = 200; // 10.0s
    public static final int POLESTAR_FIELD_DURATION_TICKS = 200; // 10.0s
    public static final double POLESTAR_FIELD_RADIUS = 6.0D;

    public static final class TsaritsaPlayerState {
        public long azureCrownUntilTick = 0L;
        public long nextCrownStarTick = 0L;
        public long spearStanceUntilTick = 0L;
        public int spearComboStep = 0;
        public long lastSpearSlashTick = 0L;
        public long lastBowNaTick = -100L;

        public long burstIframeUntilTick = 0L;
        public long burstCooldownUntilTick = 0L;

        // Support Burst & Seal state
        public long supportBurstUntilTick = 0L;
        public Vec3 supportDomeCenter = Vec3.ZERO;
        public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> supportDomeDimension = net.minecraft.world.level.Level.OVERWORLD;
        public long supportSealUntilTick = 0L;
        public boolean supportUnsealReady = false;
        public boolean wasHoldingTsaritsaLastTick = false;

        // DPS Burst & Stellar Punishment state
        public long dpsSealUntilTick = 0L;
        public Vec3 dpsIceFieldCenter = Vec3.ZERO;
        public int punishmentCharges = 0;
        public long lastPunishmentTick = 0L;

        public boolean netherite = false;
        public int lastSyncedMask = -1;
    }

    public static final class PolestarFieldState {
        public final UUID ownerId;
        public final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
        public Vec3 center;
        public long expireTick;
        public int stacks; // 1..4 Polestar stacks (+10% Crit Rate & +14% Base DMG per stack)
        public long lastTriggerTick = -100L;
        public boolean netheriteOwner;

        public PolestarFieldState(UUID ownerId, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension, Vec3 center, long expireTick, boolean netheriteOwner) {
            this.ownerId = ownerId;
            this.dimension = dimension;
            this.center = center;
            this.expireTick = expireTick;
            this.stacks = 1;
            this.netheriteOwner = netheriteOwner;
        }
    }

    private static final Map<UUID, TsaritsaPlayerState> PLAYER_STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, PolestarFieldState> POLESTAR_FIELDS = new ConcurrentHashMap<>();

    private record PendingArrowStrike(
            long triggerTick,
            UUID playerId,
            UUID targetId,
            Vec3 origin,
            Vec3 impactPos,
            float damage,
            boolean isNetherite
    ) {}

    private static final List<PendingArrowStrike> PENDING_ARROWS = new java.util.concurrent.CopyOnWriteArrayList<>();

    private TsaritsaManager() {}

    public static TsaritsaPlayerState getOrCreateState(Player player) {
        return PLAYER_STATES.computeIfAbsent(player.getUUID(), k -> new TsaritsaPlayerState());
    }

    public static boolean isHoldingTsaritsaWeapon(Player player) {
        if (player == null) return false;
        return isTsaritsaItem(player.getMainHandItem());
    }

    public static InteractionHand getActiveTsaritsaHand(Player player) {
        return InteractionHand.MAIN_HAND;
    }

    public static boolean isTsaritsaItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ArcaneStaffItem.Kind eff = ArcaneStaffItem.getEffectiveKind(stack);
        return eff == ArcaneStaffItem.Kind.TSARITSA_BOW || eff == ArcaneStaffItem.Kind.TSARITSA_SPEAR;
    }

    public static boolean isHoldingNetheriteTsaritsa(Player player) {
        if (player == null) return false;
        ItemStack main = player.getMainHandItem();
        if (isTsaritsaItem(main)) {
            return ArcaneStaffItem.getEffectiveNetherite(main);
        }
        return false;
    }

    /**
     * Checks whether the player has Tsaritsa's weapon in their active staff loadout (up to 4 staves).
     */
    public static boolean hasTsaritsaInParty(Player player) {
        if (player == null) return false;
        if (ElementalResonanceManager.isOverloaded(player)) return false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof ArcaneStaffItem staff) {
                if (staff.getKind() == ArcaneStaffItem.Kind.TSARITSA_BOW
                        || staff.getKind() == ArcaneStaffItem.Kind.TSARITSA_SPEAR
                        || staff.getKind() == ArcaneStaffItem.Kind.OMNI) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean hasNetheriteTsaritsaInParty(Player player) {
        if (player == null) return false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof ArcaneStaffItem staff && ArcaneStaffItem.getEffectiveNetherite(stack)) {
                if (staff.getKind() == ArcaneStaffItem.Kind.TSARITSA_BOW
                        || staff.getKind() == ArcaneStaffItem.Kind.TSARITSA_SPEAR
                        || staff.getKind() == ArcaneStaffItem.Kind.OMNI) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isSpearStanceActive(Player player) {
        if (player == null) return false;
        ItemStack main = player.getMainHandItem();
        if (ArcaneStaffItem.getEffectiveKind(main) == ArcaneStaffItem.Kind.TSARITSA_SPEAR) {
            return true;
        }
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        return state != null && player.level().getGameTime() < state.spearStanceUntilTick;
    }

    public static boolean isAzureCrownActive(Player player) {
        if (player == null) return false;
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        return state != null && player.level().getGameTime() < state.azureCrownUntilTick;
    }

    public static boolean isTsaritsaIframeActive(Player player) {
        if (player == null) return false;
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        return state != null && player.level().getGameTime() < state.burstIframeUntilTick;
    }

    public static boolean isOtherStavesSealed(Player player) {
        if (player == null) return false;
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        return state != null && player.level().getGameTime() < state.dpsSealUntilTick;
    }

    /**
     * Returns +1 EM level for non-Cryo staves when Netherite Tsaritsa's Azure Star Crown is active (or preserved during Seal).
     */
    public static int getBonusEmLevels(Player player, Element attackElement) {
        if (player == null) return 0;
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        if (state == null || !state.netherite) return 0;
        long now = player.level().getGameTime();
        boolean activeOrSealed = now < state.azureCrownUntilTick || now < state.supportSealUntilTick;
        if (!activeOrSealed) return 0;
        if (attackElement != null && attackElement != Element.CRYO) {
            return 1;
        }
        return 0;
    }

    /**
     * Computes Tsaritsa's CRIT Rate, CRIT DMG, and Base DMG multiplier for an outgoing elemental/staff hit.
     */
    public static float applyStellarAndCrownMultipliers(Player attacker, LivingEntity target, Element element, float baseDamage) {
        if (attacker == null || baseDamage <= 0.0F) return baseDamage;
        long now = attacker.level().getGameTime();
        TsaritsaPlayerState state = PLAYER_STATES.get(attacker.getUUID());

        float damageMultiplier = 1.0F;
        float critRate = 0.05F; // 5% base crit chance
        float critDmgBonus = 0.50F; // +50% base crit damage

        // Check Polestar Field stacks at target position
        if (target != null) {
            PolestarFieldState field = getActivePolestarFieldAt(target.level(), target.position());
            if (field != null) {
                int stacks = Math.max(1, Math.min(4, field.stacks));
                critRate += stacks * 0.10F; // +10% Crit Rate per stack (up to +40%)
                damageMultiplier += stacks * 0.14F; // +14% Base DMG per stack (up to +56%)
                if (element == Element.CRYO || element == Element.ELECTRO) {
                    if (field.stacks < 4) {
                        field.stacks++;
                    }
                }
            }
        }

        if (state != null) {
            boolean holdingTsaritsa = isHoldingTsaritsaWeapon(attacker);
            boolean spearActive = now < state.spearStanceUntilTick
                    || ArcaneStaffItem.getEffectiveKind(attacker.getMainHandItem()) == ArcaneStaffItem.Kind.TSARITSA_SPEAR;
            boolean crownActive = now < state.azureCrownUntilTick;
            boolean sealPreserved = state.netherite && now < state.supportSealUntilTick;

            if (spearActive && holdingTsaritsa) {
                // Glorious Blessing (On-field Spear DPS): +48% CRIT DMG for herself
                critRate += 0.25F;
                critDmgBonus += 0.48F;
            } else if ((crownActive || sealPreserved) && !holdingTsaritsa) {
                // Benevolent Blessing (Off-field Sub-DPS): +16% CRIT DMG for other staves
                critRate += 0.15F;
                critDmgBonus += 0.16F;
            }

            // Netherite C1: +15% DMG to Cryo staves while Crown or Seal is active
            if (state.netherite && (crownActive || sealPreserved || spearActive) && element == Element.CRYO) {
                damageMultiplier += 0.15F;
            }
        }

        float result = baseDamage * damageMultiplier;
        if (ThreadLocalRandom.current().nextFloat() < Math.min(0.95F, critRate)) {
            result *= (1.0F + critDmgBonus);
            if (target != null && target.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.65D, target.getZ(),
                        6, 0.25D, 0.25D, 0.25D, 0.08D);
            }
        }
        return result;
    }

    /**
     * Returns the Stellar Reaction damage multiplier (+45% or +50% during Support Burst).
     */
    public static float getStellarReactionMultiplier(Player attacker) {
        if (attacker == null) return 1.0F;
        TsaritsaPlayerState state = PLAYER_STATES.get(attacker.getUUID());
        if (state == null) return 1.0F;
        long now = attacker.level().getGameTime();
        if (now < state.supportBurstUntilTick) {
            return state.netherite ? 1.50F : 1.45F;
        }
        return 1.0F;
    }

    /**
     * Returns Physical Resistance shred multiplier (1.40x physical damage inside Polestar Field).
     */
    public static float getPolestarPhysicalMultiplier(LivingEntity target) {
        if (target == null) return 1.0F;
        PolestarFieldState field = getActivePolestarFieldAt(target.level(), target.position());
        return field != null ? 1.40F : 1.0F;
    }

    public static PolestarFieldState getActivePolestarFieldAt(net.minecraft.world.level.Level level, Vec3 pos) {
        if (level == null || pos == null || POLESTAR_FIELDS.isEmpty()) return null;
        long now = level.getGameTime();
        for (PolestarFieldState field : POLESTAR_FIELDS.values()) {
            if (field.dimension.equals(level.dimension()) && now < field.expireTick) {
                if (field.center.distanceToSqr(pos) <= (POLESTAR_FIELD_RADIUS * POLESTAR_FIELD_RADIUS)) {
                    return field;
                }
            }
        }
        return null;
    }

    /**
     * Triggered when Stellar-Conduct (Cryo + Electro) occurs with Tsaritsa in the party.
     */
    public static void onStellarConductTriggered(ServerLevel level, LivingEntity target, Player attacker, float reactionDamage) {
        Vec3 center = target.position();
        long now = level.getGameTime();
        UUID ownerId = attacker != null ? attacker.getUUID() : target.getUUID();
        boolean netherite = attacker != null && hasNetheriteTsaritsaInParty(attacker);

        PolestarFieldState field = POLESTAR_FIELDS.get(ownerId);
        boolean createdNew = false;
        if (field != null && field.dimension.equals(level.dimension()) && now < field.expireTick) {
            if (now - field.lastTriggerTick < 10L) {
                return; // Prevent multi-mob AoE hit from spawning/stacking multiple fields in the same attack
            }
            field.expireTick = now + POLESTAR_FIELD_DURATION_TICKS;
            field.stacks = Math.min(4, field.stacks + 1);
            field.lastTriggerTick = now;
        } else {
            field = new PolestarFieldState(ownerId, level.dimension(), center, now + POLESTAR_FIELD_DURATION_TICKS, netherite);
            field.lastTriggerTick = now;
            POLESTAR_FIELDS.put(ownerId, field);
            createdNew = true;
        }

        // Visual Polestar Field ring only when newly created (max 1 active field per owner)
        if (createdNew) {
            ModNetwork.sendTsaritsaPolarField(level, field.center, POLESTAR_FIELD_RADIUS, 40, 3);
        }
        level.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y + 0.5D, center.z, 24, 2.2D, 0.4D, 2.2D, 0.04D);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y + 0.8D, center.z, 14, 1.8D, 0.4D, 1.8D, 0.03D);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 1.35F);

        if (attacker != null) {
            onStellarReactionShortenSeal(attacker);
        }
    }

    /**
     * Triggered when Stellar Swirl (Cryo + Anemo) occurs with Tsaritsa in the party.
     */
    public static void onStellarSwirlTriggered(ServerLevel level, LivingEntity primaryTarget, Player attacker, float swirlDamage) {
        Vec3 center = primaryTarget.position().add(0.0D, primaryTarget.getBbHeight() * 0.5D, 0.0D);
        ModNetwork.sendVortexSphere(level, center, 2.2D, 18, 0xFF66E6FF);
        level.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y, center.z, 8, 1.0D, 0.4D, 1.0D, 0.03D);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 4, 0.8D, 0.3D, 0.8D, 0.02D);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BREEZE_IDLE_AIR, SoundSource.PLAYERS, 1.0F, 1.25F);

        // Lv.2 Stellar Vortex: gently pull nearby enemies inward & spread Stellar Cryo aura
        AABB box = new AABB(center.x - 6.0D, center.y - 3.0D, center.z - 6.0D,
                center.x + 6.0D, center.y + 3.0D, center.z + 6.0D);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && isValidCombatTarget(attacker, e));
        for (LivingEntity e : targets) {
            Vec3 pull = center.subtract(e.position());
            double dist = Math.max(0.5D, pull.length());
            Vec3 pullVel = pull.normalize().scale(Math.min(0.42D, 1.2D / dist));
            e.setDeltaMovement(e.getDeltaMovement().scale(0.4D).add(pullVel.x, 0.08D, pullVel.z));
            e.hurtMarked = true;
            if (e != primaryTarget) {
                ElementalGaugeManager.applyElement(e, Element.CRYO, attacker, swirlDamage * 0.65F, 1.0F);
            }
        }

        if (attacker != null) {
            onStellarReactionShortenSeal(attacker);
        }
    }

    private static void onStellarReactionShortenSeal(Player player) {
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        if (state == null) return;
        long now = player.level().getGameTime();
        if (now < state.supportSealUntilTick) {
            state.supportSealUntilTick = Math.max(now, state.supportSealUntilTick - 40L); // Shorten Seal by 2.0s
            state.supportUnsealReady = true;
        }
    }

    /**
     * Left-Click Normal Attack:
     * - In Spear Stance: 3-hit melee Cryo spear combo with starlight-blue slash trails.
     * - In Bow Stance: quick stellar Cryo arrow shot.
     */
    public static void performNormalAttack(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return;
        cancelIdle(player);
        if (ElementalResonanceManager.checkAndNotifyOverloaded(player) || ElementalResonanceManager.isOnSwapCooldown(player)) return;
        if (!isHoldingTsaritsaWeapon(player)) return;

        // If another staff is clicked during DPS Seal, trigger Stellar Punishment
        TsaritsaPlayerState state = getOrCreateState(player);
        state.netherite = isHoldingNetheriteTsaritsa(player);
        long now = level.getGameTime();

        if (isSpearStanceActive(player)) {
            performSpearNormalAttack(player, level, state, now);
        } else {
            performBowNormalAttack(player, level, state, now);
        }
    }

    private static void performBowNormalAttack(ServerPlayer player, ServerLevel level, TsaritsaPlayerState state, long now) {
        if (now >= state.lastBowNaTick && now - state.lastBowNaTick < 10L) return;
        state.lastBowNaTick = now;

        float baseDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW) * 0.60F;
        if (state.netherite) baseDmg *= 1.15F;

        ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_BOW_NA);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9F, 1.25F);

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        double range = StavesConfig.getRange(ArcaneStaffItem.Kind.TSARITSA_BOW);

        Entity hitTarget = raycastCombatEntity(level, player, eye, look, range);
        Vec3 endPos = hitTarget != null
                ? hitTarget.position().add(0.0D, hitTarget.getBbHeight() * 0.55D, 0.0D)
                : eye.add(look.scale(range));

        // Dedicated 3D Cryo Arrow projectile & frost particles
        ModNetwork.sendCryoArrow(level, eye.add(look.scale(0.6D)), endPos, 8, 1);
        int steps = Math.max(4, (int) (eye.distanceTo(endPos) * 2.0D));
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            Vec3 p = eye.lerp(endPos, t);
            level.sendParticles(ParticleTypes.SNOWFLAKE, p.x, p.y, p.z, 1, 0.03D, 0.03D, 0.03D, 0.0D);
        }

        if (hitTarget instanceof LivingEntity living) {
            float finalDmg = applyStellarAndCrownMultipliers(player, living, Element.CRYO, baseDmg);
            living.invulnerableTime = 0;
            ElementalGaugeManager.applyElement(living, Element.CRYO, player, finalDmg, 1.0F);
            RaidenManager.tryTriggerRaidenEye(living, player);
        } else if (hitTarget instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal) {
            crystal.hurt(level.damageSources().playerAttack(player), baseDmg);
        }
        checkEndCrystalsNear(level, endPos, 1.8D, player);
    }

    private static void performSpearNormalAttack(ServerPlayer player, ServerLevel level, TsaritsaPlayerState state, long now) {
        if (now >= state.lastSpearSlashTick && now - state.lastSpearSlashTick < 7L) return;
        if (now < state.lastSpearSlashTick || now - state.lastSpearSlashTick > 30L) {
            state.spearComboStep = 0;
        }
        int step = state.spearComboStep;
        state.spearComboStep = (state.spearComboStep + 1) % 5;
        state.lastSpearSlashTick = now;

        int anim = switch (step) {
            case 0 -> ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_1;
            case 1 -> ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_2;
            case 2 -> ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_3;
            case 3 -> ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_4;
            default -> ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_5;
        };
        ModNetwork.sendStaffAnimation(player, anim);

        float stepMult = switch (step) {
            case 0 -> 1.10F;
            case 1 -> 1.15F;
            case 2 -> 1.25F; // Imperial Piercing Thrust
            case 3 -> 0.72F; // 2-hit Glacial Cross Flurry (2 x 0.72 = 1.44x)
            default -> 1.60F; // Sovereign's Glacial Finisher
        };
        float baseDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW) * stepMult;
        if (state.netherite) baseDmg *= 1.15F;

        boolean isLeftArm = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 rawFwd = new Vec3(look.x, 0.0D, look.z);
        final Vec3 fwd = rawFwd.lengthSqr() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : rawFwd.normalize();
        Vec3 rawRight = new Vec3(-fwd.z, 0.0D, fwd.x).normalize();
        final Vec3 right = isLeftArm ? rawRight.scale(-1.0D) : rawRight;
        final Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);

        final Vec3 center = eye.add(look.scale(2.1D));
        final double span = state.netherite ? 1.65D : 1.40D;
        final float finalBaseDmg = baseDmg;
        final double hitRadius = state.netherite ? 1.55D : 1.35D;

        // N3 (step == 2): Imperial Piercing Thrust — crisp forward dash + long glacial lance stab
        if (step == 2) {
            double lungeDist = 0.42D;
            AABB nextBox = player.getDimensions(player.getPose()).makeBoundingBox(player.position().add(fwd.scale(lungeDist)));
            if (level.noCollision(player, nextBox)) {
                player.setDeltaMovement(fwd.x * lungeDist, Math.max(player.getDeltaMovement().y * 0.25D, 0.01D), fwd.z * lungeDist);
                player.hurtMarked = true;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.9F, 1.55F);
            Vec3 thrustStart = eye.add(fwd.scale(0.6D)).add(up.scale(-0.22D));
            Vec3 thrustEnd = eye.add(look.scale(state.netherite ? 4.4D : 3.6D)).add(up.scale(-0.18D));
            Vec3 thrustMid = thrustStart.lerp(thrustEnd, 0.5D);
            ArchonUltiManager.scheduleBurstAction(player, 2, () -> {
                if (!player.isAlive()) return;
                ModNetwork.sendCryoArrow(level, thrustStart, thrustEnd, 10, 13);
                Vec3 spikeGround = new Vec3(thrustEnd.x, player.getY(), thrustEnd.z);
                ModNetwork.sendCryoArrow(level, spikeGround, spikeGround.add(0.0D, state.netherite ? 2.9D : 2.4D, 0.0D), 14, 16);
                ModNetwork.sendElectricArc(level, thrustStart, thrustEnd, 9, 0xFF88EEFF);
                com.velorise.staves.event.ArcaneStaffEvents.freezeWaterNear(level, new Vec3(thrustEnd.x, player.getY(), thrustEnd.z), state.netherite ? 2 : 1);
                level.sendParticles(ParticleTypes.SNOWFLAKE, thrustEnd.x, thrustEnd.y, thrustEnd.z, 12, 0.22D, 0.18D, 0.22D, 0.04D);
                level.playSound(null, thrustEnd.x, thrustEnd.y, thrustEnd.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.55F, 1.75F);
                AABB box = new AABB(thrustStart, thrustEnd).inflate(hitRadius * 0.95D);
                for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e != player && e.isAlive() && isValidCombatTarget(player, e)
                                && isTargetAlongSlashArc(e.getBoundingBox(), thrustStart, thrustMid, thrustEnd, hitRadius * 0.95D))) {
                    float finalDmg = applyStellarAndCrownMultipliers(player, target, Element.CRYO, finalBaseDmg);
                    target.invulnerableTime = 0;
                    ElementalGaugeManager.applyElement(target, Element.CRYO, player, finalDmg, 1.2F);
                    Vec3 push = fwd.scale(0.32D).add(0.0D, 0.08D, 0.0D);
                    target.setDeltaMovement(target.getDeltaMovement().add(push));
                    target.hurtMarked = true;
                }
                for (net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal : level.getEntitiesOfClass(
                        net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, box)) {
                    if (isTargetAlongSlashArc(crystal.getBoundingBox(), thrustStart, thrustMid, thrustEnd, hitRadius)) {
                        crystal.hurt(level.damageSources().playerAttack(player), finalBaseDmg);
                    }
                }
            });
            return;
        }

        // N4 (step == 3): 2-Hit Glacial Cross Flurry (rapid X-slash bypassing i-frames, like Raiden N4)
        if (step == 3) {
            Vec3 chestOrigin = player.position().add(0.0D, 1.18D, 0.0D);
            ModNetwork.sendCryoArrow(level, chestOrigin, chestOrigin.add(fwd.scale(state.netherite ? 3.15D : 2.75D)), 12, 14);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.85F, 1.45F);
            for (int hitIdx = 0; hitIdx < 2; hitIdx++) {
                final int hIdx = hitIdx;
                ArchonUltiManager.scheduleBurstAction(player, hitIdx == 0 ? 1 : 4, () -> {
                    if (!player.isAlive()) return;
                    Vec3 s = (hIdx == 0)
                            ? center.add(right.scale(-span * 0.95D)).add(up.scale(span * 0.65D))
                            : center.add(right.scale(span * 0.95D)).add(up.scale(span * 0.65D));
                    Vec3 ePos = (hIdx == 0)
                            ? center.add(right.scale(span * 0.95D)).add(up.scale(-span * 0.55D))
                            : center.add(right.scale(-span * 0.95D)).add(up.scale(-span * 0.55D));
                    Vec3 mid = s.lerp(ePos, 0.5D).add(fwd.scale(0.35D));
                    ModNetwork.sendElectricArc(level, s, ePos, 8, hIdx == 0 ? 0xFF44CCFF : 0xFF88EEFF);
                    com.velorise.staves.event.ArcaneStaffEvents.freezeWaterNear(level, new Vec3(mid.x, player.getY(), mid.z), state.netherite ? 2 : 1);
                    level.sendParticles(ParticleTypes.SNOWFLAKE, mid.x, mid.y, mid.z, 8, 0.35D, 0.25D, 0.35D, 0.03D);
                    level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.72F, hIdx == 0 ? 1.55F : 1.75F);
                    AABB box = new AABB(s, ePos).minmax(new AABB(mid, mid)).inflate(hitRadius);
                    for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                            ent -> ent != player && ent.isAlive() && isValidCombatTarget(player, ent)
                                    && isTargetAlongSlashArc(ent.getBoundingBox(), s, mid, ePos, hitRadius))) {
                        float finalDmg = applyStellarAndCrownMultipliers(player, target, Element.CRYO, finalBaseDmg);
                        target.invulnerableTime = 0;
                        ElementalGaugeManager.applyElement(target, Element.CRYO, player, finalDmg, 1.0F);
                    }
                    for (net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal : level.getEntitiesOfClass(
                            net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, box)) {
                        if (isTargetAlongSlashArc(crystal.getBoundingBox(), s, mid, ePos, hitRadius)) {
                            crystal.hurt(level.damageSources().playerAttack(player), finalBaseDmg);
                        }
                    }
                });
            }
            return;
        }

        Vec3 arcStart;
        Vec3 arcEnd;
        boolean isFinisher = (step == 4);
        int arcColor = isFinisher ? 0xFFA8F4FF : 0xFF44CCFF;
        int dur = isFinisher ? 12 : 7;

        switch (step) {
            case 0 -> {
                // NA 1: Wide Horizontal Glacial Cleave (Right -> Left, mirrored if left-handed)
                arcStart = center.add(right.scale(span * 1.15D)).add(up.scale(0.08D)).add(fwd.scale(-0.25D));
                arcEnd = center.add(right.scale(-span * 1.15D)).add(up.scale(-0.12D)).add(fwd.scale(0.35D));
            }
            case 1 -> {
                // NA 2: Reverse Diagonal Rising Crescent Slash (Lower-Left -> Upper-Right, mirrored if left-handed)
                arcStart = center.add(right.scale(-span * 0.95D)).add(up.scale(-span * 0.70D)).add(fwd.scale(-0.20D));
                arcEnd = center.add(right.scale(span * 0.95D)).add(up.scale(span * 0.75D)).add(fwd.scale(0.30D));
            }
            default -> {
                // NA 5: Sovereign's Overhead Imperial Frost Slam + 360° Frost Nova
                arcStart = center.add(up.scale(span * 1.38D)).add(fwd.scale(-0.35D));
                arcEnd = center.add(up.scale(-span * 1.08D)).add(fwd.scale(0.75D));
            }
        }
        Vec3 slashPivot = player.position().add(0.0D, isFinisher ? 1.35D : 1.15D, 0.0D);
        int slashStyle = (step == 0) ? 11 : (step == 1 ? 12 : 15);
        double slashRad = isFinisher ? (state.netherite ? 3.55D : 3.15D) : (state.netherite ? 3.15D : 2.75D);
        ModNetwork.sendCryoArrow(level, slashPivot, slashPivot.add(fwd.scale(slashRad)), isFinisher ? 13 : 9, slashStyle);

        if (isFinisher) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.85F, 1.05F);
        } else {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.85F, 1.35F + step * 0.15F);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.75F, 1.2F + step * 0.2F);
        }

        // Spear tip leads; slash arc & damage sweep sequentially across 4 segments along the arc path
        int trailDelay = isFinisher ? 3 : 1;
        final Vec3 arcMid = arcStart.lerp(arcEnd, 0.5D).add(fwd.scale(0.38D));
        final java.util.Set<UUID> hitTargets = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
        final java.util.Set<UUID> hitCrystals = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

        for (int seg = 0; seg < 4; seg++) {
            final int segIdx = seg;
            final double t0 = Math.max(0.0D, seg * 0.25D - 0.03D);
            final double t1 = Math.min(1.0D, (seg + 1) * 0.25D);
            final Vec3 segStart = evalQuadBezier(arcStart, arcMid, arcEnd, t0);
            final Vec3 segEnd = evalQuadBezier(arcStart, arcMid, arcEnd, t1);
            final Vec3 segMid = evalQuadBezier(arcStart, arcMid, arcEnd, (t0 + t1) * 0.5D);

            ArchonUltiManager.scheduleBurstAction(player, trailDelay + segIdx, () -> {
                if (!player.isAlive()) return;
                ModNetwork.sendElectricArc(level, segStart, segEnd, Math.max(4, dur - segIdx), arcColor);
                com.velorise.staves.event.ArcaneStaffEvents.freezeWaterNear(level, new Vec3(segMid.x, player.getY(), segMid.z), state.netherite ? 2 : 1);
                level.sendParticles(ParticleTypes.SNOWFLAKE, segStart.x, segStart.y, segStart.z, 2, 0.06D, 0.06D, 0.06D, 0.008D);
                level.sendParticles(ParticleTypes.SNOWFLAKE, segEnd.x, segEnd.y, segEnd.z, 2, 0.06D, 0.06D, 0.06D, 0.008D);

                if (isFinisher && segIdx == 3) {
                    // Dramatic ground Cryo ice-spike pillar eruption + horizontal frost shockwave on finisher landing
                    Vec3 slamGround = new Vec3(arcEnd.x, player.getY(), arcEnd.z);
                    ModNetwork.sendCryoArrow(level, slamGround, slamGround.add(0.0D, state.netherite ? 3.9D : 3.3D, 0.0D), 18, 16);
                    Vec3 slamL = arcEnd.add(right.scale(-span * 1.45D));
                    Vec3 slamR = arcEnd.add(right.scale(span * 1.45D));
                    ModNetwork.sendElectricArc(level, slamL, slamR, 12, 0xFFA8F4FF);
                    level.sendParticles(ParticleTypes.SNOWFLAKE, arcEnd.x, arcEnd.y, arcEnd.z, 18, 0.55D, 0.15D, 0.55D, 0.06D);
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.3F);
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.9F);
                }

                AABB box = new AABB(segStart, segEnd).minmax(new AABB(segMid, segMid)).inflate(isFinisher ? hitRadius * 1.25D : hitRadius);
                List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e != player && e.isAlive() && isValidCombatTarget(player, e)
                                && !hitTargets.contains(e.getUUID())
                                && isTargetAlongSlashArc(e.getBoundingBox(), segStart, segMid, segEnd, isFinisher ? hitRadius * 1.25D : hitRadius));
                for (LivingEntity target : targets) {
                    if (!hitTargets.add(target.getUUID())) continue;
                    float finalDmg = applyStellarAndCrownMultipliers(player, target, Element.CRYO, finalBaseDmg);
                    target.invulnerableTime = 0;
                    ElementalGaugeManager.applyElement(target, Element.CRYO, player, finalDmg, isFinisher ? 1.5F : 1.0F);
                    if (isFinisher) {
                        Vec3 push = target.position().subtract(player.position()).normalize().scale(0.42D).add(0.0D, 0.16D, 0.0D);
                        target.setDeltaMovement(target.getDeltaMovement().add(push));
                        target.hurtMarked = true;
                    }
                }
                for (net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal : level.getEntitiesOfClass(
                        net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, box)) {
                    if (!hitCrystals.contains(crystal.getUUID())
                            && isTargetAlongSlashArc(crystal.getBoundingBox(), segStart, segMid, segEnd, hitRadius)
                            && hitCrystals.add(crystal.getUUID())) {
                        crystal.hurt(level.damageSources().playerAttack(player), finalBaseDmg);
                    }
                }
            });
        }
    }

    /**
     * Charged Attack (Hold Left-Click in Bow Stance, released after 3-stage bow pull):
     * Fires Frostbite Arrow (2U Cryo); on hitting a mob, spawns 3 additional Cryo arrows
     * from 3 directions around the target converging inward + Cryo snowflake AoE.
     * Locked while in Spear Stance.
     */
    public static void performChargedBowShot(ServerPlayer player, boolean fullCharge) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return;
        cancelIdle(player);
        if (ElementalResonanceManager.checkAndNotifyOverloaded(player) || ElementalResonanceManager.isOnSwapCooldown(player)) return;
        if (!isHoldingTsaritsaWeapon(player)) return;
        if (isSpearStanceActive(player)) {
            // Charged Attack is locked in Spear Stance; fallback to Spear NA
            performNormalAttack(player);
            return;
        }
        if (!fullCharge) {
            performNormalAttack(player);
            return;
        }

        TsaritsaPlayerState state = getOrCreateState(player);
        state.netherite = isHoldingNetheriteTsaritsa(player);

        ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_CA_SHOT);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.1F, 1.4F);

        float baseDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW) * 1.75F;
        if (state.netherite) baseDmg *= 1.15F;

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        double range = StavesConfig.getRange(ArcaneStaffItem.Kind.TSARITSA_BOW);

        Entity hitTarget = raycastCombatEntity(level, player, eye, look, range);
        Vec3 impactPos;
        if (hitTarget != null) {
            impactPos = hitTarget.position().add(0.0D, hitTarget.getBbHeight() * 0.55D, 0.0D);
        } else {
            BlockHitResult bhr = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            impactPos = bhr.getType() != HitResult.Type.MISS ? bhr.getLocation() : eye.add(look.scale(range));
        }

        // Primary Frostbite 3D Cryo Arrow
        ModNetwork.sendCryoArrow(level, eye.add(look.scale(0.6D)), impactPos, 12, 2);

        if (hitTarget instanceof LivingEntity living) {
            float primaryDmg = applyStellarAndCrownMultipliers(player, living, Element.CRYO, baseDmg);
            living.invulnerableTime = 0;
            ElementalGaugeManager.applyElement(living, Element.CRYO, player, primaryDmg, 2.0F);
            RaidenManager.tryTriggerRaidenEye(living, player); // 2U Cryo
        } else if (hitTarget instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal) {
            crystal.hurt(level.damageSources().playerAttack(player), baseDmg);
        } else {
            AABB splashBox = new AABB(impactPos.x - 2.8D, impactPos.y - 1.8D, impactPos.z - 2.8D,
                    impactPos.x + 2.8D, impactPos.y + 1.8D, impactPos.z + 2.8D);
            for (LivingEntity splashVictim : level.getEntitiesOfClass(LivingEntity.class, splashBox,
                    e -> e != player && e.isAlive() && isDirectProjectileTarget(player, e))) {
                float primaryDmg = applyStellarAndCrownMultipliers(player, splashVictim, Element.CRYO, baseDmg);
                splashVictim.invulnerableTime = 0;
                ElementalGaugeManager.applyElement(splashVictim, Element.CRYO, player, primaryDmg, 2.0F);
            }
        }
        checkEndCrystalsNear(level, impactPos, 3.0D, player);

        // Schedule 3 additional 3D Stellar Cryo Arrows from 3 directions (120 degrees apart)
        // in 3 distinct staggered waves (+3, +6, +9 ticks) to bypass Minecraft iframes!
        double baseAngle = player.getYRot() * (Math.PI / 180.0D);
        float arrowSubDmg = baseDmg * 0.55F;
        UUID targetUuid = hitTarget != null ? hitTarget.getUUID() : player.getUUID();
        for (int i = 0; i < 3; i++) {
            double angle = baseAngle + (i * 2.0D * Math.PI / 3.0D);
            Vec3 origin = impactPos.add(Math.cos(angle) * 4.2D, 2.4D, Math.sin(angle) * 4.2D);
            PENDING_ARROWS.add(new PendingArrowStrike(
                    level.getGameTime() + 3L + (i * 3L),
                    player.getUUID(),
                    targetUuid,
                    origin,
                    impactPos,
                    arrowSubDmg,
                    state.netherite
            ));
        }

        // Initial visual burst at impact
        level.sendParticles(ParticleTypes.SNOWFLAKE, impactPos.x, impactPos.y, impactPos.z, 24, 1.2D, 0.6D, 1.2D, 0.05D);
        level.sendParticles(ParticleTypes.FIREWORK, impactPos.x, impactPos.y, impactPos.z, 12, 0.8D, 0.4D, 0.8D, 0.04D);
        level.playSound(null, impactPos.x, impactPos.y, impactPos.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 1.45F);
    }

    /**
     * Tap E (Quick Right-Click — Benevolent Blessing / Off-field Sub-DPS):
     * Summons the 4-sided Azure Star Crown floating above the player's head for 20.0s.
     * Fires Cryo Star Projectiles every 2.0s even when switched to another staff, and grants +16% CRIT DMG to other staves.
     */
    public static void performTapE(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return;
        cancelIdle(player);
        if (ElementalResonanceManager.checkAndNotifyOverloaded(player)) return;
        TsaritsaPlayerState state = getOrCreateState(player);
        state.netherite = isHoldingNetheriteTsaritsa(player);
        long now = level.getGameTime();

        // In Spear Stance (DPS mode), Tap Right-Click performs the Aerial Cryo Bow Dive-Shot (7s-10s)!
        // (Hold Right-Click still exits Spear Stance back to Bow mode.)
        if (isSpearStanceActive(player)) {
            boolean usePunishment = now < state.dpsSealUntilTick && state.punishmentCharges > 0;
            if (usePunishment) {
                state.punishmentCharges--;
            }
            performAerialSpearBowShot(player, level, state, now, usePunishment);
            return;
        }

        // Summon Azure Star Crown in Bow Stance
        state.spearStanceUntilTick = 0L;
        state.azureCrownUntilTick = now + AZURE_CROWN_DURATION_TICKS;
        state.nextCrownStarTick = now + 30L;

        ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_TAP_E);
        syncStateToClients(player, state, now);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.9F, 1.55F);
        level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 2.15D, player.getZ(),
                26, 0.5D, 0.25D, 0.5D, 0.03D);
    }

    /**
     * Hold E (Hold Right-Click — Glorious Blessing / On-field Spear DPS, 12.0s):
     * Summons the Azure Star Crown and immediately absorbs it to transform the weapon into Spear Stance (tsaritsa_spear)
     * for 12.0s, infusing Normal Attacks with Cryo and granting +48% CRIT DMG to herself.
     */
    public static void performHoldE(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return;
        cancelIdle(player);
        if (ElementalResonanceManager.checkAndNotifyOverloaded(player)) return;
        TsaritsaPlayerState state = getOrCreateState(player);
        state.netherite = isHoldingNetheriteTsaritsa(player);
        long now = level.getGameTime();

        // Spear Stance cannot be exited manually; it only returns to Bow when its duration naturally expires.
        if (isSpearStanceActive(player)) {
            performAerialSpearBowShot(player, level, state, now, false);
            return;
        }

        state.azureCrownUntilTick = 0L;
        state.spearStanceUntilTick = now + SPEAR_STANCE_DURATION_TICKS;
        freezeWaterAroundSpearPlayer(player, level, state.netherite ? 7 : 6);
        state.spearComboStep = 0;

        ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_HOLD_E);
        syncStateToClients(player, state, now);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.9F, 1.4F);
        level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 1.2D, player.getZ(),
                30, 0.8D, 0.6D, 0.8D, 0.05D);
        level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.4D, player.getZ(),
                18, 0.6D, 0.5D, 0.6D, 0.04D);
    }

    /**
     * Elemental Burst [R] (I-frame 1.6s, CD 15.0s):
     * - Variant 1 (Support Burst): When Benevolent Blessing (Crown without Spear Stance) is active.
     * - Variant 2 (DPS Burst): When Glorious Blessing (Spear Stance) is active.
     */
    public static boolean triggerTsaritsaUlti(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return false;
        cancelIdle(player);
        if (ElementalResonanceManager.checkAndNotifyOverloaded(player) || ElementalResonanceManager.isOnSwapCooldown(player)) return false;
        if (!isHoldingTsaritsaWeapon(player)) return false;

        TsaritsaPlayerState state = getOrCreateState(player);
        state.netherite = isHoldingNetheriteTsaritsa(player);
        long now = level.getGameTime();

        if (now < state.burstCooldownUntilTick) {
            ArchonUltiManager.sendMinimalistBurstCooldownAlert(player, Element.CRYO, state.burstCooldownUntilTick - now);
            return false;
        }

        long burstCdTicks = ElementalResonanceManager.hasResonance(player, ElementalResonanceManager.ResonanceType.ANEMO)
                ? Math.round(BURST_COOLDOWN_TICKS * 0.90F)
                : BURST_COOLDOWN_TICKS;
        state.burstCooldownUntilTick = now + burstCdTicks;
        state.burstIframeUntilTick = now + BURST_IFRAME_TICKS;
        player.invulnerableTime = Math.max(player.invulnerableTime, BURST_IFRAME_TICKS);
        ArchonUltiManager.applyBurstRoot(player, BURST_IFRAME_TICKS);
        InteractionHand tsHand = getActiveTsaritsaHand(player);
        ArcaneStaffItem.hurtStaffAndCheckBreak(player.getItemInHand(tsHand), 1, player, tsHand);

        boolean spearMode = isSpearStanceActive(player);
        if (!spearMode) {
            // Variant 1: Support Burst (Benevolent Blessing — Ethereal Winter Palace shown ONLY during cast + Radial Frost Wind Push)
            ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_BURST_SUPPORT);
            ModNetwork.sendTsaritsaPolarField(level, player.position(), 10.0D, 42, 1);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.25F, 1.35F);

            // Tick 18 (0.9s): Tsaritsa sweeps both arms open, pushing out a 360-degree radial Cryo frost wind gust (style 19)
            ArchonUltiManager.scheduleBurstAction(player, 18, () -> {
                if (!player.isAlive() || !(player.level() instanceof ServerLevel sl)) return;
                Vec3 windOrigin = player.position().add(0.0D, 0.25D, 0.0D);
                ModNetwork.sendCryoArrow(sl, windOrigin, windOrigin.add(0.0D, 11.5D, 0.0D), 34, 19);
                sl.playSound(null, windOrigin.x, windOrigin.y + 1.0D, windOrigin.z,
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.55F, 0.62F);
                sl.playSound(null, windOrigin.x, windOrigin.y + 1.0D, windOrigin.z,
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.45F, 1.35F);
                sl.sendParticles(ParticleTypes.SNOWFLAKE, windOrigin.x, windOrigin.y + 1.2D, windOrigin.z,
                        90, 4.8D, 1.4D, 4.8D, 0.12D);
                sl.sendParticles(ParticleTypes.END_ROD, windOrigin.x, windOrigin.y + 1.4D, windOrigin.z,
                        55, 4.2D, 1.2D, 4.2D, 0.09D);
            });

            // Tick 24 (1.2s): Activate Support Burst buffs cleanly (no persistent ground/palace model left behind after Ult)
            ArchonUltiManager.scheduleBurstAction(player, 24, () -> {
                if (!player.isAlive() || !(player.level() instanceof ServerLevel sl)) return;
                com.velorise.staves.advancement.ModAdvancements.trigger(player, com.velorise.staves.advancement.ModAdvancements.EVENT_NO_LOVE_LEFT);
                long eruptNow = sl.getGameTime();
                state.azureCrownUntilTick = Math.max(state.azureCrownUntilTick, eruptNow + SUPPORT_BURST_DURATION_TICKS);
                state.supportBurstUntilTick = eruptNow + SUPPORT_BURST_DURATION_TICKS;
                state.supportDomeCenter = player.position();
                state.supportDomeDimension = sl.dimension();
                state.supportSealUntilTick = eruptNow + 160L; // 8.0s Seal, shortened by Stellar Reactions
                state.supportUnsealReady = true;

                syncStateToClients(player, state, eruptNow);

                sl.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 2.2D, player.getZ(),
                        70, 5.2D, 2.2D, 5.2D, 0.05D);
                sl.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 2.5D, player.getZ(),
                        42, 4.6D, 2.0D, 4.6D, 0.04D);
            });
        } else {
            // Variant 2: DPS Burst (Glorious Blessing / Spear Stance)
            // Player raises hand UP to summon sky rings & colossal Cryo Ice Spire, then sweeps hand DOWN to drop it!
            ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_BURST_DPS);

            Vec3 initLook = player.getLookAngle().normalize();
            Vec3 horizLook = new Vec3(initLook.x, 0.0D, initLook.z);
            if (horizLook.lengthSqr() < 1.0E-4D) horizLook = Vec3.directionFromRotation(0.0F, player.getYRot());
            else horizLook = horizLook.normalize();
            Vec3 targetXZ = player.position().add(horizLook.scale(5.0D));
            BlockHitResult groundHit = level.clip(new ClipContext(
                    new Vec3(targetXZ.x, player.getY() + 3.0D, targetXZ.z),
                    new Vec3(targetXZ.x, player.getY() - 8.0D, targetXZ.z),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            final Vec3 spearImpact = groundHit.getType() != HitResult.Type.MISS ? groundHit.getLocation() : targetXZ;
            final Vec3 skyOrigin = spearImpact.add(0.0D, 15.0D, 0.0D);

            // Immediately spawn the Sky Formation Rings + Colossal Falling Cryo Ice Spire (style 10, 46 ticks = 2.3s)
            ModNetwork.sendCryoArrow(level, skyOrigin, spearImpact, 46, 10);
            level.playSound(null, player.getX(), player.getY() + 1.5D, player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 1.25F);
            level.sendParticles(ParticleTypes.SNOWFLAKE, skyOrigin.x, skyOrigin.y - 1.5D, skyOrigin.z,
                    28, 2.6D, 0.8D, 2.6D, 0.03D);

            // Synchronize impact shockwave, radial crystal eruptions & AoE damage with spire landing (tick 24)
            ArchonUltiManager.scheduleBurstAction(player, 24, () -> {
                if (!player.isAlive() || !(player.level() instanceof ServerLevel sl)) return;
                com.velorise.staves.advancement.ModAdvancements.trigger(player, com.velorise.staves.advancement.ModAdvancements.EVENT_NO_LOVE_LEFT);
                long eruptNow = sl.getGameTime();
                state.spearStanceUntilTick = Math.max(state.spearStanceUntilTick, eruptNow + DPS_BURST_SEAL_TICKS);
                state.dpsSealUntilTick = eruptNow + DPS_BURST_SEAL_TICKS;
                state.dpsIceFieldCenter = spearImpact;
                state.punishmentCharges = 3;
                syncStateToClients(player, state, eruptNow);

                // Apply 10.0s cooldown lock onto all other ArcaneStaffItems in inventory (hotbar switching for food/blocks stays free!)
                sealAllOtherStaves(player, DPS_BURST_SEAL_TICKS);

                ModNetwork.sendTsaritsaPolarField(sl, spearImpact, 7.5D, DPS_BURST_SEAL_TICKS, 2);

                // 6 layered radial ground Cryo ice-spike eruptions around the colossal impact crater
                for (int k = 0; k < 6; k++) {
                    double ang = k * Math.PI * 2.0D / 6.0D;
                    double rad = 3.4D + (k % 2) * 1.3D;
                    Vec3 spikePos = spearImpact.add(Math.cos(ang) * rad, 0.0D, Math.sin(ang) * rad);
                    ModNetwork.sendCryoArrow(sl, spikePos, spikePos.add(0.0D, 3.0D + (k % 2) * 0.9D, 0.0D), 22, 16);
                }

                sl.sendParticles(ParticleTypes.SNOWFLAKE, spearImpact.x, spearImpact.y + 0.6D, spearImpact.z,
                        85, 4.0D, 1.6D, 4.0D, 0.10D);
                sl.sendParticles(ParticleTypes.END_ROD, spearImpact.x, spearImpact.y + 1.2D, spearImpact.z,
                        50, 3.4D, 1.8D, 3.4D, 0.06D);
                sl.playSound(null, spearImpact.x, spearImpact.y, spearImpact.z,
                        SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 1.4F, 1.15F);
                sl.playSound(null, spearImpact.x, spearImpact.y, spearImpact.z,
                        SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.3F, 0.72F);

                float burstDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW) * (state.netherite ? 3.4F : 2.9F);
                AABB box = new AABB(spearImpact.x - 7.5D, spearImpact.y - 3.0D, spearImpact.z - 7.5D,
                        spearImpact.x + 7.5D, spearImpact.y + 4.0D, spearImpact.z + 7.5D);
                List<LivingEntity> targets = sl.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e != player && e.isAlive() && isValidCombatTarget(player, e));
                for (LivingEntity target : targets) {
                    float finalDmg = applyStellarAndCrownMultipliers(player, target, Element.CRYO, burstDmg);
                    target.invulnerableTime = 0;
                    ElementalGaugeManager.applyElement(target, Element.CRYO, player, finalDmg, 2.0F);
                }
            });
        }
        return true;
    }

    private static void sealAllOtherStaves(ServerPlayer player, int sealTicks) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.getItem() instanceof ArcaneStaffItem staff) {
                ArcaneStaffItem.Kind effKind = ArcaneStaffItem.getEffectiveKind(stack);
                if (effKind != ArcaneStaffItem.Kind.TSARITSA_BOW
                        && effKind != ArcaneStaffItem.Kind.TSARITSA_SPEAR) {
                    player.getCooldowns().addCooldown(staff, sealTicks);
                }
            }
        }
    }

    /**
     * Triggers a Stellar Punishment strike (up to 3 times during the 10.0s DPS Burst window)
     * when the player presses Right-Click or clicks with a sealed staff.
     */
    public static boolean tryTriggerStellarPunishment(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel level)) return false;
        TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
        if (state == null) return false;
        long now = level.getGameTime();
        if (now >= state.dpsSealUntilTick || state.punishmentCharges <= 0) return false;
        if (now >= state.lastPunishmentTick && now - state.lastPunishmentTick < 10L) return false;

        state.punishmentCharges--;
        performAerialSpearBowShot(player, level, state, now, true);
        return true;
    }

    /**
     * Spear-Stance Aerial Cryo Bow Dive-Shot (Tap Right-Click in Spear Stance or Stellar Punishment):
     * Leaps into the air, draws the radiant Cryo Bow downward, and fires a colossal Cryo Star-Arrow beam
     * that erupts into a vertical glacial pillar & radial crystal spike explosion!
     */
    private static void performAerialSpearBowShot(
            ServerPlayer player,
            ServerLevel level,
            TsaritsaPlayerState state,
            long now,
            boolean isStellarPunishment
    ) {
        long cd = isStellarPunishment ? 12L : 26L;
        if (!isStellarPunishment && now >= state.lastPunishmentTick && now - state.lastPunishmentTick < cd) {
            return;
        }
        state.lastPunishmentTick = now;

        ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_PUNISHMENT);
        syncStateToClients(player, state, now);

        // Crisp acrobatic upward hop + mid-air hang so Tsaritsa stays airborne right through the tick-14 release!
        if (player.onGround()) {
            Vec3 curVel = player.getDeltaMovement();
            player.setDeltaMovement(curVel.x * 0.55D, 0.52D, curVel.z * 0.55D);
            player.hurtMarked = true;
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
        }
        player.fallDistance = 0.0F;
        level.playSound(null, player.getX(), player.getY() + 1.0D, player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.05F, 1.45F);
        level.playSound(null, player.getX(), player.getY() + 1.0D, player.getZ(),
                SoundEvents.CROSSBOW_LOADING_START, SoundSource.PLAYERS, 0.9F, 1.25F);
        level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 1.1D, player.getZ(),
                24, 0.75D, 0.55D, 0.75D, 0.04D);

        // Tick 7 (350ms): Brief mid-air apex hang while drawing the radiant Cryo Bow downward
        ArchonUltiManager.scheduleBurstAction(player, 7, () -> {
            if (!player.isAlive()) return;
            Vec3 v = player.getDeltaMovement();
            if (v.y < 0.08D) {
                player.setDeltaMovement(v.x * 0.6D, 0.14D, v.z * 0.6D);
                player.hurtMarked = true;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
            }
            player.fallDistance = 0.0F;
        });

        // Tick 14 (700ms, t = 0.61): Release the 1.5x colossal downward Cryo Star-Arrow beam
        ArchonUltiManager.scheduleBurstAction(player, 14, () -> {
            if (!player.isAlive() || !(player.level() instanceof ServerLevel sl)) return;
            player.fallDistance = 0.0F;
            Vec3 eye = player.getEyePosition().add(0.0D, 1.1D, 0.0D);
            Vec3 look = player.getLookAngle().normalize();
            LivingEntity target = raycastTarget(sl, player, eye, look, 22.0D);
            final Vec3 strikePos;
            if (target != null) {
                strikePos = target.position();
            } else {
                Vec3 horizLook = new Vec3(look.x, 0.0D, look.z);
                if (horizLook.lengthSqr() < 1.0E-4D) horizLook = Vec3.directionFromRotation(0.0F, player.getYRot());
                else horizLook = horizLook.normalize();
                Vec3 aimXZ = player.position().add(horizLook.scale(6.5D));
                BlockHitResult hit = sl.clip(new ClipContext(
                        new Vec3(aimXZ.x, player.getY() + 4.0D, aimXZ.z),
                        new Vec3(aimXZ.x, player.getY() - 10.0D, aimXZ.z),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
                ));
                strikePos = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : aimXZ;
            }

            Vec3 bowOrigin = player.getEyePosition().add(look.scale(0.95D)).add(0.0D, 1.15D, 0.0D);
            // Style 17: 1.5x Blazing downward Cryo Star-Arrow Beam + vertical glacial light column (reaches ground at +3t)
            ModNetwork.sendCryoArrow(sl, bowOrigin, strikePos, 22, 17);
            sl.playSound(null, player.getX(), player.getY() + 1.5D, player.getZ(),
                    SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.2F, 1.25F);

            // Tick 17 (850ms = exact frame the downward beam hits the ground!): 1.5x Ice-Spike Eruption + AoE Damage
            ArchonUltiManager.scheduleBurstAction(player, 3, () -> {
                if (!player.isAlive() || !(player.level() instanceof ServerLevel slHit)) return;
                player.fallDistance = 0.0F;
                // Style 16: 1.5x Massive Ground Cryo Ice-Spike Pillar Eruption
                ModNetwork.sendCryoArrow(slHit, strikePos, strikePos.add(0.0D, state.netherite ? 6.45D : 5.55D, 0.0D), 24, 16);

                slHit.sendParticles(ParticleTypes.SNOWFLAKE, strikePos.x, strikePos.y + 0.8D, strikePos.z,
                        80, 3.6D, 1.4D, 3.6D, 0.09D);
                slHit.sendParticles(ParticleTypes.END_ROD, strikePos.x, strikePos.y + 1.6D, strikePos.z,
                        45, 2.7D, 1.9D, 2.7D, 0.06D);
                slHit.playSound(null, strikePos.x, strikePos.y, strikePos.z,
                        SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 1.25F, 1.25F);
                slHit.playSound(null, strikePos.x, strikePos.y, strikePos.z,
                        SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.85F);

                float mult = isStellarPunishment
                        ? (state.netherite ? 2.25F : 1.95F)
                        : (state.netherite ? 1.90F : 1.65F);
                float strikeDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW) * mult;
                double aoeR = 6.75D; // 1.5x scaled AoE hitbox
                AABB box = new AABB(strikePos.x - aoeR, strikePos.y - 2.2D, strikePos.z - aoeR,
                        strikePos.x + aoeR, strikePos.y + 4.5D, strikePos.z + aoeR);
                List<LivingEntity> victims = slHit.getEntitiesOfClass(LivingEntity.class, box,
                        e -> e != player && e.isAlive() && isValidCombatTarget(player, e)
                                && e.position().subtract(strikePos).horizontalDistanceSqr() <= aoeR * aoeR);
                for (LivingEntity victim : victims) {
                    float finalDmg = applyStellarAndCrownMultipliers(player, victim, Element.CRYO, strikeDmg);
                    victim.invulnerableTime = 0;
                    ElementalGaugeManager.applyElement(victim, Element.CRYO, player, finalDmg, 1.5F);
                }
                checkEndCrystalsNear(slHit, strikePos, aoeR, player);
            });
        });
    }

    /**
     * Server tick for Tsaritsa states and Polestar Fields.
     */
    public static void tickServer(ServerLevel level) {
        long now = level.getGameTime();

        // Tick active Polestar Fields
        if (!POLESTAR_FIELDS.isEmpty()) {
            Iterator<Map.Entry<UUID, PolestarFieldState>> it = POLESTAR_FIELDS.entrySet().iterator();
            while (it.hasNext()) {
                PolestarFieldState field = it.next().getValue();
                if (!field.dimension.equals(level.dimension())) continue;
                if (now >= field.expireTick) {
                    it.remove();
                    continue;
                }
                if (now % 10L == 0L) {
                    for (int i = 0; i < 12; i++) {
                        double angle = (now * 0.05D) + (i * Math.PI / 6.0D);
                        double rx = field.center.x + Math.cos(angle) * POLESTAR_FIELD_RADIUS;
                        double rz = field.center.z + Math.sin(angle) * POLESTAR_FIELD_RADIUS;
                        level.sendParticles(ParticleTypes.SNOWFLAKE, rx, field.center.y + 0.15D, rz, 1, 0.05D, 0.02D, 0.05D, 0.0D);
                        if (i % 2 == 0) {
                            level.sendParticles(ParticleTypes.WITCH, rx, field.center.y + 0.2D, rz, 1, 0.05D, 0.05D, 0.05D, 0.0D);
                        }
                    }
                }
            }
        }

        // Tick staggered converging Cryo Arrows (bypassing Minecraft iframes via sequential waves)
        if (!PENDING_ARROWS.isEmpty()) {
            for (PendingArrowStrike pending : PENDING_ARROWS) {
                ServerPlayer owner = level.getServer().getPlayerList().getPlayer(pending.playerId);
                if (owner == null || !owner.isAlive()) {
                    PENDING_ARROWS.remove(pending);
                    continue;
                }
                if (owner.level() != level) {
                    continue;
                }
                if (now >= pending.triggerTick) {
                    PENDING_ARROWS.remove(pending);
                    if (true) {
                        ModNetwork.sendCryoArrow(level, pending.origin, pending.impactPos, 14, 2);
                        level.playSound(null, pending.impactPos.x, pending.impactPos.y, pending.impactPos.z,
                                SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 1.55F);
                        level.sendParticles(ParticleTypes.SNOWFLAKE, pending.impactPos.x, pending.impactPos.y, pending.impactPos.z,
                                20, 1.2D, 0.6D, 1.2D, 0.05D);
                        level.sendParticles(ParticleTypes.END_ROD, pending.impactPos.x, pending.impactPos.y, pending.impactPos.z,
                                8, 0.8D, 0.4D, 0.8D, 0.03D);

                        AABB aoeBox = new AABB(pending.impactPos.x - 2.8D, pending.impactPos.y - 1.8D, pending.impactPos.z - 2.8D,
                                pending.impactPos.x + 2.8D, pending.impactPos.y + 1.8D, pending.impactPos.z + 2.8D);
                        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, aoeBox,
                                e -> e != owner && e.isAlive() && isDirectProjectileTarget(owner, e));
                        for (LivingEntity sub : nearby) {
                            float finalSubDmg = applyStellarAndCrownMultipliers(owner, sub, Element.CRYO, pending.damage);
                            sub.invulnerableTime = 0;
                            ElementalGaugeManager.applyElement(sub, Element.CRYO, owner, finalSubDmg, 1.0F);
                        }
                        checkEndCrystalsNear(level, pending.impactPos, 2.5D, owner);
                    }
                }
            }
        }

        for (ServerPlayer player : level.players()) {
            TsaritsaPlayerState state = PLAYER_STATES.get(player.getUUID());
            boolean holding = isHoldingTsaritsaWeapon(player);
            if (state == null && !holding) continue;
            if (state == null) {
                state = getOrCreateState(player);
            }
            if (holding) {
                state.netherite = isHoldingNetheriteTsaritsa(player);
            }

            // Check Support Burst Unsealing detonation when swapping hotbar back to Tsaritsa
            if (holding && !state.wasHoldingTsaritsaLastTick && state.supportUnsealReady) {
                state.supportUnsealReady = false;
                state.supportSealUntilTick = 0L;
                triggerUnsealDetonation(player, level, state);
            }
            state.wasHoldingTsaritsaLastTick = holding;

            // Spear Stance: swift movement speed, rapid water-surface skating, and gradual trailing ice behind her back
            if (now < state.spearStanceUntilTick && holding) {
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED, 15, 1, true, false, false));
                tickSpearWaterSkating(player, level, now);
            }
            // Crown form no longer freezes water
            if (now < state.azureCrownUntilTick && now >= state.nextCrownStarTick) {
                state.nextCrownStarTick = now + AZURE_CROWN_FIRE_INTERVAL_TICKS;
                fireAzureCrownStars(player, level, state, now < state.supportBurstUntilTick);
            }

            // Ambient snow & starlight during Support Burst dome
            if (now < state.supportBurstUntilTick && level.dimension().equals(state.supportDomeDimension) && now % 10L == 0L) {
                level.sendParticles(ParticleTypes.SNOWFLAKE,
                        state.supportDomeCenter.x, state.supportDomeCenter.y + 3.2D, state.supportDomeCenter.z,
                        18, 5.5D, 1.5D, 5.5D, 0.02D);
                level.sendParticles(ParticleTypes.END_ROD,
                        state.supportDomeCenter.x, state.supportDomeCenter.y + 3.5D, state.supportDomeCenter.z,
                        8, 5.0D, 1.2D, 5.0D, 0.01D);
            }

            syncStateToClients(player, state, now);
        }
    }

    private static void fireAzureCrownStars(ServerPlayer player, ServerLevel level, TsaritsaPlayerState state, boolean supportBurstBoosted) {
        AABB searchBox = player.getBoundingBox().inflate(13.0D, 6.0D, 13.0D);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> e != player && e.isAlive() && isValidCombatTarget(player, e));
        if (candidates.isEmpty()) return;

        candidates.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        LivingEntity anchor = candidates.get(0);

        // Snap the AoE hitbox center to the ground beneath the nearest enemy
        BlockHitResult groundHit = level.clip(new ClipContext(
                anchor.position().add(0.0D, 1.5D, 0.0D),
                anchor.position().add(0.0D, -6.0D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        Vec3 zoneCenter = groundHit.getType() != HitResult.Type.MISS ? groundHit.getLocation() : anchor.position();
        double hitboxRadius = supportBurstBoosted ? 4.8D : 4.2D;
        Vec3 ringCenter = zoneCenter.add(0.0D, 8.2D, 0.0D);

        // Summon overhead Cryo Ice Ring + subtle frost-filigree ground hitbox (style 18, 18t = 0.9s)
        ModNetwork.sendCryoArrow(level, ringCenter, zoneCenter, 22, 18);
        level.playSound(null, zoneCenter.x, zoneCenter.y + 3.0D, zoneCenter.z,
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.85F, 1.60F);

        // Wide-area stratified diagonal Cryo arrow rain (matching Ref Imgs 3-5):
        // Brief 3t (0.15s) gather -> 7 arrows (10 when Burst-boosted) distributed evenly across the arena with independent 12-24 deg diagonal slants
        final int totalArrows = supportBurstBoosted ? 10 : 7;
        final double waveBaseAngle = level.getRandom().nextDouble() * Math.PI * 2.0D;
        final int wavePairs = (totalArrows + 1) / 2;
        for (int w = 0; w < wavePairs; w++) {
            final int waveIdx = w;
            final int countThisTick = Math.min(2, totalArrows - w * 2);
            ArchonUltiManager.scheduleBurstAction(player, 3 + waveIdx, () -> {
                if (!player.isAlive() || !(player.level() instanceof ServerLevel sl)) return;
                net.minecraft.util.RandomSource rng = sl.getRandom();
                if (waveIdx == 0 || waveIdx == 2) {
                    sl.playSound(null, zoneCenter.x, zoneCenter.y + 1.8D, zoneCenter.z,
                            SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.78F, 1.60F + waveIdx * 0.08F);
                }
                for (int j = 0; j < countThisTick; j++) {
                    int arrowOrdinal = waveIdx * 2 + j;
                    // Golden-angle stratified distribution across the wide arena (guarantees full left/right/front/back spread like Imgs 3-5)
                    double botAngle = waveBaseAngle + arrowOrdinal * 2.399963229728653D + (rng.nextDouble() - 0.5D) * 0.42D;
                    double radialFrac = Math.sqrt((arrowOrdinal + 0.35D + rng.nextDouble() * 0.55D) / (double) totalArrows);
                    double botDist = radialFrac * (hitboxRadius * 0.95D);
                    double ix = Math.cos(botAngle) * botDist;
                    double iz = Math.sin(botAngle) * botDist;
                    Vec3 impactPos = zoneCenter.add(ix, 0.05D, iz);

                    // Natural moderate diagonal slant (1.5..2.8 blocks horizontal offset over 8.2 blocks drop => ~10-20 deg varied tilt)
                    double slantAngle = rng.nextDouble() * Math.PI * 2.0D;
                    double slantDist = 1.55D + rng.nextDouble() * 1.25D;
                    double sx = ix + Math.cos(slantAngle) * slantDist;
                    double sz = iz + Math.sin(slantAngle) * slantDist;
                    double maxSkyR = hitboxRadius * 1.15D;
                    double sLen = Math.hypot(sx, sz);
                    if (sLen > maxSkyR) {
                        sx *= maxSkyR / sLen;
                        sz *= maxSkyR / sLen;
                    }
                    Vec3 startPos = ringCenter.add(sx, (rng.nextDouble() - 0.5D) * 0.65D, sz);
                    // Style 20: Long tapered Cryo rain arrow + razor streak + starburst & upward frost shards
                    ModNetwork.sendCryoArrow(sl, startPos, impactPos, 14, 20);
                    sl.sendParticles(ParticleTypes.SNOWFLAKE, impactPos.x, impactPos.y + 0.14D, impactPos.z, 3, 0.12D, 0.06D, 0.12D, 0.02D);
                }
            });
        }

        // Single crisp AoE Cryo damage hit at tick 6 (exact frame the salvo pierces the ground!)
        final float starDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW)
                * (supportBurstBoosted ? 0.95F : 0.75F) * (state.netherite ? 1.15F : 1.0F);
        ArchonUltiManager.scheduleBurstAction(player, 6, () -> {
            if (!player.isAlive() || !(player.level() instanceof ServerLevel sl)) return;
            sl.playSound(null, zoneCenter.x, zoneCenter.y + 0.5D, zoneCenter.z,
                    SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.65F, 1.55F);
            AABB zoneBox = new AABB(
                    zoneCenter.x - hitboxRadius, zoneCenter.y - 1.5D, zoneCenter.z - hitboxRadius,
                    zoneCenter.x + hitboxRadius, zoneCenter.y + 4.5D, zoneCenter.z + hitboxRadius
            );
            List<LivingEntity> victims = sl.getEntitiesOfClass(LivingEntity.class, zoneBox,
                    e -> e != player && e.isAlive() && isValidCombatTarget(player, e)
                            && e.position().subtract(zoneCenter).horizontalDistanceSqr() <= hitboxRadius * hitboxRadius);
            for (LivingEntity target : victims) {
                float finalDmg = applyStellarAndCrownMultipliers(player, target, Element.CRYO, starDmg);
                target.invulnerableTime = 0;
                ElementalGaugeManager.applyElement(target, Element.CRYO, player, finalDmg, 1.0F);
                RaidenManager.tryTriggerRaidenEye(target, player);
            }
        });
    }

    private static void triggerUnsealDetonation(ServerPlayer player, ServerLevel level, TsaritsaPlayerState state) {
        ModNetwork.sendStaffAnimation(player, ClientAuraTracker.ANIM_TSARITSA_UNSEAL);
        Vec3 center = player.position().add(0.0D, 1.0D, 0.0D);
        level.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y, center.z, 45, 2.5D, 1.0D, 2.5D, 0.07D);
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 28, 2.2D, 1.0D, 2.2D, 0.05D);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.15F, 1.2F);

        float unsealDmg = (float) StavesConfig.getDamage(ArcaneStaffItem.Kind.TSARITSA_BOW) * (state.netherite ? 2.4F : 2.0F);
        AABB box = player.getBoundingBox().inflate(6.0D, 3.0D, 6.0D);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && isValidCombatTarget(player, e));
        for (LivingEntity target : targets) {
            float finalDmg = applyStellarAndCrownMultipliers(player, target, Element.CRYO, unsealDmg);
            target.invulnerableTime = 0;
            ElementalGaugeManager.applyElement(target, Element.CRYO, player, finalDmg, 1.5F);
        }
    }

    private static void syncStateToClients(ServerPlayer player, TsaritsaPlayerState state, long now) {
        int mask = 0;
        if (now < state.azureCrownUntilTick) mask |= 1;
        if (now < state.spearStanceUntilTick) mask |= 2;
        if (now < state.supportBurstUntilTick) mask |= 4;
        if (now < state.dpsSealUntilTick) mask |= 8;
        if (state.netherite) mask |= 16;
        if (now < state.dpsSealUntilTick) {
            mask |= (Math.max(0, Math.min(3, state.punishmentCharges)) << 5);
        }
        if (mask != state.lastSyncedMask || (mask > 0 && now % 10L == 0L)) {
            state.lastSyncedMask = mask;
            ModNetwork.sendStaffAnimation(player, 5000 + mask);
        }
    }

    private static Entity raycastCombatEntity(ServerLevel level, ServerPlayer player, Vec3 start, Vec3 dir, double maxRange) {
        Vec3 end = start.add(dir.scale(maxRange));
        AABB searchBox = new AABB(start, end).inflate(1.5D);
        Entity best = null;
        double bestDist = maxRange + 1.0D;

        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> e != player && e.isAlive() && isDirectProjectileTarget(player, e));
        for (LivingEntity cand : candidates) {
            Vec3 toCand = cand.position().add(0.0D, cand.getBbHeight() * 0.5D, 0.0D).subtract(start);
            double proj = toCand.dot(dir);
            if (proj < 0.0D || proj > maxRange) continue;
            Vec3 closest = start.add(dir.scale(proj));
            double perpDist = closest.distanceTo(cand.position().add(0.0D, cand.getBbHeight() * 0.5D, 0.0D));
            if (perpDist <= Math.max(0.95D, cand.getBbWidth() * 0.85D) && proj < bestDist) {
                bestDist = proj;
                best = cand;
            }
        }

        List<net.minecraft.world.entity.boss.enderdragon.EndCrystal> crystals = level.getEntitiesOfClass(
                net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, searchBox);
        for (net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal : crystals) {
            Vec3 toCand = crystal.position().add(0.0D, 1.0D, 0.0D).subtract(start);
            double proj = toCand.dot(dir);
            if (proj < 0.0D || proj > maxRange) continue;
            Vec3 closest = start.add(dir.scale(proj));
            double perpDist = closest.distanceTo(crystal.position().add(0.0D, 1.0D, 0.0D));
            if (perpDist <= 1.4D && proj < bestDist) {
                bestDist = proj;
                best = crystal;
            }
        }
        return best;
    }

    private static LivingEntity raycastTarget(ServerLevel level, ServerPlayer player, Vec3 start, Vec3 dir, double maxRange) {
        Vec3 end = start.add(dir.scale(maxRange));
        AABB searchBox = new AABB(start, end).inflate(1.5D);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> e != player && e.isAlive() && isDirectProjectileTarget(player, e));
        LivingEntity best = null;
        double bestDist = maxRange + 1.0D;
        for (LivingEntity cand : candidates) {
            Vec3 toCand = cand.position().add(0.0D, cand.getBbHeight() * 0.5D, 0.0D).subtract(start);
            double proj = toCand.dot(dir);
            if (proj < 0.0D || proj > maxRange) continue;
            Vec3 closest = start.add(dir.scale(proj));
            double perpDist = closest.distanceTo(cand.position().add(0.0D, cand.getBbHeight() * 0.5D, 0.0D));
            if (perpDist <= Math.max(0.95D, cand.getBbWidth() * 0.85D) && proj < bestDist) {
                bestDist = proj;
                best = cand;
            }
        }
        return best;
    }

    private static void checkEndCrystalsNear(ServerLevel level, Vec3 center, double radius, ServerPlayer player) {
        if (level == null || center == null) return;
        AABB box = new AABB(center.x - radius, center.y - radius, center.z - radius,
                center.x + radius, center.y + radius, center.z + radius);
        List<net.minecraft.world.entity.boss.enderdragon.EndCrystal> crystals = level.getEntitiesOfClass(
                net.minecraft.world.entity.boss.enderdragon.EndCrystal.class, box);
        for (net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal : crystals) {
            crystal.hurt(level.damageSources().playerAttack(player), 5.0F);
        }
    }

    public static boolean isDirectProjectileTarget(Entity attacker, LivingEntity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate == attacker) return false;
        return !(candidate instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    public static boolean isValidCombatTarget(Entity attacker, LivingEntity candidate) {
        if (!isDirectProjectileTarget(attacker, candidate)) return false;
        if (candidate instanceof Enemy) return true;
        return !(candidate instanceof net.minecraft.world.entity.TamableAnimal tamable
                && tamable.isTame()
                && attacker != null
                && attacker.getUUID().equals(tamable.getOwnerUUID()));
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) return;
        PLAYER_STATES.remove(playerId);
        POLESTAR_FIELDS.remove(playerId);
        TSARITSA_IDLE_STATES.remove(playerId);
        PENDING_ARROWS.removeIf(a -> playerId.equals(a.playerId) || playerId.equals(a.targetId));
    }

    public static void clearAll() {
        PLAYER_STATES.clear();
        POLESTAR_FIELDS.clear();
        TSARITSA_IDLE_STATES.clear();
        PENDING_ARROWS.clear();
    }

    private static final class TsaritsaIdleState {
        Vec3 lastStillPos = Vec3.ZERO;
        int stillTicks = 0;
        boolean idleActive = false;
        int lastSyncedCode = -1;
    }

    private static final Map<UUID, TsaritsaIdleState> TSARITSA_IDLE_STATES = new ConcurrentHashMap<>();

    public static void tickIdle(net.minecraft.server.MinecraftServer server, long now) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            TsaritsaIdleState st = TSARITSA_IDLE_STATES.computeIfAbsent(player.getUUID(), k -> new TsaritsaIdleState());
            ItemStack main = player.getMainHandItem();
            ArcaneStaffItem.Kind mk = ArcaneStaffItem.getEffectiveKind(main);
            boolean holding = (mk == ArcaneStaffItem.Kind.TSARITSA_BOW || mk == ArcaneStaffItem.Kind.TSARITSA_SPEAR);
            if (st.lastStillPos == null || st.lastStillPos.equals(Vec3.ZERO)) {
                st.lastStillPos = player.position();
            }
            double distSq = player.position().distanceToSqr(st.lastStillPos);
            boolean canIdle = holding && player.onGround() && !player.isUsingItem() && !player.swinging && !player.isShiftKeyDown() && !player.isCrouching() && !player.isSprinting() && player.getVehicle() == null;
            if (canIdle && distSq < 0.0025D) {
                st.stillTicks++;
                if (st.stillTicks >= 200 && !st.idleActive) {
                    st.idleActive = true;
                }
            } else {
                st.stillTicks = 0;
                st.lastStillPos = player.position();
                st.idleActive = false;
            }
            if (holding && isSpearStanceActive(player) && distSq >= 0.0012D && now % 2L == 0L && player.level() instanceof ServerLevel sl) {
                double ox = (sl.random.nextDouble() - 0.5D) * 0.45D;
                double oz = (sl.random.nextDouble() - 0.5D) * 0.45D;
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, player.getX() + ox, player.getY() + 0.08D, player.getZ() + oz, 1, 0.04D, 0.02D, 0.04D, 0.01D);
            }
            int code = st.idleActive ? 4061 : 4060;
            if (code != st.lastSyncedCode || (st.idleActive && now % 20L == 0L)) {
                st.lastSyncedCode = code;
                ModNetwork.sendStaffAnimation(player, code);
            }
        }
    }

    public static void cancelIdle(ServerPlayer player) {
        if (player == null) return;
        TsaritsaIdleState st = TSARITSA_IDLE_STATES.get(player.getUUID());
        if (st != null && (st.idleActive || st.stillTicks > 0 || st.lastSyncedCode == 4061)) {
            st.idleActive = false;
            st.stillTicks = 0;
            st.lastStillPos = player.position();
            st.lastSyncedCode = 4060;
            ModNetwork.sendStaffAnimation(player, 4060);
        }
    }

    private static void tickSpearWaterSkating(ServerPlayer player, ServerLevel level, long now) {
        if (player == null || player.isSpectator() || player.isUnderWater()) return;
        net.minecraft.core.BlockPos pos = player.blockPosition();
        net.minecraft.core.BlockPos below = pos.below();
        boolean inSurfaceWater = player.isInWater()
                || level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)
                || level.getFluidState(below).is(net.minecraft.tags.FluidTags.WATER);
        if (inSurfaceWater) {
            Vec3 vel = player.getDeltaMovement();
            Vec3 horiz = new Vec3(vel.x, 0.0D, vel.z);
            double speed = horiz.length();
            double newVy = player.isInWater() ? Math.max(0.11D, vel.y) : Math.max(0.02D, vel.y);
            if (speed > 0.02D) {
                Vec3 dir = horiz.scale(1.0D / speed);
                double boosted = Math.min(0.46D, Math.max(speed * 1.24D, 0.28D));
                player.setDeltaMovement(dir.x * boosted, newVy, dir.z * boosted);
                player.hurtMarked = true;
            } else if (player.isInWater()) {
                player.setDeltaMovement(vel.x, newVy, vel.z);
                player.hurtMarked = true;
            }
            player.fallDistance = 0.0F;
        }
        if (now % 2L == 0L) {
            TsaritsaPlayerState st = PLAYER_STATES.get(player.getUUID());
            int rad = (st != null && st.netherite) ? 7 : 6;
            freezeWaterAroundSpearPlayer(player, level, rad);
        }
    }

    private static void freezeWaterAroundSpearPlayer(ServerPlayer player, ServerLevel level, int radius) {
        if (player == null || player.isSpectator() || player.isUnderWater()
                || player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)
                || level.getFluidState(player.blockPosition().above()).is(net.minecraft.tags.FluidTags.WATER)) {
            return;
        }
        net.minecraft.core.BlockPos base = player.blockPosition();
        int rSq = radius * radius;
        net.minecraft.core.BlockPos.MutableBlockPos mpos = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > rSq) continue;
                for (int dy = -1; dy <= 0; dy++) {
                    if (base.getY() + dy > net.minecraft.util.Mth.floor(player.getY() + 0.15D)) continue;
                    mpos.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                    if (!level.isLoaded(mpos)) continue;
                    net.minecraft.world.level.block.state.BlockState bs = level.getBlockState(mpos);
                    if (bs.is(net.minecraft.world.level.block.Blocks.WATER)
                            && level.getFluidState(mpos).isSource()
                            && level.getBlockState(mpos.above()).isAir()) {
                        level.setBlockAndUpdate(mpos, net.minecraft.world.level.block.Blocks.FROSTED_ICE.defaultBlockState());
                        level.scheduleTick(mpos.immutable(), net.minecraft.world.level.block.Blocks.FROSTED_ICE,
                                net.minecraft.util.Mth.nextInt(level.random, 80, 140));
                    }
                }
            }
        }
    }

    private static Vec3 evalQuadBezier(Vec3 a, Vec3 b, Vec3 c, double t) {
        double omt = 1.0D - t;
        return a.scale(omt * omt).add(b.scale(2.0D * omt * t)).add(c.scale(t * t));
    }

    private static boolean isTargetAlongSlashArc(AABB targetBox, Vec3 a, Vec3 b, Vec3 c, double radius) {
        Vec3 center = targetBox.getCenter();
        double halfH = Math.max(0.4D, targetBox.getYsize() * 0.5D);
        double effRadSq = (radius + Math.max(targetBox.getXsize(), targetBox.getZsize()) * 0.45D);
        effRadSq *= effRadSq;
        for (int i = 0; i <= 8; i++) {
            double t = i / 8.0D;
            double omt = 1.0D - t;
            Vec3 p = a.scale(omt * omt).add(b.scale(2.0D * omt * t)).add(c.scale(t * t));
            double clampedY = Math.max(center.y - halfH, Math.min(center.y + halfH, p.y));
            double dx = p.x - center.x;
            double dy = p.y - clampedY;
            double dz = p.z - center.z;
            if (dx * dx + dy * dy + dz * dz <= effRadSq) {
                return true;
            }
        }
        return false;
    }
}
