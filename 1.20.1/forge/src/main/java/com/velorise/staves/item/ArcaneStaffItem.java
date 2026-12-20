package com.velorise.staves.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.velorise.staves.VeloriseStavesMod;
import com.velorise.staves.config.StavesConfig;
import com.velorise.staves.element.DendroCoreManager;
import com.velorise.staves.element.Element;
import com.velorise.staves.element.ElementalGaugeManager;
import com.velorise.staves.element.ElementalResonanceManager;
import com.velorise.staves.element.ElectrifiedWaterManager;
import com.velorise.staves.element.EnvironmentalBlockManager;
import com.velorise.staves.entity.OmniOrbEntity;
import com.velorise.staves.entity.WindChargeEntity;
import com.velorise.staves.event.ArcaneStaffEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Standalone magic staves powered by vanilla durability and cooldowns. */
public final class ArcaneStaffItem extends Item {
    private static final Map<UUID, ItemStack> ACTIVE_CHANNELING = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> SPLENDOR_SWITCHED_THIS_HOLD = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SPLENDOR_LAST_SWITCH_TIME = new ConcurrentHashMap<>();
    private static final long SPLENDOR_SWITCH_COOLDOWN_TICKS = 20L;
    private static volatile java.lang.reflect.Method cachedMaxHpMethod;
    private static volatile boolean maxHpMethodResolved;

    public static void clearAll() {
        ACTIVE_CHANNELING.clear();
        SPLENDOR_SWITCHED_THIS_HOLD.clear();
        SPLENDOR_LAST_SWITCH_TIME.clear();
        LAST_OMNI_CRAFT_SNAPSHOT.clear();
        LAST_OMNI_CRAFT_DURABILITY.clear();
        LAST_DAYBREAK_SHOT.clear();
        OmniOrbEntity.clearCycleCache();
    }

    public static void clearPlayerState(UUID playerId) {
        if (playerId == null) return;
        ACTIVE_CHANNELING.remove(playerId);
        SPLENDOR_SWITCHED_THIS_HOLD.remove(playerId);
        SPLENDOR_LAST_SWITCH_TIME.remove(playerId);
        LAST_OMNI_CRAFT_SNAPSHOT.remove(playerId);
        LAST_OMNI_CRAFT_DURABILITY.remove(playerId);
        LAST_DAYBREAK_SHOT.remove(playerId);
    }
    private static final String TAG_INFERNO_SHOTS = "ArcaneStaffInfernoShots";
    private static final String TAG_INFERNO_LAST = "ArcaneStaffInfernoLast";
    private static final String TAG_WEB_SHOTS = "ArcaneStaffWebShots";
    private static final String TAG_WEB_LAST = "ArcaneStaffWebLast";
    private static final String TAG_WITHER_SHOTS = "ArcaneStaffWitherShots";
    private static final String TAG_WITHER_LAST = "ArcaneStaffWitherLast";
    private static final String TAG_FROST_SHOTS = "ArcaneStaffFrostShots";
    private static final String TAG_FROST_LAST = "ArcaneStaffFrostLast";
    private static final String TAG_SHULKER_SHOTS = "ArcaneStaffShulkerShots";
    private static final String TAG_SHULKER_LAST = "ArcaneStaffShulkerLast";
    private static final int BURST_RESET_TICKS = 100; // 5.0s window to hold remaining burst shots
    private static final int BURST_INTERVAL_TICKS = 11; // 11 ticks (0.55s) between burst shots to bypass the vanilla 10-tick damage iframe

    public enum Kind {
        DRAGONFIRE, ECHO, INFERNO, GHASTFIRE, THOUSAND_BLAZING_SUNS,
        WITHER, SHULKER, GUARDIAN, SPLENDOR, EVOKER, VORTEX, LIGHTNING, FROST, NIGHTS_FOCUS, WEB, WIND, DAYBREAK, ENGULFING_LIGHTNING, PEAK_PATROL_SONG, THOUSAND_FLOATING_DREAMS, TSARITSA_BOW, TSARITSA_SPEAR, OMNI
    }

    public static final String TAG_OMNI_MODE = "OmniMode";
    public static final String TAG_SPLENDOR_PNEUMA = "SplendorPneuma";
    public static final String TAG_GUARDIAN_INSTANT = "GuardianInstant";

    public static boolean isGuardianInstant(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) return false;
        return stack.getTag().getBoolean(TAG_GUARDIAN_INSTANT);
    }

    public static void setGuardianInstant(ItemStack stack, boolean instant) {
        if (stack.isEmpty()) return;
        if (!instant) {
            if (stack.hasTag()) {
                CompoundTag tag = stack.getTag();
                tag.remove(TAG_GUARDIAN_INSTANT);
                if (tag.isEmpty()) stack.setTag(null);
            }
        } else {
            stack.getOrCreateTag().putBoolean(TAG_GUARDIAN_INSTANT, true);
        }
    }

    public static boolean isSplendorPneuma(ItemStack stack) {
        if (stack.isEmpty() || !stack.hasTag()) return false;
        return stack.getTag().getBoolean(TAG_SPLENDOR_PNEUMA);
    }

    public static void setSplendorPneuma(ItemStack stack, boolean pneuma) {
        if (stack.isEmpty()) return;
        if (!pneuma) {
            if (stack.hasTag()) {
                CompoundTag tag = stack.getTag();
                tag.remove(TAG_SPLENDOR_PNEUMA);
                if (tag.isEmpty()) stack.setTag(null);
            }
        } else {
            stack.getOrCreateTag().putBoolean(TAG_SPLENDOR_PNEUMA, true);
        }
    }

    public static boolean isOmniStaff(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ArcaneStaffItem staff && staff.kind == Kind.OMNI;
    }

    public static int getOmniModeIndex(ItemStack stack) {
        if (!isOmniStaff(stack)) return 0;
        CompoundTag tag = stack.getTag();
        if (tag == null) return 0;
        return OmniOrbEntity.clampMode(tag.getInt(TAG_OMNI_MODE));
    }

    public static void setOmniModeIndex(ItemStack stack, int mode) {
        if (!isOmniStaff(stack)) return;
        int clamped = OmniOrbEntity.clampMode(mode);
        if (clamped == 0) {
            if (stack.hasTag()) {
                CompoundTag tag = stack.getTag();
                tag.remove(TAG_OMNI_MODE);
                if (tag.isEmpty()) {
                    stack.setTag(null);
                }
            }
        } else {
            stack.getOrCreateTag().putInt(TAG_OMNI_MODE, clamped);
        }
    }

    public static @Nullable Element getOmniActiveElement(ItemStack stack) {
        return OmniOrbEntity.modeToElement(getOmniModeIndex(stack));
    }

    public static final String TAG_OMNI_STAVES = "OmniStaves";
    public static final String TAG_OMNI_MAX_DUR = "OmniMaxDurability";
    private static final Map<UUID, java.util.EnumMap<Element, String>> LAST_OMNI_CRAFT_SNAPSHOT = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_OMNI_CRAFT_DURABILITY = new ConcurrentHashMap<>();

    private static @Nullable CompoundTag readCustomTag(ItemStack stack) {
        return (stack != null && !stack.isEmpty() && stack.hasTag()) ? stack.getTag() : null;
    }

    private static void updateCustomTag(ItemStack stack, java.util.function.Consumer<CompoundTag> updater) {
        if (stack == null || stack.isEmpty()) return;
        updater.accept(stack.getOrCreateTag());
    }

    private static @Nullable Item lookupItemById(String id) {
        if (id == null || id.isEmpty()) return null;
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(id);
        return rl != null ? net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(rl) : null;
    }

    private static String getItemIdString(Item item) {
        net.minecraft.resources.ResourceLocation rl = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item);
        return rl != null ? rl.toString() : "";
    }

    public static Item getDefaultOmniStaffForElement(Element element, boolean netherite) {
        return switch (element) {
            case PYRO -> netherite ? VeloriseStavesMod.NETHERITE_INFERNO_ROD.get() : VeloriseStavesMod.INFERNO_ROD.get();
            case HYDRO -> netherite ? VeloriseStavesMod.NETHERITE_GUARDIAN_LENS.get() : VeloriseStavesMod.GUARDIAN_LENS.get();
            case ANEMO -> netherite ? VeloriseStavesMod.NETHERITE_WIND_STAFF.get() : VeloriseStavesMod.WIND_STAFF.get();
            case ELECTRO -> netherite ? VeloriseStavesMod.NETHERITE_ARC_CASTER.get() : VeloriseStavesMod.ARC_CASTER.get();
            case DENDRO -> netherite ? VeloriseStavesMod.NETHERITE_WITHER_SCEPTER.get() : VeloriseStavesMod.WITHER_SCEPTER.get();
            case CRYO -> netherite ? VeloriseStavesMod.NETHERITE_FROSTBOLT_WAND.get() : VeloriseStavesMod.FROSTBOLT_WAND.get();
            case GEO -> netherite ? VeloriseStavesMod.NETHERITE_EVOKER_FANG_STAFF.get() : VeloriseStavesMod.EVOKER_FANG_STAFF.get();
        };
    }

    public static @Nullable ArcaneStaffItem getNetheriteCounterpart(ArcaneStaffItem base) {
        if (base == null || base.isNetherite()) return base;
        Item item = switch (base.kind()) {
            case DRAGONFIRE -> VeloriseStavesMod.NETHERITE_DRAGONFIRE_SCEPTER.get();
            case ECHO -> VeloriseStavesMod.NETHERITE_RESONANT_ECHO.get();
            case INFERNO -> VeloriseStavesMod.NETHERITE_INFERNO_ROD.get();
            case GHASTFIRE -> VeloriseStavesMod.NETHERITE_GHASTFIRE_STAFF.get();
            case WITHER -> VeloriseStavesMod.NETHERITE_WITHER_SCEPTER.get();
            case SHULKER -> VeloriseStavesMod.NETHERITE_SHULKER_SEEKER.get();
            case GUARDIAN -> VeloriseStavesMod.NETHERITE_GUARDIAN_LENS.get();
            case SPLENDOR -> VeloriseStavesMod.NETHERITE_SPLENDOR_OF_TRANQUIL_WATERS.get();
            case EVOKER -> VeloriseStavesMod.NETHERITE_EVOKER_FANG_STAFF.get();
            case VORTEX -> VeloriseStavesMod.NETHERITE_VORTEX_VANQUISHER.get();
            case LIGHTNING -> VeloriseStavesMod.NETHERITE_ARC_CASTER.get();
            case FROST -> VeloriseStavesMod.NETHERITE_FROSTBOLT_WAND.get();
            case NIGHTS_FOCUS -> VeloriseStavesMod.NETHERITE_NIGHTS_FOCUS_STAFF.get();
            case THOUSAND_BLAZING_SUNS -> VeloriseStavesMod.NETHERITE_THOUSAND_BLAZING_SUNS.get();
            case PEAK_PATROL_SONG -> VeloriseStavesMod.NETHERITE_PEAK_PATROL_SONG.get();
            case WEB -> VeloriseStavesMod.NETHERITE_WEBCASTER.get();
            case WIND -> VeloriseStavesMod.NETHERITE_WIND_STAFF.get();
            case DAYBREAK -> VeloriseStavesMod.NETHERITE_THE_DAYBREAK_CHRONICLES.get();
            case ENGULFING_LIGHTNING -> VeloriseStavesMod.NETHERITE_ENGULFING_LIGHTNING.get();
            case THOUSAND_FLOATING_DREAMS -> VeloriseStavesMod.NETHERITE_THOUSAND_FLOATING_DREAMS.get();
            case TSARITSA_BOW -> VeloriseStavesMod.NETHERITE_TSARITSA_BOW.get();
            case TSARITSA_SPEAR -> VeloriseStavesMod.NETHERITE_TSARITSA_SPEAR.get();
            case OMNI -> VeloriseStavesMod.NETHERITE_OMNI_STAFF.get();
        };
        return item instanceof ArcaneStaffItem neth ? neth : base;
    }

    public boolean isArchon() {
        return isArchonKind(this.kind);
    }

    public static boolean isArchonKind(@Nullable Kind k) {
        return k == Kind.THOUSAND_BLAZING_SUNS
                || k == Kind.SPLENDOR
                || k == Kind.DAYBREAK
                || k == Kind.ENGULFING_LIGHTNING
                || k == Kind.THOUSAND_FLOATING_DREAMS
                || k == Kind.TSARITSA_BOW
                || k == Kind.TSARITSA_SPEAR
                || k == Kind.VORTEX;
    }

    public static boolean isGenshinCharacterKind(@Nullable Kind k) {
        return isArchonKind(k)
                || k == Kind.NIGHTS_FOCUS
                || k == Kind.PEAK_PATROL_SONG
                || k == Kind.GUARDIAN
                || k == Kind.DRAGONFIRE
                || k == Kind.OMNI;
    }

    public static boolean isGenshinCharacterWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ArcaneStaffItem staff)) return false;
        return isGenshinCharacterKind(staff.kind()) || isGenshinCharacterKind(getEffectiveKind(stack));
    }

    public static @Nullable InteractionHand getActiveGenshinHand(Player player) {
        if (player == null) return null;
        if (isGenshinCharacterWeapon(player.getMainHandItem())) {
            return InteractionHand.MAIN_HAND;
        }
        return null;
    }

    public static ItemStack getActiveGenshinWeapon(Player player) {
        InteractionHand hand = getActiveGenshinHand(player);
        return hand != null ? player.getItemInHand(hand) : ItemStack.EMPTY;
    }

    public static void hurtStaffAndCheckBreak(ItemStack stack, int amount, LivingEntity user, InteractionHand hand) {
        if (stack == null || stack.isEmpty() || user == null) return;
        Kind preKind = getEffectiveKind(stack);
        if (preKind == null && stack.getItem() instanceof ArcaneStaffItem s) {
            preKind = s.kind();
        }
        final InteractionHand usedHand = hand != null ? hand : InteractionHand.MAIN_HAND;
        stack.hurtAndBreak(amount, user, p -> p.broadcastBreakEvent(usedHand));
        if ((stack.isEmpty() || stack.getDamageValue() >= stack.getMaxDamage()) && user instanceof ServerPlayer sp && preKind != null) {
            com.velorise.staves.advancement.ModAdvancements.onSignatureWeaponShattered(sp, preKind);
        }
    }

    public static boolean isOmniTridentAbsorbed(ItemStack omniStack) {
        if (!isOmniStaff(omniStack)) return false;
        CompoundTag tag = readCustomTag(omniStack);
        if (tag != null && tag.contains(TAG_OMNI_STAVES, 10)) {
            CompoundTag stavesTag = tag.getCompound(TAG_OMNI_STAVES);
            return "minecraft:trident".equals(stavesTag.getString(Element.HYDRO.name()));
        }
        return false;
    }

    public static boolean isOmniVoidTranslocatorAbsorbed(ItemStack omniStack) {
        if (!isOmniStaff(omniStack)) return false;
        CompoundTag tag = readCustomTag(omniStack);
        if (tag != null && tag.contains(TAG_OMNI_STAVES, 10)) {
            CompoundTag stavesTag = tag.getCompound(TAG_OMNI_STAVES);
            String id = stavesTag.getString(Element.ELECTRO.name());
            return "velorise_staves:void_translocator".equals(id)
                    || "velorise_staves:netherite_void_translocator".equals(id);
        }
        return false;
    }

    public static boolean isOmniNetheriteVoidTranslocatorAbsorbed(ItemStack omniStack) {
        if (!isOmniStaff(omniStack)) return false;
        if (omniStack.getItem() instanceof ArcaneStaffItem os && os.isNetherite()) return true;
        CompoundTag tag = readCustomTag(omniStack);
        if (tag != null && tag.contains(TAG_OMNI_STAVES, 10)) {
            CompoundTag stavesTag = tag.getCompound(TAG_OMNI_STAVES);
            return "velorise_staves:netherite_void_translocator".equals(stavesTag.getString(Element.ELECTRO.name()));
        }
        return false;
    }

    public static boolean hasOmniAbsorbedData(ItemStack stack) {
        CompoundTag tag = readCustomTag(stack);
        return tag != null && tag.contains(TAG_OMNI_STAVES, 10);
    }

    public static @Nullable ArcaneStaffItem getOmniAbsorbedStaff(ItemStack omniStack, @Nullable Element element) {
        if (!isOmniStaff(omniStack) || element == null) return null;
        boolean omniNeth = ((ArcaneStaffItem) omniStack.getItem()).isNetherite();
        CompoundTag tag = readCustomTag(omniStack);
        if (tag != null && tag.contains(TAG_OMNI_STAVES, 10)) {
            CompoundTag stavesTag = tag.getCompound(TAG_OMNI_STAVES);
            String id = stavesTag.getString(element.name());
            if ("minecraft:trident".equals(id) && element == Element.HYDRO) {
                return null;
            }
            if (("velorise_staves:void_translocator".equals(id) || "velorise_staves:netherite_void_translocator".equals(id))
                    && element == Element.ELECTRO) {
                return null;
            }
            Item found = lookupItemById(id);
            if (found instanceof ArcaneStaffItem staff && staff.kind() != Kind.OMNI && !staff.isArchon()) {
                return omniNeth ? getNetheriteCounterpart(staff) : staff;
            }
        }
        Item def = getDefaultOmniStaffForElement(element, omniNeth);
        return def instanceof ArcaneStaffItem s ? s : null;
    }

    public static @Nullable ArcaneStaffItem getAbsorbedStaffForElement(ItemStack omniStack, @Nullable Element element) {
        return getOmniAbsorbedStaff(omniStack, element);
    }

    public static void recordAbsorbedStaff(ItemStack omniStack, ItemStack staffStack) {
        if (!isOmniStaff(omniStack) || staffStack == null || staffStack.isEmpty()) return;
        if (staffStack.is(Items.TRIDENT)) {
            updateCustomTag(omniStack, tag -> {
                CompoundTag staves = tag.contains(TAG_OMNI_STAVES, 10) ? tag.getCompound(TAG_OMNI_STAVES) : new CompoundTag();
                staves.putString(Element.HYDRO.name(), "minecraft:trident");
                tag.put(TAG_OMNI_STAVES, staves);
            });
            return;
        }
        if (staffStack.getItem() instanceof VoidTranslocatorItem vt) {
            String vtId = vt.isNetherite() ? "velorise_staves:netherite_void_translocator" : "velorise_staves:void_translocator";
            updateCustomTag(omniStack, tag -> {
                CompoundTag staves = tag.contains(TAG_OMNI_STAVES, 10) ? tag.getCompound(TAG_OMNI_STAVES) : new CompoundTag();
                staves.putString(Element.ELECTRO.name(), vtId);
                tag.put(TAG_OMNI_STAVES, staves);
            });
            return;
        }
        if (!(staffStack.getItem() instanceof ArcaneStaffItem staff) || staff.kind() == Kind.OMNI || staff.isArchon()) return;
        Element elem = staff.getElement();
        if (elem == null) return;
        String idStr = getItemIdString(staff);
        if (idStr.isEmpty()) return;
        updateCustomTag(omniStack, tag -> {
            CompoundTag staves = tag.contains(TAG_OMNI_STAVES, 10) ? tag.getCompound(TAG_OMNI_STAVES) : new CompoundTag();
            staves.putString(elem.name(), idStr);
            tag.put(TAG_OMNI_STAVES, staves);
        });
    }

    public static Component getAbsorbedStaffWheelStats(@Nullable ArcaneStaffItem absorbed) {
        if (absorbed == null) return Component.empty();
        double cdSec = absorbed.getCooldownTicks() / 20.0;
        String cdText = cdSec == Math.rint(cdSec)
                ? String.format(java.util.Locale.ROOT, "%.0fs", cdSec)
                : String.format(java.util.Locale.ROOT, "%.1fs", cdSec);
        return Component.literal((absorbed.isNetherite() ? "Netherite · " : "") + "CD: " + cdText)
                .withStyle(ChatFormatting.GRAY);
    }

    public static @Nullable Kind getEffectiveKind(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ArcaneStaffItem staff)) return null;
        if (staff.kind == Kind.OMNI) {
            Element el = getOmniActiveElement(stack);
            if (el != null) {
                ArcaneStaffItem absorbed = getOmniAbsorbedStaff(stack, el);
                if (absorbed != null) return absorbed.kind();
            }
        }
        return staff.kind;
    }

    public static boolean getEffectiveNetherite(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ArcaneStaffItem staff)) return false;
        if (staff.kind == Kind.OMNI) {
            Element el = getOmniActiveElement(stack);
            if (el != null) {
                ArcaneStaffItem absorbed = getOmniAbsorbedStaff(stack, el);
                if (absorbed != null) return staff.isNetherite || absorbed.isNetherite();
            }
        }
        return staff.isNetherite;
    }

    public static int getEffectiveMaxDamage(ItemStack stack, Kind kind, boolean isNetherite) {
        if (kind == Kind.OMNI && stack != null && !stack.isEmpty()) {
            CompoundTag tag = readCustomTag(stack);
            if (tag != null && tag.getInt(TAG_OMNI_MAX_DUR) > 0) {
                return tag.getInt(TAG_OMNI_MAX_DUR);
            }
        }
        return StavesConfig.getMaxDurability(kind, isNetherite);
    }

    public static void applyOmniCraftData(ItemStack omniStack, java.util.Map<Element, String> staffIds, int totalMaxDurability) {
        if (!isOmniStaff(omniStack) || staffIds == null || staffIds.isEmpty()) return;
        updateCustomTag(omniStack, tag -> {
            CompoundTag staves = tag.contains(TAG_OMNI_STAVES, 10) ? tag.getCompound(TAG_OMNI_STAVES) : new CompoundTag();
            for (java.util.Map.Entry<Element, String> e : staffIds.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                    staves.putString(e.getKey().name(), e.getValue());
                }
            }
            tag.put(TAG_OMNI_STAVES, staves);
            if (totalMaxDurability > 0) {
                tag.putInt(TAG_OMNI_MAX_DUR, totalMaxDurability);
            }
        });
    }

    public static void tickCraftingMenuOmniPreview(Player player) {
        if (player == null || !(player.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu menu)) return;
        java.util.EnumMap<Element, String> found = new java.util.EnumMap<>(Element.class);
        int totalDur = 0;
        for (int i = 1; i <= 9 && i < menu.slots.size(); i++) {
            ItemStack s = menu.getSlot(i).getItem();
            if (!s.isEmpty() && s.is(Items.TRIDENT) && !found.containsKey(Element.HYDRO)) {
                found.put(Element.HYDRO, "minecraft:trident");
                totalDur += s.getMaxDamage();
            } else if (!s.isEmpty() && s.getItem() instanceof VoidTranslocatorItem vt && !found.containsKey(Element.ELECTRO)) {
                found.put(Element.ELECTRO, vt.isNetherite() ? "velorise_staves:netherite_void_translocator" : "velorise_staves:void_translocator");
                totalDur += s.getMaxDamage();
            } else if (!s.isEmpty() && s.getItem() instanceof ArcaneStaffItem staff && staff.kind() != Kind.OMNI && !staff.isArchon()) {
                Element el = staff.getElement();
                if (el != null && !found.containsKey(el)) {
                    found.put(el, getItemIdString(staff));
                    totalDur += s.getMaxDamage();
                }
            }
        }
        if (found.size() == 7 && totalDur > 0) {
            LAST_OMNI_CRAFT_SNAPSHOT.put(player.getUUID(), found);
            LAST_OMNI_CRAFT_DURABILITY.put(player.getUUID(), totalDur);
            if (!menu.slots.isEmpty()) {
                ItemStack out = menu.getSlot(0).getItem();
                if (isOmniStaff(out)) {
                    applyOmniCraftData(out, found, totalDur);
                }
            }
        }
    }

    public static void onOmniStaffCrafted(Player player, ItemStack crafted, @Nullable net.minecraft.world.Container matrix) {
        if (!isOmniStaff(crafted)) return;
        java.util.EnumMap<Element, String> found = new java.util.EnumMap<>(Element.class);
        int totalDur = 0;
        if (matrix != null) {
            for (int i = 0; i < matrix.getContainerSize(); i++) {
                ItemStack s = matrix.getItem(i);
                if (!s.isEmpty() && s.is(Items.TRIDENT) && !found.containsKey(Element.HYDRO)) {
                    found.put(Element.HYDRO, "minecraft:trident");
                    totalDur += s.getMaxDamage();
                } else if (!s.isEmpty() && s.getItem() instanceof VoidTranslocatorItem vt && !found.containsKey(Element.ELECTRO)) {
                    found.put(Element.ELECTRO, vt.isNetherite() ? "velorise_staves:netherite_void_translocator" : "velorise_staves:void_translocator");
                    totalDur += s.getMaxDamage();
                } else if (!s.isEmpty() && s.getItem() instanceof ArcaneStaffItem staff && staff.kind() != Kind.OMNI && !staff.isArchon()) {
                    Element el = staff.getElement();
                    if (el != null && !found.containsKey(el)) {
                        found.put(el, getItemIdString(staff));
                        totalDur += s.getMaxDamage();
                    }
                }
            }
        }
        if (found.size() < 7 && player != null) {
            java.util.EnumMap<Element, String> snap = LAST_OMNI_CRAFT_SNAPSHOT.get(player.getUUID());
            Integer snapDur = LAST_OMNI_CRAFT_DURABILITY.get(player.getUUID());
            if (snap != null && !snap.isEmpty()) {
                found = snap;
                totalDur = snapDur != null ? snapDur : 0;
            }
        }
        if (!found.isEmpty()) {
            applyOmniCraftData(crafted, found, totalDur);
        }
    }

    public static void handleFurinaLeftClickHoldSwitch(ServerPlayer player) {
        if (player == null || !player.isAlive() || ElementalResonanceManager.checkAndNotifyOverloaded(player) || ElementalResonanceManager.isOnSwapCooldown(player)) return;
        ItemStack stack = player.getMainHandItem();
        ArcaneStaffItem staff = null;
        if (stack.getItem() instanceof ArcaneStaffItem s && getEffectiveKind(stack) == Kind.SPLENDOR) {
            staff = (s.kind() == Kind.OMNI) ? getOmniAbsorbedStaff(stack, getOmniActiveElement(stack)) : s;
        }
        if (staff == null) return;
        long now = player.level().getGameTime();
        long lastSwitch = SPLENDOR_LAST_SWITCH_TIME.getOrDefault(player.getUUID(), -100L);
        if (now < lastSwitch || now - lastSwitch >= SPLENDOR_SWITCH_COOLDOWN_TICKS) {
            SPLENDOR_LAST_SWITCH_TIME.put(player.getUUID(), now);
            staff.switchSplendorArkhe(player, stack);
        }
    }


    private final Kind kind;
    private final boolean isNetherite;

    public ArcaneStaffItem(Kind kind, int maxDurability) {
        this(kind, maxDurability, false);
    }

    public ArcaneStaffItem(Kind kind, int maxDurability, boolean isNetherite) {
        super(isNetherite
            ? new Item.Properties().stacksTo(1).durability(maxDurability).fireResistant()
            : new Item.Properties().stacksTo(1).durability(maxDurability));
        this.kind = kind;
        this.isNetherite = isNetherite;
    }

    public Kind kind() {
        return kind;
    }

    public boolean isNetherite() {
        return isNetherite;
    }

    public Kind getKind() {
        return kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide() && player instanceof ServerPlayer spUse) {
            com.velorise.staves.element.ArchonUltiManager.resetAllArchonIdleTimers(spUse);
        }
        if (hand == InteractionHand.OFF_HAND && isGenshinCharacterWeapon(stack)) {
            return InteractionResultHolder.pass(stack);
        }
        // Shulker Seeker portable bag opens freely anytime regardless of cooldown or Overloaded
        if (this.kind == Kind.SHULKER || (this.kind == Kind.OMNI && getEffectiveKind(stack) == Kind.SHULKER)) {
            if (level.isClientSide()) {
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
            if (player instanceof ServerPlayer sp) {
                com.velorise.staves.inventory.ShulkerStaffMenu.open(sp, stack, hand, this.isNetherite);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (ElementalResonanceManager.isOnSwapCooldown(player)) {
            return InteractionResultHolder.fail(stack);
        }
        if (ElementalResonanceManager.checkAndNotifyOverloaded(player)) {
            return InteractionResultHolder.fail(stack);
        }
        if (this.kind == Kind.OMNI) {
            Element activeElem = getOmniActiveElement(stack);
            if (activeElem == Element.HYDRO && isOmniTridentAbsorbed(stack)) {
                if (kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
            if (level.isClientSide()) {
                if (com.velorise.staves.client.ClientAuraTracker.isTsaritsaSpearStance(player.getId())) {
                    return InteractionResultHolder.sidedSuccess(stack, true);
                }
            } else if (player instanceof ServerPlayer sp && com.velorise.staves.element.TsaritsaManager.isSpearStanceActive(sp)) {
                com.velorise.staves.element.TsaritsaManager.performTapE(sp);
                hurtStaffAndCheckBreak(stack, 1, sp, hand);
                return InteractionResultHolder.sidedSuccess(stack, false);
            }
        }
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
                if (level.isClientSide()) return InteractionResultHolder.sidedSuccess(stack, true);
                if (player instanceof ServerPlayer sp && shootOmniTrident(sp, stack, this.isNetherite)) {
                    hurtStaffAndCheckBreak(stack, 1, sp, hand);
                    int cdTicks = Math.max(10, (int) Math.round(2.0D * 20.0D * StavesConfig.getCooldownMultiplier()));
                    ElementalResonanceManager.applyOmniModeCooldown(sp, stack, cdTicks);
                    sp.awardStat(Stats.ITEM_USED.get(this));
                    sp.swing(hand, true);
                    return InteractionResultHolder.consume(stack);
                }
                return InteractionResultHolder.fail(stack);
            }
            if (activeElem == Element.ELECTRO && isOmniVoidTranslocatorAbsorbed(stack)) {
                if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
                if (level.isClientSide()) return InteractionResultHolder.sidedSuccess(stack, true);
                boolean nethBlink = this.isNetherite || isOmniNetheriteVoidTranslocatorAbsorbed(stack);
                if (player instanceof ServerPlayer sp && VoidTranslocatorItem.triggerTeleport(sp, nethBlink)) {
                    hurtStaffAndCheckBreak(stack, 1, sp, hand);
                    int cdTicks = Math.max(1, (int) Math.round(StavesConfig.getVoidTranslocatorCooldownSeconds() * 20.0D * StavesConfig.getCooldownMultiplier()));
                    ElementalResonanceManager.applyOmniModeCooldown(sp, stack, cdTicks);
                    sp.awardStat(Stats.ITEM_USED.get(this));
                    sp.swing(hand, true);
                    return InteractionResultHolder.consume(stack);
                }
                return InteractionResultHolder.fail(stack);
            }
            if (activeElem != null) {
                ArcaneStaffItem delegated = getOmniAbsorbedStaff(stack, activeElem);
                if (delegated != null && delegated.kind() != Kind.OMNI) {
                    return delegated.useDelegatedFromOmni(level, player, hand, stack, this);
                }
            }
        }
        if (!level.isClientSide() && player instanceof ServerPlayer sp && kind != Kind.TSARITSA_BOW && kind != Kind.TSARITSA_SPEAR) {
            if (com.velorise.staves.element.TsaritsaManager.tryTriggerStellarPunishment(sp)) {
                return InteractionResultHolder.sidedSuccess(stack, false);
            }
        }
        if ((kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) && level.isClientSide()
                && com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldELocked
                && !com.velorise.staves.client.ClientAuraTracker.isTsaritsaSpearStance(player.getId())) {
            return InteractionResultHolder.fail(stack);
        }
        if (kind == Kind.THOUSAND_BLAZING_SUNS) {
            if (player.getVehicle() instanceof com.velorise.staves.entity.FlamestriderBikeEntity) {
                return InteractionResultHolder.pass(stack);
            }
            if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
            if (!level.isClientSide() && player instanceof ServerPlayer sp) {
                long now = sp.serverLevel().getServer().overworld().getGameTime();
                if (ElementalGaugeManager.isMavuikaAuraActive(sp.getUUID(), now)) {
                    ElementalGaugeManager.summonAndMountFlamestrider(sp, isNetherite, getCooldownTicks());
                    player.getCooldowns().addCooldown(this, 12);
                    return InteractionResultHolder.sidedSuccess(stack, false);
                }
                if (ElementalGaugeManager.isMavuikaOnCooldown(sp.getUUID(), now)) {
                    ElementalGaugeManager.applyMavuikaDismountOrRemainingCooldown(sp);
                    double rem = ElementalGaugeManager.getMavuikaSkillRemainingTicks(sp.getUUID(), now) / 20.0D;
                    sp.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT, "§6🔥 Flamestrider CD: %.1fs", rem)), true);
                    return InteractionResultHolder.fail(stack);
                }
                if (ElementalResonanceManager.isOverloaded(sp)) {
                    return InteractionResultHolder.fail(stack);
                }
            } else if (level.isClientSide() && com.velorise.staves.client.ClientAuraTracker.isMavuikaAuraActive(player.getId())) {
                player.getCooldowns().addCooldown(this, 12);
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
        }
        if (kind == Kind.ENGULFING_LIGHTNING) {
            if (level.isClientSide()) {
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
            if (player instanceof ServerPlayer sp && ElementalGaugeManager.activateRaidenEye(sp, isNetherite)) {
                hurtStaffAndCheckBreak(stack, 1, sp, hand);
                sp.awardStat(Stats.ITEM_USED.get(this));
                return InteractionResultHolder.sidedSuccess(stack, false);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (kind == Kind.SHULKER) {
            if (level.isClientSide()) {
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
            if (player instanceof ServerPlayer sp) {
                com.velorise.staves.inventory.ShulkerStaffMenu.open(sp, stack, hand, this.isNetherite);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);

        if (isCharged()) {
            if (kind == Kind.THOUSAND_FLOATING_DREAMS && !level.isClientSide() && player instanceof ServerPlayer sp) {
                com.velorise.staves.element.NahidaManager.onStartHoldUse(sp, stack, isNetherite);
            }
            player.startUsingItem(hand);
            if (!level.isClientSide()) {
                if (isChannelingKind()) {
                    ACTIVE_CHANNELING.put(player.getUUID(), stack);
                    if (kind == Kind.GUARDIAN && level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
                        int absorbed = ElementalGaugeManager.consumeSourcewaterDropletsForChannel(sl, sp, 12.0D, 3);
                        boolean instant = absorbed > 0;
                        sp.getPersistentData().putBoolean("VeloriseGuardianInstant", instant);
                        setGuardianInstant(stack, instant);
                        sl.playSound(null, sp.blockPosition(), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.PLAYERS, 0.85F, 1.15F);
                        sl.playSound(null, sp.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.65F, 1.35F);
                    }
                }
                SoundEvent cueSound = switch (kind) {
                    case ECHO -> SoundEvents.WARDEN_SONIC_CHARGE;
                    case LIGHTNING -> SoundEvents.LIGHTNING_BOLT_THUNDER;
                    case GHASTFIRE -> SoundEvents.BLAZE_AMBIENT;
                    case VORTEX -> SoundEvents.DEEPSLATE_STEP;
                    case SPLENDOR -> SoundEvents.AMETHYST_BLOCK_RESONATE;
                    case DAYBREAK -> VeloriseStavesMod.WIND_CHARGE_THROW_SOUND.get();
                    default -> SoundEvents.GUARDIAN_AMBIENT;
                };
                float cuePitch = switch (kind) {
                    case ECHO -> 0.85F;
                    case LIGHTNING -> 1.5F;
                    case GHASTFIRE -> 0.75F;
                    case VORTEX -> 0.75F;
                    case SPLENDOR, DAYBREAK -> 1.15F;
                    default -> 1.25F;
                };
                level.playSound(null, player.blockPosition(), cueSound, SoundSource.PLAYERS, 0.8F, cuePitch);
            }
            return InteractionResultHolder.consume(stack);
        }

        if (level.isClientSide()) return InteractionResultHolder.sidedSuccess(stack, true);
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResultHolder.fail(stack);

        if (isBurstKind()) {
            if (prepareBurst(serverPlayer, burstShotsTag(), burstLastTag(), burstSlotTag(), BURST_RESET_TICKS)) {
                return InteractionResultHolder.fail(stack);
            }
        }

        boolean shouldConsumeDurability = !isBurstKind() || isFirstBurstShot(serverPlayer, burstShotsTag());

        boolean activated = switch (kind) {
            case DRAGONFIRE -> com.velorise.staves.element.DragonfireCloudManager.summonMiniDragon(serverPlayer, this.isNetherite);
            case INFERNO -> shootInferno(serverPlayer);
            case GHASTFIRE -> shootGhastfire(serverPlayer);
            case WITHER -> shootWither(serverPlayer);
            case SHULKER -> shootShulker(serverPlayer);
            case EVOKER -> castFangs(serverPlayer);
            case VORTEX -> castVortexVanquisher(serverPlayer);
            case FROST -> shootSnowball(serverPlayer, "frost", 1.45F);
            case NIGHTS_FOCUS -> castNightsFocus(serverPlayer);
            case WEB -> shootSnowball(serverPlayer, "web", 1.35F);
            case WIND -> shootWind(serverPlayer);
            case SPLENDOR -> castSplendorSummon(serverPlayer, stack);
            case OMNI -> shootOmni(serverPlayer, stack);
            case GUARDIAN -> com.velorise.staves.element.NeuvilletteManager.castSkillE(serverPlayer, stack, isNetherite);
            case PEAK_PATROL_SONG -> com.velorise.staves.element.XilonenManager.castYohualsScratch(serverPlayer, stack, isNetherite);
            case DAYBREAK -> shootDaybreakBreeze(serverPlayer, 1.0F, true);
            case ECHO, LIGHTNING, THOUSAND_BLAZING_SUNS, ENGULFING_LIGHTNING, THOUSAND_FLOATING_DREAMS, TSARITSA_BOW, TSARITSA_SPEAR -> false;
        };

        if (!activated) return InteractionResultHolder.fail(stack);

        if (shouldConsumeDurability) {
            hurtStaffAndCheckBreak(stack, 1, player, hand);
        }

        if (isBurstKind()) {
            advanceBurst(serverPlayer, burstShotsTag(), burstLastTag(), burstSlotTag(), maxBurstShots(), getCooldownTicks());
        } else if (kind != Kind.PEAK_PATROL_SONG && kind != Kind.DRAGONFIRE) {
            ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
        }

        player.awardStat(Stats.ITEM_USED.get(this));
        player.swing(hand, true);
        return InteractionResultHolder.consume(stack);
    }

    public InteractionResultHolder<ItemStack> useDelegatedFromOmni(
            Level level, Player player, InteractionHand hand, ItemStack stack, ArcaneStaffItem omniOwner
    ) {
        boolean effNeth = omniOwner.isNetherite() || this.isNetherite;
        if (kind == Kind.SHULKER) {
            if (level.isClientSide()) {
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
            if (player instanceof ServerPlayer sp) {
                com.velorise.staves.inventory.ShulkerStaffMenu.open(sp, stack, hand, effNeth);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (ElementalResonanceManager.isOnSwapCooldown(player) || ElementalResonanceManager.checkAndNotifyOverloaded(player)) {
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide() && player instanceof ServerPlayer sp && kind != Kind.TSARITSA_BOW && kind != Kind.TSARITSA_SPEAR) {
            if (com.velorise.staves.element.TsaritsaManager.tryTriggerStellarPunishment(sp)) {
                return InteractionResultHolder.sidedSuccess(stack, false);
            }
        }
        if ((kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) && level.isClientSide()
                && com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldELocked) {
            return InteractionResultHolder.fail(stack);
        }
        if (kind == Kind.THOUSAND_BLAZING_SUNS) {
            if (player.getVehicle() instanceof com.velorise.staves.entity.FlamestriderBikeEntity) {
                return InteractionResultHolder.pass(stack);
            }
            if (player.getCooldowns().isOnCooldown(omniOwner) || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
            if (!level.isClientSide() && player instanceof ServerPlayer sp) {
                long now = sp.serverLevel().getServer().overworld().getGameTime();
                if (ElementalGaugeManager.isMavuikaAuraActive(sp.getUUID(), now)) {
                    ElementalGaugeManager.summonAndMountFlamestrider(sp, effNeth, getCooldownTicks());
                    player.getCooldowns().addCooldown(omniOwner, 12);
                    return InteractionResultHolder.sidedSuccess(stack, false);
                }
                if (ElementalGaugeManager.isMavuikaOnCooldown(sp.getUUID(), now)) {
                    ElementalGaugeManager.applyMavuikaDismountOrRemainingCooldown(sp);
                    double rem = ElementalGaugeManager.getMavuikaSkillRemainingTicks(sp.getUUID(), now) / 20.0D;
                    sp.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT, "§6🔥 Flamestrider CD: %.1fs", rem)), true);
                    return InteractionResultHolder.fail(stack);
                }
            } else if (level.isClientSide() && com.velorise.staves.client.ClientAuraTracker.isMavuikaAuraActive(player.getId())) {
                player.getCooldowns().addCooldown(omniOwner, 12);
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
        }
        if (kind == Kind.ENGULFING_LIGHTNING) {
            if (player.getCooldowns().isOnCooldown(omniOwner) || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
            if (level.isClientSide()) {
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
            if (player instanceof ServerPlayer sp && ElementalGaugeManager.activateRaidenEye(sp, effNeth)) {
                hurtStaffAndCheckBreak(stack, 1, sp, hand);
                ElementalResonanceManager.applyOmniModeCooldown(sp, stack, getCooldownTicks());
                sp.awardStat(Stats.ITEM_USED.get(omniOwner));
                return InteractionResultHolder.sidedSuccess(stack, false);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (kind == Kind.SHULKER) {
            if (level.isClientSide()) {
                return InteractionResultHolder.sidedSuccess(stack, true);
            }
            if (player instanceof ServerPlayer sp) {
                com.velorise.staves.inventory.ShulkerStaffMenu.open(sp, stack, hand, effNeth);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (player.getCooldowns().isOnCooldown(omniOwner) || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }
        if (isCharged()) {
            if (kind == Kind.THOUSAND_FLOATING_DREAMS && !level.isClientSide() && player instanceof ServerPlayer sp) {
                com.velorise.staves.element.NahidaManager.onStartHoldUse(sp, stack, effNeth);
            }
            player.startUsingItem(hand);
            if (!level.isClientSide()) {
                if (isChannelingKind()) {
                    ACTIVE_CHANNELING.put(player.getUUID(), stack);
                }
                SoundEvent cueSound = switch (kind) {
                    case ECHO -> SoundEvents.WARDEN_SONIC_CHARGE;
                    case LIGHTNING -> SoundEvents.LIGHTNING_BOLT_THUNDER;
                    case GHASTFIRE -> SoundEvents.BLAZE_AMBIENT;
                    case VORTEX -> SoundEvents.DEEPSLATE_STEP;
                    case SPLENDOR -> SoundEvents.AMETHYST_BLOCK_RESONATE;
                    case DAYBREAK -> com.velorise.staves.VeloriseStavesMod.WIND_CHARGE_THROW_SOUND.get();
                    default -> SoundEvents.GUARDIAN_AMBIENT;
                };
                level.playSound(null, player.blockPosition(), cueSound, SoundSource.PLAYERS, 0.8F, 1.0F);
            }
            return InteractionResultHolder.consume(stack);
        }
        if (level.isClientSide()) return InteractionResultHolder.sidedSuccess(stack, true);
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResultHolder.fail(stack);

        boolean activated = switch (kind) {
            case DRAGONFIRE -> com.velorise.staves.element.DragonfireCloudManager.summonMiniDragon(serverPlayer, this.isNetherite);
            case INFERNO -> shootInferno(serverPlayer);
            case GHASTFIRE -> shootGhastfire(serverPlayer);
            case WITHER -> shootWither(serverPlayer);
            case SHULKER -> shootShulker(serverPlayer);
            case EVOKER -> castFangs(serverPlayer);
            case VORTEX -> castVortexVanquisher(serverPlayer);
            case FROST -> shootSnowball(serverPlayer, "frost", 1.45F);
            case NIGHTS_FOCUS -> castNightsFocus(serverPlayer);
            case WEB -> shootSnowball(serverPlayer, "web", 1.35F);
            case WIND -> shootWind(serverPlayer);
            case SPLENDOR -> castSplendorSummon(serverPlayer, stack);
            case GUARDIAN -> com.velorise.staves.element.NeuvilletteManager.castSkillE(serverPlayer, stack, effNeth);
            case PEAK_PATROL_SONG -> com.velorise.staves.element.XilonenManager.castYohualsScratch(serverPlayer, stack, effNeth);
            case DAYBREAK -> shootDaybreakBreeze(serverPlayer, 1.0F, true);
            default -> false;
        };
        if (!activated) return InteractionResultHolder.fail(stack);

        hurtStaffAndCheckBreak(stack, 1, player, hand);
        if (kind != Kind.PEAK_PATROL_SONG && kind != Kind.DRAGONFIRE) {
            int cdTicks = isBurstKind() ? Math.max(10, getCooldownTicks() / 3) : getCooldownTicks();
            ElementalResonanceManager.applyOmniModeCooldown(player, stack, cdTicks);
        }
        player.awardStat(Stats.ITEM_USED.get(omniOwner));
        player.swing(hand, true);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (kind == Kind.OMNI && entity instanceof Player pl && !hasOmniAbsorbedData(stack)) {
            java.util.EnumMap<Element, String> snap = LAST_OMNI_CRAFT_SNAPSHOT.remove(pl.getUUID());
            Integer snapDur = LAST_OMNI_CRAFT_DURABILITY.remove(pl.getUUID());
            if (snap != null && !snap.isEmpty()) {
                applyOmniCraftData(stack, snap, snapDur != null ? snapDur : 0);
            }
        }
        if (entity instanceof ServerPlayer sp && sp.tickCount % 20 == 0) {
            if (kind == Kind.NIGHTS_FOCUS) {
                com.velorise.staves.advancement.ModAdvancements.trigger(sp, com.velorise.staves.advancement.ModAdvancements.EVENT_STARRY_NIGHT);
            }
        }
        Kind tickEffKind = getEffectiveKind(stack);
        if (tickEffKind == Kind.SPLENDOR && entity instanceof Player p && !p.isShiftKeyDown()
                && com.velorise.staves.entity.HydroSalonSummonEntity.hasActiveSummon(p)) {
            com.velorise.staves.element.ElementalGaugeManager.applyFurinaWaterWalking(p);
        } else if (tickEffKind == Kind.GUARDIAN && entity instanceof Player p && !p.isShiftKeyDown()
                && (com.velorise.staves.element.NeuvilletteManager.isChannelingOrFiring(p) || (p.isUsingItem() && p.getUseItem() == stack))) {
            com.velorise.staves.element.ElementalGaugeManager.applyFurinaWaterWalking(p);
        }
        if (level.isClientSide() || !(entity instanceof ServerPlayer player)) return;
        if (level.getGameTime() % 20L == 0L && ElementalGaugeManager.getElementalMasteryLevel(stack) > 0) {
            com.velorise.staves.advancement.ModAdvancements.trigger(
                    player, com.velorise.staves.advancement.ModAdvancements.EVENT_ELEMENTAL_MASTERY);
        }

        if (isChannelingKind()) {
            ItemStack chStack = ACTIVE_CHANNELING.get(player.getUUID());
            if (chStack == stack) {
                if (!player.isUsingItem() || player.getUseItem() != stack) {
                    ACTIVE_CHANNELING.remove(player.getUUID());
                    if (!player.getCooldowns().isOnCooldown(this)) {
                        ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
                    }
                }
            }
        }

        if (!isBurstKind()) return;
        String tagShots = burstShotsTag();
        String tagLast = burstLastTag();
        String tagSlot = burstSlotTag();
        int shots = player.getPersistentData().getInt(tagShots);
        if (shots <= 0) return;

        int activeSlot = player.getPersistentData().getInt(tagSlot);
        boolean slotChanged = player.getInventory().selected != activeSlot
                || (player.getMainHandItem() != stack && player.getOffhandItem() != stack);

        long elapsed = level.getGameTime() - player.getPersistentData().getLong(tagLast);
        if (slotChanged || elapsed < 0L || elapsed >= BURST_RESET_TICKS) {
            int cdForShots = Math.max(1, (int) Math.round((double) getCooldownTicks() * shots / (double) maxBurstShots()));
            player.getPersistentData().remove(tagShots);
            player.getPersistentData().remove(tagLast);
            player.getPersistentData().remove(tagSlot);
            ElementalResonanceManager.applyCooldown(player, this, cdForShots);
        }
    }

    private boolean isBurstKind() {
        return kind == Kind.INFERNO || kind == Kind.WEB || kind == Kind.WITHER || kind == Kind.FROST || kind == Kind.SHULKER;
    }

    private int maxBurstShots() {
        return 3;
    }

    private String burstShotsTag() {
        String base = switch (kind) {
            case INFERNO -> TAG_INFERNO_SHOTS;
            case WEB -> TAG_WEB_SHOTS;
            case WITHER -> TAG_WITHER_SHOTS;
            case FROST -> TAG_FROST_SHOTS;
            case SHULKER -> TAG_SHULKER_SHOTS;
            default -> "";
        };
        return isNetherite ? base + "Netherite" : base;
    }

    private String burstLastTag() {
        String base = switch (kind) {
            case INFERNO -> TAG_INFERNO_LAST;
            case WEB -> TAG_WEB_LAST;
            case WITHER -> TAG_WITHER_LAST;
            case FROST -> TAG_FROST_LAST;
            case SHULKER -> TAG_SHULKER_LAST;
            default -> "";
        };
        return isNetherite ? base + "Netherite" : base;
    }

    private String burstSlotTag() {
        String base = switch (kind) {
            case INFERNO -> "BurstSlotInferno";
            case WEB -> "BurstSlotWeb";
            case WITHER -> "BurstSlotWither";
            case FROST -> "BurstSlotFrost";
            case SHULKER -> "BurstSlotShulker";
            default -> "BurstSlot";
        };
        return isNetherite ? base + "Netherite" : base;
    }

    private boolean isFirstBurstShot(ServerPlayer player, String tagShots) {
        return player.getPersistentData().getInt(tagShots) <= 0;
    }

    public boolean isCharged() {
        return kind == Kind.ECHO || kind == Kind.LIGHTNING || kind == Kind.GHASTFIRE || kind == Kind.VORTEX || kind == Kind.THOUSAND_BLAZING_SUNS || kind == Kind.THOUSAND_FLOATING_DREAMS || kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR;
    }

    private boolean isChannelingKind() {
        return kind == Kind.LIGHTNING;
    }

    public int getCooldownTicks() {
        double seconds = StavesConfig.getStaffCooldownSeconds(kind);
        double mult = StavesConfig.getCooldownMultiplier();
        return Math.max(1, (int) Math.round(seconds * 20.0D * mult));
    }

    public int getVortexCooldownTicks(boolean holdJadeShield) {
        double tapSeconds = StavesConfig.getStaffCooldownSeconds(Kind.VORTEX); // 4.0s default
        double seconds = holdJadeShield ? (tapSeconds * 3.0D) : tapSeconds; // Tap = 4.0s, Hold = 12.0s
        double mult = StavesConfig.getCooldownMultiplier();
        return Math.max(1, (int) Math.round(seconds * 20.0D * mult));
    }

    public int getDaybreakCooldownTicks(boolean holdVortex) {
        double tapSeconds = StavesConfig.getStaffCooldownSeconds(Kind.DAYBREAK); // 2.0s default
        double seconds = holdVortex ? Math.max(15.0D, tapSeconds * 7.5D) : tapSeconds; // Tap = 2.0s, Hold Q = 15.0s
        double mult = StavesConfig.getCooldownMultiplier();
        return Math.max(1, (int) Math.round(seconds * 20.0D * mult));
    }

    public int getTsaritsaCooldownTicks(boolean spearStance) {
        double seconds = StavesConfig.getStaffCooldownSeconds(Kind.TSARITSA_BOW); // 6.0s default
        double mult = StavesConfig.getCooldownMultiplier();
        return Math.max(1, (int) Math.round(seconds * 20.0D * mult));
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return getEffectiveMaxDamage(stack, kind, isNetherite);
    }

    private boolean prepareBurst(ServerPlayer player, String tagShots, String tagLast, String tagSlot, int resetTicks) {
        int shots = player.getPersistentData().getInt(tagShots);
        if (shots <= 0) return false;
        long elapsed = player.level().getGameTime() - player.getPersistentData().getLong(tagLast);
        int activeSlot = player.getPersistentData().getInt(tagSlot);
        boolean slotChanged = player.getInventory().selected != activeSlot;
        if (elapsed < 0L || elapsed >= resetTicks || slotChanged) {
            int cd = Math.max(1, (int) Math.round((double) getCooldownTicks() * shots / (double) maxBurstShots()));
            player.getPersistentData().remove(tagShots);
            player.getPersistentData().remove(tagLast);
            player.getPersistentData().remove(tagSlot);
            if (!player.getCooldowns().isOnCooldown(this)) {
                ElementalResonanceManager.applyCooldown(player, this, cd);
            }
            return true;
        }
        return false;
    }

    private void advanceBurst(ServerPlayer player, String tagShots, String tagLast, String tagSlot, int maxShots, int cdTicks) {
        int shots = player.getPersistentData().getInt(tagShots) + 1;
        player.getPersistentData().putLong(tagLast, player.level().getGameTime());
        player.getPersistentData().putInt(tagSlot, player.getInventory().selected);
        if (shots >= maxShots) {
            player.getPersistentData().remove(tagShots);
            player.getPersistentData().remove(tagLast);
            player.getPersistentData().remove(tagSlot);
            ElementalResonanceManager.applyCooldown(player, this, cdTicks);
        } else {
            player.getPersistentData().putInt(tagShots, shots);
            player.getCooldowns().addCooldown(this, BURST_INTERVAL_TICKS); // 11 ticks between burst shots to bypass vanilla 10-tick damage iframe
        }
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        if (kind == Kind.OMNI) {
            ArcaneStaffItem delegated = getOmniAbsorbedStaff(stack, getOmniActiveElement(stack));
            if (delegated != null && delegated.kind() != Kind.OMNI) return delegated.getUseDuration(stack);
        }
        if (kind == Kind.LIGHTNING) return 60;
        if (kind == Kind.GUARDIAN) return 120; // 3.0s charge (instant with droplets) + 3.0s Hydro torrent
        if (kind == Kind.GHASTFIRE) return 40; // 2 seconds charge
        if (kind == Kind.VORTEX) return 30; // 1.5s hold for Zhongli Jade Shield + AoE Geo shockwave
        if (kind == Kind.THOUSAND_BLAZING_SUNS || kind == Kind.DAYBREAK || kind == Kind.THOUSAND_FLOATING_DREAMS || kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) return 72000;
        return isCharged() ? 30 : 0;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        if (kind == Kind.OMNI) {
            ArcaneStaffItem delegated = getOmniAbsorbedStaff(stack, getOmniActiveElement(stack));
            if (delegated != null && delegated.kind() != Kind.OMNI) return delegated.getUseAnimation(stack);
        }
        if (kind == Kind.VORTEX || kind == Kind.SPLENDOR || kind == Kind.GHASTFIRE || kind == Kind.THOUSAND_BLAZING_SUNS || kind == Kind.THOUSAND_FLOATING_DREAMS || kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
            return UseAnim.NONE;
        }
        return isCharged() ? UseAnim.BOW : UseAnim.NONE;
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int count) {
        if (kind == Kind.OMNI) {
            ArcaneStaffItem delegated = getOmniAbsorbedStaff(stack, getOmniActiveElement(stack));
            if (delegated != null && delegated.kind() != Kind.OMNI) {
                delegated.onUseTick(level, entity, stack, count);
                if (!level.isClientSide() && entity instanceof ServerPlayer sp && sp.getCooldowns().isOnCooldown(delegated)) {
                    ElementalResonanceManager.applyOmniModeCooldown(sp, stack, delegated.getCooldownTicks());
                }
                return;
            }
        }
        if (kind == Kind.THOUSAND_BLAZING_SUNS && level.isClientSide() && entity instanceof Player clientPlayer) {
            if (!(clientPlayer.getVehicle() instanceof com.velorise.staves.entity.FlamestriderBikeEntity)) {
                int elapsed = getUseDuration(stack) - count;
                if (elapsed >= 7) {
                    clientPlayer.stopUsingItem();
                }
            }
            return;
        }
        if ((kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) && level.isClientSide() && entity instanceof Player clientPlayer) {
            int elapsed = 72000 - count;
            if (!com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldELocked) {
                com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldETicks = Math.min(16, Math.max(1, elapsed));
                if (elapsed >= 16) {
                    com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldELocked = true;
                    com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldETicks = 0;
                    clientPlayer.stopUsingItem();
                }
            }
            return;
        }
        if (kind == Kind.THOUSAND_FLOATING_DREAMS && level.isClientSide()) {
            return;
        }
        if (!isCharged() || level.isClientSide() || !(level instanceof ServerLevel serverLevel) || !(entity instanceof ServerPlayer player)) return;
        if (ElementalResonanceManager.isOverloaded(player)) {
            player.stopUsingItem();
            return;
        }
        if (kind == Kind.THOUSAND_BLAZING_SUNS) {
            if (!(player.getVehicle() instanceof com.velorise.staves.entity.FlamestriderBikeEntity)) {
                int elapsed = getUseDuration(stack) - count;
                if (elapsed >= 7) {
                    long now = serverLevel.getServer().overworld().getGameTime();
                    if (!ElementalGaugeManager.isMavuikaOnCooldown(player.getUUID(), now)) {
                        ElementalGaugeManager.summonAndMountFlamestrider(player, isNetherite, getCooldownTicks());
                        hurtStaffAndCheckBreak(stack, 1, player, player.getUsedItemHand());
                        player.awardStat(Stats.ITEM_USED.get(this));
                    }
                    player.stopUsingItem();
                } else if (count % 2 == 0) {
                    serverLevel.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0D, player.getZ(), 4, 0.35D, 0.35D, 0.35D, 0.03D);
                }
            }
            return;
        }
        if (kind == Kind.LIGHTNING) {
            int elapsed = 60 - count;
            if (elapsed < 0 || elapsed % 5 != 0) return;
            fireChanneledLightning(serverLevel, player, elapsed);
            if (elapsed % 20 == 0) {
                InteractionHand usedHand = player.getUsedItemHand();
                hurtStaffAndCheckBreak(stack, 1, player, usedHand);
            }
            return;
        }
        if (kind == Kind.GUARDIAN) {
            int elapsed = 120 - count;
            if (elapsed < 0) return;
            boolean instant = player.getPersistentData().getBoolean("VeloriseGuardianInstant");
            if (!instant && elapsed < 60) {
                // 3.0s converging Hydro vortex wind-up audio when no Sourcewater Droplets were absorbed
                if (elapsed % 6 == 0) {
                    serverLevel.playSound(null, player.blockPosition(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.PLAYERS, 0.70F, 0.95F + elapsed * 0.01F);
                    serverLevel.playSound(null, player.blockPosition(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS, 0.55F, 1.15F);
                }
                return;
            }
            int beamElapsed = instant ? elapsed : (elapsed - 60);
            if (beamElapsed >= 60) {
                player.stopUsingItem();
                return;
            }
            // Drain 8% Max HP every 0.5s (10 ticks), up to 6 times (48% Max HP over 3s); automatically stops at <= 50% Max HP
            if (beamElapsed % 10 == 0 && !player.isCreative()) {
                float maxHp = Math.max(1.0F, player.getMaxHealth());
                float halfHp = maxHp * 0.50F;
                if (player.getHealth() > halfHp) {
                    float drainAmount = maxHp * 0.08F;
                    float newHp = Math.max(halfHp, player.getHealth() - drainAmount);
                    float actualDrained = player.getHealth() - newHp;
                    if (actualDrained > 0.0F) {
                        ElementalGaugeManager.drainHealthSilently(player, newHp);
                        ElementalGaugeManager.recordFurinaHpFluctuation(serverLevel, player, actualDrained / maxHp);
                    }
                }
            }
            if (beamElapsed % 2 == 0) {
                spawnGuardianTorrentVisualsAndAudio(player, beamElapsed);
            }
            if (beamElapsed % 8 == 0) {
                fireGuardian(player);
            }
            if (beamElapsed == 0 || beamElapsed == 24 || beamElapsed == 48) {
                InteractionHand usedHand = player.getUsedItemHand();
                hurtStaffAndCheckBreak(stack, 1, player, usedHand);
            }
            return;
        }
        if (kind == Kind.VORTEX) {
            int elapsed = 30 - count;
            if (count % 2 == 0) {
                serverLevel.sendParticles(ParticleTypes.WAX_ON,
                        player.getX(), player.getY() + 1.0D, player.getZ(),
                        4, 0.45D, 0.5D, 0.45D, 0.02D);
            }
            if (elapsed == 10 || elapsed == 20) {
                serverLevel.playSound(null, player.blockPosition(), SoundEvents.BASALT_STEP, SoundSource.PLAYERS, 0.65F, 0.75F + (elapsed * 0.01F));
            }
            return;
        }
        if (kind == Kind.DAYBREAK) {
            if (count % 2 == 0) {
                serverLevel.sendParticles(ParticleTypes.CLOUD,
                        player.getX(), player.getY() + 1.0D, player.getZ(),
                        3, 0.4D, 0.4D, 0.4D, 0.03D);
            }
            return;
        }
        if (kind == Kind.THOUSAND_FLOATING_DREAMS) {
            int elapsed = 72000 - count;
            com.velorise.staves.element.NahidaManager.onHoldUseTick(serverLevel, player, stack, elapsed, isNetherite);
            if (elapsed >= 100) {
                player.stopUsingItem();
            }
            return;
        }
        if (kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
            int elapsed = 72000 - count;
            if (elapsed == 16) {
                if (!player.getCooldowns().isOnCooldown(this)) {
                    com.velorise.staves.element.TsaritsaManager.performHoldE(player);
                    hurtStaffAndCheckBreak(stack, 1, player, player.getUsedItemHand());
                    ElementalResonanceManager.applyCooldown(player, this, getTsaritsaCooldownTicks(true));
                    player.awardStat(Stats.ITEM_USED.get(this));
                }
                player.stopUsingItem();
            } else if (elapsed < 16 && count % 3 == 0) {
                serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 1.1D, player.getZ(), 3, 0.35D, 0.35D, 0.35D, 0.02D);
            }
            return;
        }
        if (kind == Kind.GHASTFIRE) {
            int elapsed = 72000 - count;
            if (elapsed == 30) {
                serverLevel.playSound(null, player.blockPosition(), SoundEvents.GHAST_WARN, SoundSource.PLAYERS, 0.95F, 0.95F);
            }
            return;
        }
        if (kind == Kind.DAYBREAK) {
            int elapsed = getUseDuration(stack) - count;
            if (elapsed == 10) {
                serverLevel.playSound(null, player.blockPosition(), VeloriseStavesMod.WIND_CHARGE_THROW_SOUND.get(), SoundSource.PLAYERS, 0.55F, 1.30F);
            } else if (elapsed == 20) {
                serverLevel.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 1.55F);
                Vec3 fwd = player.getLookAngle().normalize();
                Vec3 p = player.getEyePosition().add(fwd.scale(0.85D));
                serverLevel.sendParticles(ParticleTypes.POOF, p.x, p.y, p.z, 3, 0.08D, 0.08D, 0.08D, 0.02D);
            }
            if (count % 3 == 0) {
                Vec3 fwd = player.getLookAngle().normalize();
                Vec3 p = player.getEyePosition().add(fwd.scale(0.8D));
                serverLevel.sendParticles(ParticleTypes.CLOUD, p.x, p.y - 0.1D, p.z, 2, 0.18D, 0.18D, 0.18D, 0.02D);
            }
            return;
        }
        if (count % 5 != 0) return;
        Vec3 eye = entity.getEyePosition();
        serverLevel.sendParticles(ParticleTypes.SCULK_CHARGE_POP, eye.x, eye.y, eye.z, 2, 0.18D, 0.18D, 0.18D, 0.02D);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (kind == Kind.OMNI) {
            ArcaneStaffItem delegated = getOmniAbsorbedStaff(stack, getOmniActiveElement(stack));
            if (delegated != null && delegated.kind() != Kind.OMNI) {
                ItemStack res = delegated.finishUsingItem(stack, level, entity);
                if (!level.isClientSide() && entity instanceof ServerPlayer sp) {
                    int omniCd = delegated.getCooldownTicks();
                    if (delegated.kind() == Kind.ECHO) {
                        int bonusTicks = sp.getPersistentData().getInt("VeloriseLastEchoResonanceBonusTicks");
                        sp.getPersistentData().remove("VeloriseLastEchoResonanceBonusTicks");
                        omniCd = Math.max(20, omniCd - bonusTicks);
                    }
                    ElementalResonanceManager.applyOmniModeCooldown(sp, stack, omniCd);
                }
                return res;
            }
        }
        if (!isCharged() || level.isClientSide() || !(entity instanceof ServerPlayer player)) return stack;
        if (kind == Kind.LIGHTNING) {
            finishLightningStorm(player);
            return stack;
        }
        if (kind == Kind.GUARDIAN) {
            finishGuardianBeam(player);
            return stack;
        }
        if (ElementalResonanceManager.isOverloaded(player)) return stack;
        if (kind == Kind.SPLENDOR) {
            SPLENDOR_SWITCHED_THIS_HOLD.remove(player.getUUID());
            return stack;
        }
        if (kind == Kind.THOUSAND_BLAZING_SUNS) {
            return stack;
        }
        if (kind == Kind.VORTEX) {
            InteractionHand usedHand = player.getUsedItemHand();
            if (!player.getCooldowns().isOnCooldown(this) && castVortexVanquisher(player, true)) {
                hurtStaffAndCheckBreak(stack, 1, player, usedHand);
                ElementalResonanceManager.applyCooldown(player, this, getVortexCooldownTicks(true));
                player.awardStat(Stats.ITEM_USED.get(this));
                player.swing(usedHand, true);
            }
            return stack;
        }
        if (kind == Kind.DAYBREAK || kind == Kind.THOUSAND_FLOATING_DREAMS || kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
            if (kind == Kind.DAYBREAK) com.velorise.staves.element.VentiManager.cancelIdle(player);
            if (kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) com.velorise.staves.element.TsaritsaManager.cancelIdle(player);
            return stack;
        }
        if (kind == Kind.GHASTFIRE) {
            InteractionHand usedHand = player.getUsedItemHand();
            shootGhastfire(player);
            hurtStaffAndCheckBreak(stack, 1, player, usedHand);
            ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
            player.awardStat(Stats.ITEM_USED.get(this));
            return stack;
        }
        InteractionHand usedHand = player.getUsedItemHand();
        fireEcho(player);
        hurtStaffAndCheckBreak(stack, 1, player, usedHand);
        ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
        player.awardStat(Stats.ITEM_USED.get(this));
        return stack;
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (kind == Kind.OMNI) {
            ArcaneStaffItem delegated = getOmniAbsorbedStaff(stack, getOmniActiveElement(stack));
            if (delegated != null && delegated.kind() != Kind.OMNI) {
                delegated.releaseUsing(stack, level, entity, timeLeft);
                if (!level.isClientSide() && entity instanceof ServerPlayer sp && sp.getCooldowns().isOnCooldown(delegated)) {
                    int rem = switch (delegated.kind()) {
                        case VORTEX -> delegated.getVortexCooldownTicks((delegated.getUseDuration(stack) - timeLeft) >= 28 || sp.isShiftKeyDown());
                        case DAYBREAK -> delegated.getDaybreakCooldownTicks(false);
                        case TSARITSA_BOW, TSARITSA_SPEAR -> delegated.getTsaritsaCooldownTicks(false);
                        default -> delegated.getCooldownTicks();
                    };
                    ElementalResonanceManager.applyOmniModeCooldown(sp, stack, rem);
                }
                return;
            }
        }
        if (level.isClientSide()) {
            if ((kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) && entity instanceof Player) {
                com.velorise.staves.client.ClientAuraTracker.localTsaritsaHoldETicks = 0;
            }
            return;
        }
        if (!level.isClientSide() && entity instanceof ServerPlayer player) {
            if (kind == Kind.LIGHTNING) {
                finishLightningStorm(player);
            } else if (kind == Kind.GUARDIAN) {
                int elapsed = 120 - timeLeft;
                boolean instant = player.getPersistentData().getBoolean("VeloriseGuardianInstant");
                if (!instant && elapsed < 60 && !ElementalResonanceManager.isOverloaded(player) && !player.getCooldowns().isOnCooldown(this)) {
                    ACTIVE_CHANNELING.remove(player.getUUID());
                    player.getPersistentData().remove("VeloriseGuardianInstant");
                    setGuardianInstant(stack, false);
                    InteractionHand usedHand = player.getUsedItemHand();
                    shootGuardianOrb(player);
                    hurtStaffAndCheckBreak(stack, 1, player, usedHand);
                    int tapCd = Math.max(1, (int) Math.round(2.0D * 20.0D * StavesConfig.getCooldownMultiplier()));
                    ElementalResonanceManager.applyCooldown(player, this, tapCd);
                    player.awardStat(Stats.ITEM_USED.get(this));
                } else {
                    finishGuardianBeam(player);
                }
            } else if (kind == Kind.SPLENDOR) {
                boolean alreadySwitched = Boolean.TRUE.equals(SPLENDOR_SWITCHED_THIS_HOLD.remove(player.getUUID()));
                int elapsed = this.getUseDuration(stack) - timeLeft;
                if (alreadySwitched) {
                    SPLENDOR_LAST_SWITCH_TIME.put(player.getUUID(), level.getGameTime());
                } else if (elapsed >= 10 || player.isShiftKeyDown()) {
                    long now = level.getGameTime();
                    long lastSwitch = SPLENDOR_LAST_SWITCH_TIME.getOrDefault(player.getUUID(), -100L);
                    if (now < lastSwitch || now - lastSwitch >= SPLENDOR_SWITCH_COOLDOWN_TICKS) {
                        SPLENDOR_LAST_SWITCH_TIME.put(player.getUUID(), now);
                        switchSplendorArkhe(player, stack);
                    }
                } else if (!ElementalResonanceManager.isOverloaded(player) && !player.getCooldowns().isOnCooldown(this)) {
                    InteractionHand usedHand = player.getUsedItemHand();
                    if (castSplendorSummon(player, stack)) {
                        hurtStaffAndCheckBreak(stack, 1, player, usedHand);
                        ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
                        player.awardStat(Stats.ITEM_USED.get(this));
                        player.swing(usedHand, true);
                    }
                }
            } else if (kind == Kind.THOUSAND_BLAZING_SUNS) {
                if (!(player.getVehicle() instanceof com.velorise.staves.entity.FlamestriderBikeEntity)
                        && !ElementalResonanceManager.isOverloaded(player)) {
                    long now = player.serverLevel().getServer().overworld().getGameTime();
                    if (ElementalGaugeManager.isMavuikaAuraActive(player.getUUID(), now)) {
                        ElementalGaugeManager.summonAndMountFlamestrider(player, isNetherite, getCooldownTicks());
                    } else if (!ElementalGaugeManager.isMavuikaOnCooldown(player.getUUID(), now)) {
                        ElementalGaugeManager.activateMavuikaSunAura(player, isNetherite, getCooldownTicks());
                        hurtStaffAndCheckBreak(stack, 1, player, player.getUsedItemHand());
                        player.awardStat(Stats.ITEM_USED.get(this));
                    }
                }
            } else if (kind == Kind.VORTEX) {
                if (!ElementalResonanceManager.isOverloaded(player) && !player.getCooldowns().isOnCooldown(this)) {
                    int elapsed = this.getUseDuration(stack) - timeLeft;
                    boolean holdShield = elapsed >= 28 || player.isShiftKeyDown();
                    InteractionHand usedHand = player.getUsedItemHand();
                    if (castVortexVanquisher(player, holdShield)) {
                        hurtStaffAndCheckBreak(stack, 1, player, usedHand);
                        ElementalResonanceManager.applyCooldown(player, this, getVortexCooldownTicks(holdShield));
                        player.awardStat(Stats.ITEM_USED.get(this));
                        player.swing(usedHand, true);
                    }
                }
            } else if (kind == Kind.DAYBREAK) {
                if (!ElementalResonanceManager.isOverloaded(player) && !player.getCooldowns().isOnCooldown(this)) {
                    int elapsed = Math.max(0, this.getUseDuration(stack) - timeLeft);
                    float charge01 = net.minecraft.util.Mth.clamp(elapsed / 20.0F, 0.15F, 1.0F);
                    InteractionHand usedHand = player.getUsedItemHand();
                    if (shootDaybreakBreeze(player, charge01)) {
                        hurtStaffAndCheckBreak(stack, 1, player, usedHand);
                        ElementalResonanceManager.applyCooldown(player, this, getDaybreakCooldownTicks(false));
                        player.awardStat(Stats.ITEM_USED.get(this));
                        player.swing(usedHand, true);
                    }
                }
            } else if (kind == Kind.THOUSAND_FLOATING_DREAMS) {
                int elapsed = Math.max(0, 72000 - timeLeft);
                com.velorise.staves.element.NahidaManager.onReleaseHoldUse(player, stack, elapsed, isNetherite, this);
            } else if (kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
                int elapsed = Math.max(0, 72000 - timeLeft);
                if (elapsed < 16 && !ElementalResonanceManager.isOverloaded(player) && !player.getCooldowns().isOnCooldown(this)) {
                    com.velorise.staves.element.TsaritsaManager.performTapE(player);
                    hurtStaffAndCheckBreak(stack, 1, player, player.getUsedItemHand());
                    ElementalResonanceManager.applyCooldown(player, this, getTsaritsaCooldownTicks(false));
                    player.awardStat(Stats.ITEM_USED.get(this));
                }
            }
        }
    }

    private void finishLightningStorm(ServerPlayer player) {
        ACTIVE_CHANNELING.remove(player.getUUID());
        ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
        player.awardStat(Stats.ITEM_USED.get(this));
    }

    private void finishGuardianBeam(ServerPlayer player) {
        ACTIVE_CHANNELING.remove(player.getUUID());
        player.getPersistentData().remove("VeloriseGuardianInstant");
        ElementalResonanceManager.applyCooldown(player, this, getCooldownTicks());
        player.awardStat(Stats.ITEM_USED.get(this));
    }

    public boolean triggerDragonfireOrbFromLeftClick(ServerPlayer player) {
        return shootDragonfire(player);
    }

    public boolean triggerShulkerFromLeftClick(ServerPlayer player, ItemStack mainStack) {
        if (player == null || mainStack.isEmpty()) return false;
        boolean isOmni = (this.kind == Kind.OMNI);
        if (isOmni ? player.getCooldowns().isOnCooldown(mainStack.getItem())
                : ElementalResonanceManager.isShulkerShootOnCooldown(player)) {
            return false;
        }
        ArcaneStaffItem shulkerStaff = isOmni
                ? getAbsorbedStaffForElement(mainStack, Element.ELECTRO)
                : this;
        if (shulkerStaff == null || shulkerStaff.kind != Kind.SHULKER) return false;
        if (!isOmni && prepareBurst(player, burstShotsTag(), burstLastTag(), burstSlotTag(), BURST_RESET_TICKS)) {
            return false;
        }
        boolean shouldConsumeDurability = isOmni || isFirstBurstShot(player, burstShotsTag());
        if (!shulkerStaff.shootShulker(player)) return false;
        if (shouldConsumeDurability) {
            hurtStaffAndCheckBreak(mainStack, 1, player, InteractionHand.MAIN_HAND);
        }
        if (isOmni) {
            int cdTicks = Math.max(10, shulkerStaff.getCooldownTicks() / 3);
            ElementalResonanceManager.applyOmniModeCooldown(player, mainStack, cdTicks);
        } else {
            advanceBurst(player, burstShotsTag(), burstLastTag(), burstSlotTag(), maxBurstShots(), getCooldownTicks());
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        player.swing(InteractionHand.MAIN_HAND, true);
        return true;
    }

    private boolean isThirdBurstShot(ServerPlayer player) {
        if (player == null) return false;
        String tagShots = burstShotsTag();
        if (!tagShots.isEmpty() && (player.getMainHandItem().getItem() == this || player.getOffhandItem().getItem() == this)) {
            return player.getPersistentData().getInt(tagShots) >= maxBurstShots() - 1;
        }
        String omniKey = "OmniFinaleShots_" + kind.name();
        String omniLastKey = "OmniFinaleLast_" + kind.name();
        long now = player.level().getGameTime();
        long last = player.getPersistentData().getLong(omniLastKey);
        int shots = (now - last > BURST_RESET_TICKS) ? 0 : player.getPersistentData().getInt(omniKey);
        player.getPersistentData().putLong(omniLastKey, now);
        if (shots >= maxBurstShots() - 1) {
            player.getPersistentData().putInt(omniKey, 0);
            return true;
        }
        player.getPersistentData().putInt(omniKey, shots + 1);
        return false;
    }

    private boolean shootDragonfire(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        DragonFireball projectile = EntityType.DRAGON_FIREBALL.create(level);
        if (projectile == null) return false;
        prepareProjectile(projectile, player, isNetherite ? "netherite_dragonfire" : "dragonfire", 32.0D, 1.35F);
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.PLAYERS, 0.9F, 1.0F);
        return true;
    }

    private boolean shootGhastfire(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        LargeFireball projectile = EntityType.FIREBALL.create(level);
        if (projectile == null) return false;
        prepareProjectile(projectile, player, isNetherite ? "netherite_ghastfire" : "ghastfire", 36.0D, 1.2F);
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), SoundEvents.GHAST_SHOOT, SoundSource.PLAYERS, 0.9F, 1.0F);
        return true;
    }

    private boolean shootInferno(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        SmallFireball projectile = EntityType.SMALL_FIREBALL.create(level);
        if (projectile == null) return false;
        prepareProjectile(projectile, player, isNetherite ? "netherite_inferno" : "inferno", 30.0D, 1.5F);
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.9F, 1.0F);
        return true;
    }

    private boolean shootWither(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        WitherSkull projectile = EntityType.WITHER_SKULL.create(level);
        if (projectile == null) return false;
        prepareProjectile(projectile, player, isNetherite ? "netherite_wither" : "wither", 32.0D, 1.35F);
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.85F, 1.15F);
        return true;
    }

    /**
     * Fires 1 smart A* homing Shulker Bullet per left-click (2-shot sequential burst / double-tap).
     */
    private boolean shootShulker(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        double range = 30.0D;
        LivingEntity target = findShulkerAimTarget(player, range, 2.0D);
        String kindTag = isNetherite ? "netherite_shulker" : "shulker";
        Vec3 direction = player.getLookAngle().normalize();
        Vec3 spawnPos = player.getEyePosition().add(direction.scale(0.8D));
        ShulkerBullet projectile = new ShulkerBullet(EntityType.SHULKER_BULLET, level);
        boolean finale = isThirdBurstShot(player);
        prepareProjectile(projectile, player, kindTag, range, finale ? 0.85F : 0.68F, direction);
        projectile.setPos(spawnPos.x, spawnPos.y - 0.1D, spawnPos.z);
        if (target != null) {
            projectile.getPersistentData().putUUID("VeloriseShulkerTarget", target.getUUID());
            Vec3 toTarget = target.getBoundingBox().getCenter().subtract(projectile.position());
            if (toTarget.lengthSqr() > 1.0E-4D) {
                projectile.setDeltaMovement(toTarget.normalize().scale(finale ? 0.85D : 0.68D));
            }
        }
        if (finale) {
            projectile.addTag("velorise_staves:finale_shot");
            level.sendParticles(ParticleTypes.END_ROD, spawnPos.x, spawnPos.y, spawnPos.z, 10, 0.15D, 0.15D, 0.15D, 0.04D);
        }
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), SoundEvents.SHULKER_SHOOT, SoundSource.PLAYERS, 0.8F, 1.15F);
        return true;
    }

    public static @Nullable LivingEntity findShulkerAimTarget(Player player, double range, double beamRadius) {
        if (player == null || player.level() == null) return null;
        Vec3 start = player.getEyePosition();
        Vec3 direction = player.getLookAngle().normalize();
        AABB search = player.getBoundingBox().expandTowards(direction.scale(range)).inflate(beamRadius + 2.0D);
        return player.level().getEntitiesOfClass(LivingEntity.class, search,
                target -> target.isAlive()
                        && target != player
                        && !target.isSpectator()
                        && !player.isAlliedTo(target)
                        && !(target instanceof net.minecraft.world.entity.npc.AbstractVillager)
                        && !(target instanceof Player p && p.isCreative())
                        && player.hasLineOfSight(target))
            .stream()
            .filter(target -> distanceFromRay(start, direction, target.getBoundingBox().getCenter(), range)
                <= beamRadius + target.getBbWidth() * 0.5D)
            .min(Comparator.comparingDouble(target -> distanceFromRay(start, direction, target.getBoundingBox().getCenter(), range)
                + projection(start, direction, target.getBoundingBox().getCenter()) * 0.08D))
            .orElse(null);
    }

    private boolean shootGuardianOrb(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Snowball projectile = EntityType.SNOWBALL.create(level);
        if (projectile == null) return false;
        projectile.setItem(new ItemStack(VeloriseStavesMod.HYDRO_ELEMENT.get()));
        String tag = isNetherite ? "netherite_guardian_orb" : "guardian_orb";
        prepareProjectile(projectile, player, tag, isNetherite ? 28.0D : 24.0D, 1.5F);
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS, 0.85F, 1.35F);
        return true;
    }

    private boolean shootSnowball(ServerPlayer player, String kind, float velocity) {
        ServerLevel level = (ServerLevel) player.level();
        Snowball projectile = EntityType.SNOWBALL.create(level);
        if (projectile == null) return false;
        String tag = isNetherite ? "netherite_" + kind : kind;
        prepareProjectile(projectile, player, tag, 28.0D, velocity);
        level.addFreshEntity(projectile);
        SoundEvent sound = "web".equals(kind) ? SoundEvents.SPIDER_AMBIENT : SoundEvents.SNOW_GOLEM_SHOOT;
        float pitch = "web".equals(kind) ? 1.45F : 1.1F;
        level.playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 0.7F, pitch);
        return true;
    }

    private boolean shootWind(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        WindChargeEntity projectile = new WindChargeEntity(level, player);
        String tag = isNetherite ? "netherite_wind" : "wind";
        prepareProjectile(projectile, player, tag, 28.0D, 1.6F);
        level.addFreshEntity(projectile);
        level.playSound(null, player.blockPosition(), VeloriseStavesMod.WIND_CHARGE_THROW_SOUND.get(), SoundSource.PLAYERS, 0.9F, 1.0F);
        return true;
    }

    private boolean shootDaybreakBreeze(ServerPlayer player, float charge01) {
        return shootDaybreakBreeze(player, charge01, false);
    }

    private boolean shootDaybreakBreeze(ServerPlayer player, float charge01, boolean isSkillE) {
        ServerLevel level = (ServerLevel) player.level();
        float c = net.minecraft.util.Mth.clamp(charge01, 0.15F, 1.0F);
        String tag = isNetherite ? "netherite_daybreak" : "daybreak";
        spawnDaybreakWindCharge(level, player, tag, 0.0F, false, c, isSkillE);
        if (isNetherite) {
            spawnDaybreakWindCharge(level, player, tag, -14.0F, true, c, isSkillE);
            spawnDaybreakWindCharge(level, player, tag, 14.0F, true, c, isSkillE);
        }
        if (isSkillE) {
            com.velorise.staves.network.ModNetwork.sendStaffAnimation(player, com.velorise.staves.client.ClientAuraTracker.ANIM_VENTI_SKILL_E);
        }
        level.playSound(null, player.blockPosition(), VeloriseStavesMod.WIND_CHARGE_THROW_SOUND.get(), SoundSource.PLAYERS, 0.95F, (isNetherite ? 1.12F : 1.0F) + 0.18F * c);
        level.playSound(null, player.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, c >= 0.85F ? 0.55F : 0.40F, c >= 0.85F ? 1.35F : 1.20F);

        if (c < 0.50F) {
            com.velorise.staves.network.ModNetwork.sendStaffAnimation(player, com.velorise.staves.client.ClientAuraTracker.ANIM_TSARITSA_BOW_NA);
        }
        return true;
    }

    private void spawnDaybreakWindCharge(ServerLevel level, ServerPlayer player, String tag, float yawOffsetDeg, boolean sideBolt, float charge01) {
        spawnDaybreakWindCharge(level, player, tag, yawOffsetDeg, sideBolt, charge01, false);
    }

    private void spawnDaybreakWindCharge(ServerLevel level, ServerPlayer player, String tag, float yawOffsetDeg, boolean sideBolt, float charge01, boolean isSkillE) {
        float c = net.minecraft.util.Mth.clamp(charge01, 0.15F, 1.0F);
        float vel = 0.90F + 1.30F * c;
        double range = 20.0D + 16.0D * c;
        WindChargeEntity projectile = new WindChargeEntity(level, player);
        prepareProjectile(projectile, player, tag, range, vel);
        if (Math.abs(yawOffsetDeg) > 0.01F) {
            Vec3 dir = Vec3.directionFromRotation(player.getXRot(), player.getYRot() + yawOffsetDeg);
            projectile.shoot(dir.x, dir.y, dir.z, vel, 0.0F);
        }
        projectile.getPersistentData().putFloat("VeloriseDaybreakCharge", c);
        if (sideBolt) {
            projectile.getPersistentData().putBoolean("VeloriseDaybreakSideBolt", true);
        }
        if (isSkillE) {
            projectile.getPersistentData().putBoolean("VeloriseDaybreakSkillE", true);
        }
        level.addFreshEntity(projectile);
    }

    private boolean castDaybreakVortex(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 maxEnd = eye.add(look.scale(10.0D));
        BlockHitResult hit = level.clip(new ClipContext(eye, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 center = hit.getType() == HitResult.Type.BLOCK
                ? hit.getLocation().add(0.0D, 0.8D, 0.0D)
                : eye.add(look.scale(7.5D));
        ElementalGaugeManager.summonDaybreakVortex(player, center, isNetherite);
        if (isNetherite) {
            spawnDaybreakWindCharge(level, player, "netherite_daybreak", -14.0F, true, 1.0F);
            spawnDaybreakWindCharge(level, player, "netherite_daybreak", 14.0F, true, 1.0F);
        }
        return true;
    }

    private static final java.util.Map<java.util.UUID, Long> LAST_DAYBREAK_SHOT = new java.util.concurrent.ConcurrentHashMap<>();

    public static void performDaybreakLeftClickShot(ServerPlayer player, float charge01) {
        if (player == null || !player.isAlive() || ElementalResonanceManager.checkAndNotifyOverloaded(player) || ElementalResonanceManager.isOnSwapCooldown(player)) return;
        long now = player.level().getGameTime();
        long last = LAST_DAYBREAK_SHOT.getOrDefault(player.getUUID(), 0L);
        if (now >= last && now - last < 6L) return;
        LAST_DAYBREAK_SHOT.put(player.getUUID(), now);
        ItemStack stack = player.getMainHandItem();
        if (getEffectiveKind(stack) != Kind.DAYBREAK) {
            return;
        }
        if (!(stack.getItem() instanceof ArcaneStaffItem heldStaff)) return;
        ArcaneStaffItem daybreakStaff = heldStaff.kind() == Kind.OMNI
                ? getOmniAbsorbedStaff(stack, Element.ANEMO)
                : heldStaff;
        if (daybreakStaff == null) return;
        if (daybreakStaff.shootDaybreakBreeze(player, charge01)) {
            hurtStaffAndCheckBreak(stack, 1, player, InteractionHand.MAIN_HAND);
            player.awardStat(Stats.ITEM_USED.get(heldStaff));
        }
    }

    private boolean shootOmniTrident(ServerPlayer player, ItemStack omniStack, boolean isNetherite) {
        ServerLevel level = (ServerLevel) player.level();
        net.minecraft.world.entity.projectile.ThrownTrident trident =
                new net.minecraft.world.entity.projectile.ThrownTrident(level, player, new ItemStack(Items.TRIDENT));
        trident.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.CREATIVE_ONLY;
        String tag = isNetherite ? "netherite_omni_trident" : "omni_trident";
        trident.getPersistentData().putString(ArcaneStaffEvents.TAG_KIND, tag);
        Vec3 dir = player.getLookAngle().normalize();
        trident.shoot(dir.x, dir.y, dir.z, 2.5F, 0.0F);
        ArcaneStaffEvents.markRange(trident, player.position(), 32.0D);
        level.addFreshEntity(trident);
        level.playSound(null, player.blockPosition(), SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 1.0F, 1.0F);
        return true;
    }

    public boolean triggerDaybreakVortexFromKey(ServerPlayer player, ItemStack stack) {
        if (kind != Kind.DAYBREAK || ElementalResonanceManager.isOverloaded(player)) {
            return false;
        }
        InteractionHand hand = player.getOffhandItem() == stack ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        hurtStaffAndCheckBreak(stack, 2, player, hand);
        player.awardStat(Stats.ITEM_USED.get(this));
        com.velorise.staves.element.ArchonUltiManager.scheduleBurstAction(player, 38, () -> {
            if (player.isAlive()) {
                castDaybreakVortex(player);
                com.velorise.staves.advancement.ModAdvancements.trigger(player, com.velorise.staves.advancement.ModAdvancements.EVENT_MUST_BE_THE_STORM);
            }
        });
        return true;
    }

    public static float getOmniInheritedBaseDamage(@Nullable ItemStack stack, boolean isNetherite) {
        if (stack == null || stack.isEmpty()) {
            return StavesConfig.getStaffBaseDamage(Kind.OMNI, isNetherite);
        }
        float sum = 0.0F;
        for (Element el : Element.values()) {
            ArcaneStaffItem absorbed = getOmniAbsorbedStaff(stack, el);
            if (absorbed != null) {
                sum += StavesConfig.getStaffBaseDamage(absorbed.kind(), isNetherite);
            } else {
                sum += (isNetherite ? 10.0F : 9.0F);
            }
        }
        return Math.max(9.5F, sum / 2.0F);
    }

    private boolean shootOmni(ServerPlayer player, ItemStack stack) {
        ServerLevel level = (ServerLevel) player.level();
        int mode = getOmniModeIndex(stack);
        OmniOrbEntity orb = new OmniOrbEntity(VeloriseStavesMod.OMNI_ORB.get(), level, player, isNetherite, mode);
        orb.setBaseDamage(getOmniInheritedBaseDamage(stack, isNetherite));
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawn = player.getEyePosition().add(look.scale(0.65D));
        orb.setPos(spawn.x, spawn.y - 0.1D, spawn.z);
        orb.shoot(look.x, look.y, look.z, isNetherite ? 2.1F : 1.85F, 0.0F);
        level.addFreshEntity(orb);
        level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, isNetherite ? 1.35F : 1.15F);
        return true;
    }

    private static void prepareProjectile(Projectile projectile, ServerPlayer player, String kind, double range, float velocity) {
        prepareProjectile(projectile, player, kind, range, velocity, player.getLookAngle());
    }

    private static void prepareProjectile(Projectile projectile, ServerPlayer player, String kind, double range, float velocity, Vec3 direction) {
        Vec3 shot = direction.normalize();
        projectile.setOwner(player);
        projectile.setPos(player.getX(), player.getEyeY() - 0.1D, player.getZ());
        projectile.shoot(shot.x, shot.y, shot.z, velocity, 0.0F);
        projectile.getPersistentData().putString(ArcaneStaffEvents.TAG_KIND, kind);
        ArcaneStaffEvents.markRange(projectile, player.position(), range);
    }

    private boolean castFangs(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 direction = player.getLookAngle();
        Vec3 flat = new Vec3(direction.x, 0.0D, direction.z);
        if (flat.lengthSqr() < 0.001D) flat = new Vec3(0.0D, 0.0D, 1.0D);
        flat = flat.normalize();
        int count = isNetherite ? 13 : 9;
        float yaw = (float)Math.atan2(flat.z, flat.x);

        for (int i = 0; i < count; i++) {
            double distance = 1.5D + i * 1.5D;
            double x = player.getX() + flat.x * distance;
            double z = player.getZ() + flat.z * distance;
            double y = findGroundY(level, x, player.getY(), z);
            EvokerFangs fangs = new EvokerFangs(level, x, y, z, yaw, i * 2, player);
            fangs.addTag("velorise_staves:geo_fangs");
            if (isNetherite) {
                fangs.addTag("velorise_staves:netherite_geo_fangs");
            }
            level.addFreshEntity(fangs);
        }
        boolean castUnderFeet = player.getXRot() >= 50.0F;
        double rawX;
        double rawZ;
        if (castUnderFeet) {
            rawX = player.getX();
            rawZ = player.getZ();
        } else {
            double firstX = player.getX() + flat.x * 1.5D;
            double firstZ = player.getZ() + flat.z * 1.5D;
            rawX = Math.floor(firstX) + 0.5D;
            rawZ = Math.floor(firstZ) + 0.5D;
        }
        ConstructLanding fangLanding = resolveConstructLanding(level, rawX, player.getY(), rawZ);
        double constructX = fangLanding.x();
        double constructY = fangLanding.y();
        double constructZ = fangLanding.z();
        com.velorise.staves.entity.GeoFangPillarEntity.enforceMaxConstructsForOwner(
                level, com.velorise.staves.VeloriseStavesMod.GEO_FANG_PILLAR.get(), player.getUUID(),
                false, isNetherite ? 2 : 1);
        com.velorise.staves.entity.GeoFangPillarEntity construct =
                new com.velorise.staves.entity.GeoFangPillarEntity(
                        com.velorise.staves.VeloriseStavesMod.GEO_FANG_PILLAR.get(),
                        level,
                        constructX, constructY, constructZ,
                        (float) Math.toDegrees(yaw),
                        player,
                        isNetherite
                );
        level.addFreshEntity(construct);
        if (castUnderFeet) {
            construct.liftEntityOntoPillar(player);
        }
        if (fangLanding.stackedOnConstruct()) {
            com.velorise.staves.advancement.ModAdvancements.trigger(
                    player, com.velorise.staves.advancement.ModAdvancements.EVENT_GEO_ARCHITECT);
        }
        com.velorise.staves.advancement.ModAdvancements.trigger(
                player, com.velorise.staves.advancement.ModAdvancements.EVENT_GEO_FANG_PILLAR);
        level.playSound(null, player.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0F, 1.0F);
        return true;
    }

    private boolean castVortexVanquisher(ServerPlayer player) {
        return castVortexVanquisher(player, player.isShiftKeyDown());
    }

    private boolean castVortexVanquisher(ServerPlayer player, boolean holdJadeShield) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 direction = player.getLookAngle();
        Vec3 flat = new Vec3(direction.x, 0.0D, direction.z);
        if (flat.lengthSqr() < 0.001D) flat = new Vec3(0.0D, 0.0D, 1.0D);
        flat = flat.normalize();
        float yaw = (float) Math.atan2(flat.z, flat.x);

        int maxConstructs = com.velorise.staves.entity.GeoFangPillarEntity.MAX_CONSTRUCTS_PER_OWNER;
        int currentConstructs = com.velorise.staves.entity.GeoFangPillarEntity.countActiveConstructsForOwner(
                level, com.velorise.staves.VeloriseStavesMod.GEO_FANG_PILLAR.get(), player.getUUID());
        int maxSteles = isNetherite ? 2 : 1;
        int currentSteles = com.velorise.staves.entity.GeoFangPillarEntity.countActiveStelesForOwner(
                level, com.velorise.staves.VeloriseStavesMod.GEO_FANG_PILLAR.get(), player.getUUID());

        // Genshin Dominus Lapidis (C0 = 1 stele, Netherite C1 = 2 steles) + Global Geo Construct Cap (3):
        boolean shouldSpawnStele = !holdJadeShield || (currentConstructs < maxConstructs && currentSteles < maxSteles);
        boolean castUnderFeet = !holdJadeShield && player.getXRot() >= 50.0F;

        double steleX = player.getX() + flat.x * 2.5D;
        double steleZ = player.getZ() + flat.z * 2.5D;
        double steleY = player.getY();
        boolean stackedOnConstruct = false;

        if (shouldSpawnStele) {
            net.minecraft.core.Direction attachDir = net.minecraft.core.Direction.UP;
            if (castUnderFeet) {
                ConstructLanding landing = resolveConstructLanding(level, player.getX(), player.getY(), player.getZ());
                steleX = landing.x();
                steleY = landing.y();
                steleZ = landing.z();
                stackedOnConstruct = landing.stackedOnConstruct();
            } else {
                Vec3 eye = player.getEyePosition();
                Vec3 rayEndPos = eye.add(direction.scale(12.0D));
                BlockHitResult bhr = level.clip(new ClipContext(eye, rayEndPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                com.velorise.staves.entity.GeoFangPillarEntity aimedConstruct = findAimedConstruct(level, eye, rayEndPos, bhr);

                if (aimedConstruct != null) {
                    steleX = aimedConstruct.getX();
                    steleZ = aimedConstruct.getZ();
                    steleY = aimedConstruct.getBoundingBox().maxY;
                    stackedOnConstruct = true;
                } else if (bhr.getType() == HitResult.Type.BLOCK) {
                    BlockPos bp = bhr.getBlockPos();
                    net.minecraft.core.Direction face = bhr.getDirection();
                    BlockPos adj = bp.relative(face);
                    if (face.getAxis().isHorizontal() && level.getBlockState(adj).getCollisionShape(level, adj).isEmpty()) {
                        attachDir = face;
                        steleX = bp.getX() + 0.5D + face.getStepX() * 0.5D;
                        steleY = bp.getY() + 0.05D;
                        steleZ = bp.getZ() + 0.5D + face.getStepZ() * 0.5D;
                    } else if (!holdJadeShield) {
                        ConstructLanding landing = resolveConstructLanding(level, bp.getX() + 0.5D, bp.getY() + 1.0D, bp.getZ() + 0.5D);
                        steleX = landing.x();
                        steleY = landing.y();
                        steleZ = landing.z();
                        stackedOnConstruct = landing.stackedOnConstruct();
                    } else {
                        double tx = Math.floor(player.getX() + flat.x * 2.5D) + 0.5D;
                        double tz = Math.floor(player.getZ() + flat.z * 2.5D) + 0.5D;
                        ConstructLanding landing = resolveConstructLanding(level, tx, player.getY(), tz);
                        steleX = landing.x();
                        steleY = landing.y();
                        steleZ = landing.z();
                        stackedOnConstruct = landing.stackedOnConstruct();
                    }
                } else {
                    double tx = Math.floor(player.getX() + flat.x * 2.5D) + 0.5D;
                    double tz = Math.floor(player.getZ() + flat.z * 2.5D) + 0.5D;
                    ConstructLanding landing = resolveConstructLanding(level, tx, player.getY(), tz);
                    steleX = landing.x();
                    steleY = landing.y();
                    steleZ = landing.z();
                    stackedOnConstruct = landing.stackedOnConstruct();
                }
            }

            com.velorise.staves.entity.GeoFangPillarEntity.enforceMaxConstructsForOwner(
                    level, com.velorise.staves.VeloriseStavesMod.GEO_FANG_PILLAR.get(), player.getUUID(),
                    true, isNetherite ? 2 : 1);

            com.velorise.staves.entity.GeoFangPillarEntity stele =
                    new com.velorise.staves.entity.GeoFangPillarEntity(
                            com.velorise.staves.VeloriseStavesMod.GEO_FANG_PILLAR.get(),
                            level,
                            steleX, steleY, steleZ,
                            (float) Math.toDegrees(yaw),
                            player,
                            isNetherite
                    );
            stele.setStoneStele(true);
            stele.setAttachDirection(attachDir);
            stele.setPos(steleX, steleY, steleZ);
            stele.refreshDimensions();
            level.addFreshEntity(stele);
            if (castUnderFeet) {
                stele.liftEntityOntoPillar(player);
            }
            if (stackedOnConstruct) {
                com.velorise.staves.advancement.ModAdvancements.trigger(
                        player, com.velorise.staves.advancement.ModAdvancements.EVENT_GEO_ARCHITECT);
            }
        }

        // Initial Dominus Lapidis Geo shockwave (Basic: 2.0 hearts [4.0 HP] + 1.9% Max HP; Netherite: 1.5x)
        float maxHp = Math.max(20.0F, player.getMaxHealth());
        float vortexScale = StavesConfig.getStaffDamageScale(Kind.VORTEX, isNetherite);
        float baseDmg = 4.0F * vortexScale + maxHp * (isNetherite ? 0.0285F : 0.019F);
        float gaugeU = isNetherite ? 1.5F : 1.0F;
        Vec3 shockCenter = holdJadeShield ? player.position() : new Vec3(steleX, steleY, steleZ);
        AABB box = new AABB(
                shockCenter.x - 4.0D, shockCenter.y - 1.5D, shockCenter.z - 4.0D,
                shockCenter.x + 4.0D, shockCenter.y + 3.0D, shockCenter.z + 4.0D
        );
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator() && e != player && !player.isAlliedTo(e))) {
            ElementalGaugeManager.applyElement(level, target, Element.GEO, gaugeU, player, baseDmg);
        }

        com.velorise.staves.network.ModNetwork.sendStaffAnimation(player, holdJadeShield ? 3 : 4);
        if (holdJadeShield) {
            ElementalGaugeManager.activateJadeShield(player, isNetherite);
            com.velorise.staves.element.ZhongliManager.shatterNearbyOres(level, player, shockCenter, isNetherite);
            level.playSound(null, player.blockPosition(), SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 1.0F, 0.65F);
            level.playSound(null, player.blockPosition(), SoundEvents.DEEPSLATE_TILES_PLACE, SoundSource.PLAYERS, 1.0F, 0.72F);
            level.playSound(null, player.blockPosition(), SoundEvents.BASALT_PLACE, SoundSource.PLAYERS, 0.95F, 0.60F);
            level.playSound(null, player.blockPosition(), SoundEvents.GILDED_BLACKSTONE_STEP, SoundSource.PLAYERS, 0.9F, 0.85F);
        } else {
            com.velorise.staves.element.ZhongliManager.shatterNearbyOres(level, player, shockCenter, isNetherite, 1.0D);
            BlockPos soundPos = BlockPos.containing(steleX, steleY, steleZ);
            level.playSound(null, soundPos, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 0.95F, 0.70F);
            level.playSound(null, soundPos, SoundEvents.DEEPSLATE_BRICKS_PLACE, SoundSource.PLAYERS, 1.0F, 0.75F);
            level.playSound(null, soundPos, SoundEvents.BASALT_PLACE, SoundSource.PLAYERS, 0.9F, 0.65F);
        }
        return true;
    }

    private record ConstructLanding(double x, double y, double z, boolean stackedOnConstruct) {}

    private static com.velorise.staves.entity.GeoFangPillarEntity findAimedConstruct(
            ServerLevel level,
            Vec3 eye,
            Vec3 rayEndPos,
            BlockHitResult bhr
    ) {
        double maxDistSqr = bhr.getType() == HitResult.Type.BLOCK
                ? eye.distanceToSqr(bhr.getLocation())
                : eye.distanceToSqr(rayEndPos);
        AABB searchBox = new AABB(eye, rayEndPos).inflate(1.0D);
        com.velorise.staves.entity.GeoFangPillarEntity best = null;
        double bestDistSqr = maxDistSqr;
        for (com.velorise.staves.entity.GeoFangPillarEntity construct : level.getEntitiesOfClass(
                com.velorise.staves.entity.GeoFangPillarEntity.class,
                searchBox,
                e -> e.isAlive() && !e.isHorizontalStele())) {
            java.util.Optional<Vec3> clip = construct.getBoundingBox().inflate(0.15D).clip(eye, rayEndPos);
            if (clip.isPresent()) {
                double d2 = eye.distanceToSqr(clip.get());
                if (d2 <= bestDistSqr + 0.05D) {
                    bestDistSqr = d2;
                    best = construct;
                }
            }
        }
        return best;
    }

    private static ConstructLanding resolveConstructLanding(ServerLevel level, double x, double originY, double z) {
        double bestBlockY = level.getMinBuildHeight();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int startBlockY = (int) Math.floor(originY) + 2;
        for (int by = startBlockY; by >= level.getMinBuildHeight(); by--) {
            cursor.set(bx, by, bz);
            net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(cursor).getCollisionShape(level, cursor);
            if (!shape.isEmpty()) {
                BlockPos above = cursor.above();
                if (level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                    bestBlockY = by + shape.max(Direction.Axis.Y);
                    break;
                }
            }
        }

        com.velorise.staves.entity.GeoFangPillarEntity topConstruct = null;
        double bestConstructY = bestBlockY;
        AABB columnBox = new AABB(x - 0.55D, bestBlockY, z - 0.55D, x + 0.55D, originY + 4.0D, z + 0.55D);
        for (com.velorise.staves.entity.GeoFangPillarEntity other : level.getEntitiesOfClass(
                com.velorise.staves.entity.GeoFangPillarEntity.class,
                columnBox,
                e -> e.isAlive() && !e.isHorizontalStele())) {
            double cTop = other.getBoundingBox().maxY;
            if (cTop >= bestConstructY - 1.0E-3D) {
                bestConstructY = cTop;
                topConstruct = other;
            }
        }

        if (topConstruct != null) {
            return new ConstructLanding(topConstruct.getX(), bestConstructY, topConstruct.getZ(), true);
        }
        return new ConstructLanding(x, bestBlockY > level.getMinBuildHeight() ? bestBlockY : originY, z, false);
    }

    private static double findGroundY(ServerLevel level, double x, double originY, double z) {
        return resolveConstructLanding(level, x, originY, z).y();
    }

    private void fireChanneledLightning(ServerLevel level, ServerPlayer player, int elapsed) {
        double range = isNetherite ? 36.0D : 30.0D;
        double targetInflation = isNetherite ? 2.0D : 1.0D;
        LivingEntity target = findTarget(player, range, targetInflation);
        Vec3 start = player.getEyePosition().add(player.getLookAngle().scale(0.4D));
        Vec3 aimPoint = target != null ? target.getBoundingBox().getCenter() : rayEnd(player, range);

        // Basic tier has a small offset around crosshair/target; Netherite has slightly more wild arcs
        double jitter = isNetherite ? 0.45D : 0.20D;
        double offX = (level.random.nextDouble() - 0.5D) * jitter;
        double offY = (level.random.nextDouble() - 0.5D) * jitter;
        double offZ = (level.random.nextDouble() - 0.5D) * jitter;
        Vec3 strikePos = aimPoint.add(offX, offY, offZ);

        // Draw horizontal primary arc from staff tip to target
        drawJaggedArc(level, start, strikePos, isNetherite ? 0.35D : 0.20D);

        // High-voltage electric crackle sound (throttled to every 10 ticks)
        if (elapsed % 10 == 0) {
            level.playSound(null, strikePos.x, strikePos.y, strikePos.z,
                SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.55F, 1.55F + level.random.nextFloat() * 0.45F);
        }
        if (elapsed % 4 == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, 0.45F, 1.75F);
        }

        float damagePerTick = StavesConfig.getStaffBaseDamage(Kind.LIGHTNING, isNetherite);
        float attackU = isNetherite ? 1.5F : 1.0F;
        boolean chargeCreeper = StavesConfig.ARC_CASTER_CHARGE_CREEPER.get();

        LightningBolt sharedBolt = null;

        // If target was found directly, damage primary target
        if (target != null && target.isAlive()) {
            if (target instanceof Creeper creeper && chargeCreeper && !creeper.isPowered()) {
                sharedBolt = EntityType.LIGHTNING_BOLT.create(level);
                if (sharedBolt != null) creeper.thunderHit(level, sharedBolt);
                creeper.clearFire();
            }
            target.clearFire();
            target.invulnerableTime = 0;
            ElementalGaugeManager.applyElement(level, target, Element.ELECTRO, attackU, player, damagePerTick);
            target.clearFire();
        }

        // Netherite level can chain lightning to up to 3 nearby mobs within 6.0m without needing water
        if (isNetherite) {
            double chainRadius = 6.0D;
            AABB aabb = new AABB(strikePos.x - chainRadius, strikePos.y - 2.5D, strikePos.z - chainRadius,
                                 strikePos.x + chainRadius, strikePos.y + 3.0D, strikePos.z + chainRadius);
            List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, aabb,
                e -> e.isAlive() && e != player && e != target && !e.isAlliedTo(player));

            int chained = 0;
            for (LivingEntity victim : nearby) {
                if (chained >= 3) break;
                drawJaggedArc(level, strikePos, victim.getBoundingBox().getCenter(), 0.25D);
                chained++;

                if (victim instanceof Creeper creeper && chargeCreeper && !creeper.isPowered()) {
                    if (sharedBolt == null) {
                        sharedBolt = EntityType.LIGHTNING_BOLT.create(level);
                    }
                    if (sharedBolt != null) creeper.thunderHit(level, sharedBolt);
                    creeper.clearFire();
                }
                victim.clearFire();
                victim.invulnerableTime = 0;
                ElementalGaugeManager.applyElement(level, victim, Element.ELECTRO, attackU * 0.75F, player, damagePerTick);
                victim.clearFire();
            }
        }

        double aoeRadius = isNetherite ? 4.5D : 2.0D;
        DendroCoreManager.checkReactionsNear(level, strikePos, aoeRadius, Element.ELECTRO, player);
        EnvironmentalBlockManager.activateTeslaCoilsNear(level, strikePos, 1.5D);
        // Electrify water once per second (every 20 ticks) instead of every 5 ticks to prevent electric arc & sound spam
        if (elapsed % 20 == 0) {
            BlockPos strikeBlock = BlockPos.containing(strikePos);
            ElectrifiedWaterManager.electrify(level, strikeBlock, aoeRadius, 70, player, damagePerTick);
        }
    }

    private static void drawJaggedArc(ServerLevel level, Vec3 start, Vec3 end, double jitter) {
        com.velorise.staves.element.ElectrifiedWaterManager.drawElectricArc(level, start, end, jitter, true);
    }

    private static Vec3 rayEnd(ServerPlayer player, double range) {
        return rayEnd(player, range, ClipContext.Block.COLLIDER);
    }

    private static Vec3 rayEnd(ServerPlayer player, double range, ClipContext.Block blockMode) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(range));
        BlockHitResult hit = player.level().clip(new ClipContext(start, end,
            blockMode, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
    }

    private void spawnGuardianTorrentVisualsAndAudio(ServerPlayer player, int beamElapsed) {
        ServerLevel level = (ServerLevel) player.level();
        double range = isNetherite ? 28.0D : 24.0D;
        Vec3 end = rayEnd(player, range, ClipContext.Block.COLLIDER);

        // Clean impact splash at target endpoint only (sleek continuous 3D beam is rendered client-side)
        level.sendParticles(ParticleTypes.SPLASH, end.x, end.y, end.z, 4, 0.20D, 0.18D, 0.20D, 0.06D);
        level.sendParticles(ParticleTypes.BUBBLE_POP, end.x, end.y, end.z, 2, 0.14D, 0.14D, 0.14D, 0.03D);

        if (beamElapsed % 4 == 0) {
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.55F, 1.35F);
            level.playSound(null, player.blockPosition(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.PLAYERS, 0.75F, 1.20F);
        }
    }

    private void fireGuardian(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 start = player.getEyePosition();
        Vec3 direction = player.getLookAngle().normalize();
        double range = isNetherite ? 28.0D : 24.0D;
        double beamRadius = isNetherite ? 1.35D : 1.2D;
        Vec3 end = rayEnd(player, range, ClipContext.Block.COLLIDER);
        double maxDist = start.distanceTo(end);

        AABB search = player.getBoundingBox().expandTowards(direction.scale(maxDist)).inflate(beamRadius + 1.0D);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, search,
                t -> t.isAlive() && t != player && !t.isSpectator() && !player.isAlliedTo(t))
            .stream()
            .filter(t -> distanceFromRay(start, direction, t.getBoundingBox().getCenter(), maxDist)
                <= beamRadius + t.getBbWidth() * 0.5D)
            .sorted(Comparator.comparingDouble(t -> projection(start, direction, t.getBoundingBox().getCenter())))
            .toList();

        float draconicMult = ElementalGaugeManager.getDraconicGloriesMultiplier(player);
        boolean hpBuff = ElementalGaugeManager.hasRecentHpChangeBuff(player);
        float hpRatio = player.getMaxHealth() > 0.0F ? (player.getHealth() / player.getMaxHealth()) : 1.0F;
        float a4Bonus = net.minecraft.util.Mth.clamp((hpRatio - 0.30F) * 0.60F, 0.0F, 0.30F);
        float totalMult = draconicMult * (1.0F + a4Bonus + (hpBuff ? 0.15F : 0.0F));
        float baseDmg = computeGuardianBaseDamage(player.getMaxHealth(), isNetherite) * totalMult;
        float attackU = isNetherite ? 1.5F : 1.0F;

        for (LivingEntity target : targets) {
            target.invulnerableTime = 0;
            ElementalGaugeManager.applyElement(level, target, Element.HYDRO, attackU, player, baseDmg);
            Vec3 tc = target.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.SPLASH, tc.x, tc.y, tc.z, 10, 0.25D, 0.25D, 0.25D, 0.06D);
            if (totalMult > 1.05F) {
                level.sendParticles(ParticleTypes.CRIT, tc.x, tc.y, tc.z, 4, 0.2D, 0.2D, 0.2D, 0.05D);
            }
        }
        EnvironmentalBlockManager.applyHydroEnvironmentEffects(level, start, end, isNetherite ? 2.0D : 1.35D);
        level.playSound(null, player.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, 0.9F, 1.2F);
        level.playSound(null, player.blockPosition(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.PLAYERS, 0.70F, 1.15F);
    }

    private int fireEcho(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 start = player.getEyePosition();
        Vec3 direction = player.getLookAngle().normalize();
        double range = isNetherite ? 32.0D : 28.0D;
        double beamRadius = isNetherite ? 2.5D : 2.0D;
        AABB search = player.getBoundingBox().expandTowards(direction.scale(range)).inflate(beamRadius + 1.0D);

        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, search,
                target -> target.isAlive() && target != player)
            .stream()
            .filter(target -> distanceFromRay(start, direction, target.getBoundingBox().getCenter(), range)
                <= beamRadius + target.getBbWidth() * 0.5D)
            .sorted(Comparator.comparingDouble(target -> projection(start, direction, target.getBoundingBox().getCenter())))
            .toList();

        float baseDmg = StavesConfig.getStaffBaseDamage(Kind.ECHO, isNetherite);
        float attackU = isNetherite ? 3.0F : 2.0F;
        int validResonanceHits = 0;
        for (LivingEntity target : targets) {
            boolean eligibleForResonance = com.velorise.staves.element.DragonfireCloudManager.isValidResonanceTarget(player, target);
            float preTotalHp = target.getHealth() + target.getAbsorptionAmount();
            ElementalGaugeManager.applyElement(level, target, Element.ANEMO, attackU, player, baseDmg);
            float postTotalHp = target.getHealth() + target.getAbsorptionAmount();
            if (eligibleForResonance && (!target.isAlive() || postTotalHp < preTotalHp - 0.01F)) {
                validResonanceHits++;
            }
        }
        int cappedHits = Math.min(5, validResonanceHits);
        if (cappedHits > 0) {
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 1.15F + cappedHits * 0.10F);
        }
        Vec3 end = start.add(direction.scale(range));
        drawBeam(level, start, end, ParticleTypes.SONIC_BOOM, 1.5D);
        level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.0F, 0.9F);
        return cappedHits;
    }

    private static void drawBeam(ServerLevel level, Vec3 start, Vec3 end,
                                 net.minecraft.core.particles.SimpleParticleType particle, double spacing) {
        Vec3 delta = end.subtract(start);
        double length = delta.length();
        if (length <= 0.001D) return;
        Vec3 direction = delta.scale(1.0D / length);
        for (double d = 0.5D; d <= length; d += spacing) {
            Vec3 point = start.add(direction.scale(d));
            level.sendParticles(particle, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    private static LivingEntity findTarget(ServerPlayer player, double range, double beamRadius) {
        Vec3 start = player.getEyePosition();
        Vec3 direction = player.getLookAngle().normalize();
        AABB search = player.getBoundingBox().expandTowards(direction.scale(range)).inflate(beamRadius + 2.0D);
        return ((ServerLevel) player.level()).getEntitiesOfClass(LivingEntity.class, search,
                target -> target.isAlive() && target != player && player.hasLineOfSight(target))
            .stream()
            .filter(target -> distanceFromRay(start, direction, target.getBoundingBox().getCenter(), range)
                <= beamRadius + target.getBbWidth() * 0.5D)
            .min(Comparator.comparingDouble(target -> projection(start, direction, target.getBoundingBox().getCenter())))
            .orElse(null);
    }

    private static double projection(Vec3 start, Vec3 direction, Vec3 point) {
        return point.subtract(start).dot(direction);
    }

    private static double distanceFromRay(Vec3 start, Vec3 direction, Vec3 point, double range) {
        double projection = projection(start, direction, point);
        if (projection < 0.0D || projection > range) return Double.MAX_VALUE;
        return point.distanceTo(start.add(direction.scale(projection)));
    }

    @Override
    public int getEnchantmentValue() {
        return isNetherite ? 20 : 15;
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        if (VeloriseStavesMod.isOmniElementItem(repair)) return true;
        Element repairElem = VeloriseStavesMod.elementFromItem(repair);
        if (repairElem != null && repairElem == getElement()) return true;
        if (isNetherite && repair.is(Items.NETHERITE_INGOT)) return true;
        boolean validBase = switch (kind) {
            case DRAGONFIRE -> repair.is(VeloriseStavesMod.ELECTRO_ROD.get()) || repair.is(Items.BLAZE_ROD);
            case INFERNO, GHASTFIRE, WITHER -> repair.is(Items.BLAZE_ROD);
            case ECHO -> repair.is(Items.ECHO_SHARD) || repair.is(Items.BLAZE_ROD);
            case GUARDIAN, SPLENDOR -> repair.is(Items.PRISMARINE_SHARD) || repair.is(Items.PRISMARINE_CRYSTALS) || repair.is(Items.HEART_OF_THE_SEA) || repair.is(VeloriseStavesMod.HYDRO_ROD.get());
            case SHULKER -> repair.is(Items.END_ROD) || repair.is(Items.SHULKER_SHELL);
            case WIND, DAYBREAK -> repair.is(VeloriseStavesMod.BREEZE_ROD.get()) || repair.is(VeloriseStavesMod.WIND_CHARGE.get());
            case LIGHTNING, ENGULFING_LIGHTNING -> repair.is(VeloriseStavesMod.ELECTRO_ROD.get()) || repair.is(Items.AMETHYST_SHARD);
            case EVOKER -> repair.is(VeloriseStavesMod.GEO_ROD.get()) || repair.is(Items.EMERALD) || repair.is(Items.STICK);
            case FROST, WEB -> repair.is(Items.BLAZE_ROD) || repair.is(Items.STICK);
            case NIGHTS_FOCUS -> repair.is(VeloriseStavesMod.CRYO_ROD.get()) || repair.is(Items.SHIELD);
            case THOUSAND_BLAZING_SUNS -> repair.is(Items.BLAZE_ROD) || repair.is(Items.BLAZE_POWDER);
            case VORTEX, PEAK_PATROL_SONG -> repair.is(Items.GOLD_INGOT) || repair.is(Items.GOLD_BLOCK) || repair.is(Items.DIAMOND) || repair.is(VeloriseStavesMod.GEO_ROD.get());
            case THOUSAND_FLOATING_DREAMS -> repair.is(Items.EMERALD) || repair.is(Items.GLOW_BERRIES) || repair.is(Items.SPORE_BLOSSOM);
            case TSARITSA_BOW, TSARITSA_SPEAR -> repair.is(Items.DIAMOND) || repair.is(Items.BLUE_ICE) || repair.is(Items.AMETHYST_SHARD);
            case OMNI -> repair.is(Items.AMETHYST_SHARD) || repair.is(Items.DIAMOND) || repair.is(Items.NETHER_STAR);
        };
        return validBase || super.isValidRepairItem(toRepair, repair);
    }

    public @Nullable Element getElement() {
        return switch (kind) {
            case DRAGONFIRE, SHULKER, LIGHTNING, ENGULFING_LIGHTNING -> Element.ELECTRO;
            case ECHO, WIND, DAYBREAK -> Element.ANEMO;
            case INFERNO, GHASTFIRE, THOUSAND_BLAZING_SUNS -> Element.PYRO;
            case GUARDIAN, SPLENDOR -> Element.HYDRO;
            case EVOKER, VORTEX, PEAK_PATROL_SONG -> Element.GEO;
            case FROST, NIGHTS_FOCUS, TSARITSA_BOW, TSARITSA_SPEAR -> Element.CRYO;
            case WEB, WITHER, THOUSAND_FLOATING_DREAMS -> Element.DENDRO;
            case OMNI -> null;
        };
    }

    public String getRangeDisplay() {
        return switch (kind) {
            case DRAGONFIRE -> isNetherite ? "32m (4.5m AoE)" : "32m (3.5m AoE)";
            case ECHO -> isNetherite ? "32m" : "28m";
            case INFERNO -> "30m";
            case GHASTFIRE -> isNetherite ? "36m (4.5m AoE / 5s Field)" : "36m (3.5m AoE / 5s Field)";
            case WITHER -> isNetherite ? "32m (4.0m AoE)" : "32m (3.0m AoE)";
            case SHULKER -> isNetherite ? "30m (3.0m AoE)" : "30m (2.2m AoE)";
            case GUARDIAN -> isNetherite ? "28m" : "24m";
            case SPLENDOR -> isNetherite ? "16m Ousia / 8m Pneuma (15s)" : "16m Ousia / 6m Pneuma (15s)";
            case EVOKER -> isNetherite ? "19.5m (13 Fangs)" : "13.5m (9 Fangs)";
            case VORTEX -> "12m (Max 3 Constructs, 4m Pulse / Jade Shield)";
            case PEAK_PATROL_SONG -> "3m Skate / 8m Samples (-36% RES) / 5m [R]";
            case LIGHTNING -> isNetherite ? "36m Arc (6.0m Chain)" : "30m Arc (Single Target)";
            case FROST -> isNetherite ? "28m (3.2m AoE)" : "28m (2.2m AoE)";
            case NIGHTS_FOCUS -> "3.5m AoE / 16m Stars";
            case THOUSAND_BLAZING_SUNS -> isNetherite ? "8m Aura / 3m Bike / 5m Ulti" : "6m Aura / 3m Bike";
            case WEB -> "28m";
            case WIND -> isNetherite ? "28m (4.5m AoE)" : "28m (3.5m AoE)";
            case DAYBREAK -> isNetherite ? "28m / 12m Vortex (8s)" : "28m / 8m Vortex (8s)";
            case ENGULFING_LIGHTNING -> isNetherite ? "4.5m Eye (15s) / 9m Burst (7s)" : "3.0m Eye (15s) / 6m Burst (7s)";
            case THOUSAND_FLOATING_DREAMS -> "8m Tap E / 24m Hold E / 13m [R]";
            case TSARITSA_BOW, TSARITSA_SPEAR -> "32m Bow / 4.2m Spear / 12m [R]";
            case OMNI -> isNetherite ? "48m (3.0m Prismatic AoE)" : "36m (2.5m Prismatic AoE)";
        };
    }

    private static String fmtHearts(double baseDamage) {
        double scaledHearts = (baseDamage * StavesConfig.getDamageMultiplier()) / 2.0D;
        double rounded = Math.round(scaledHearts * 100.0D) / 100.0D;
        if (Math.abs(rounded - Math.round(rounded)) < 0.005D) {
            return String.valueOf(Math.round(rounded));
        }
        double tenths = Math.round(rounded * 10.0D) / 10.0D;
        if (Math.abs(rounded - tenths) < 0.005D) {
            return String.format(java.util.Locale.ROOT, "%.1f", tenths);
        }
        return String.format(java.util.Locale.ROOT, "%.2f", rounded);
    }

    private void switchSplendorArkhe(ServerPlayer sp, ItemStack stack) {
        if (!(sp.level() instanceof ServerLevel sl)) return;
        boolean nextPneuma = !isSplendorPneuma(stack);
        setSplendorPneuma(stack, nextPneuma);
        com.velorise.staves.network.ModNetwork.sendStaffAnimation(sp, 2);
        String modeKey = nextPneuma
                ? "tooltip.velorise_staves.splendor.mode_pneuma"
                : "tooltip.velorise_staves.splendor.mode_ousia";
        sp.displayClientMessage(
                Component.translatable("message.velorise_staves.splendor_arkhe_switched",
                        Component.translatable(modeKey)).withStyle(ChatFormatting.AQUA),
                true);
        sl.playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95F, nextPneuma ? 1.35F : 0.95F);
        sl.playSound(null, sp.blockPosition(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 0.55F, 1.35F);
        sl.sendParticles(ParticleTypes.SPLASH, sp.getX(), sp.getY() + 1.0D, sp.getZ(), 18, 0.55D, 0.35D, 0.55D, 0.06D);
        sl.sendParticles(ParticleTypes.END_ROD, sp.getX(), sp.getY() + 1.0D, sp.getZ(), 10, 0.45D, 0.35D, 0.45D, 0.03D);
        if (com.velorise.staves.entity.HydroSalonSummonEntity.hasAnySummonForOwner(sl, sp.getUUID())) {
            com.velorise.staves.entity.HydroSalonSummonEntity.switchArkheInPlace(sl, sp, isNetherite, nextPneuma);
        }
    }

    private boolean castNightsFocus(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel serverLevel)) return false;
        ElementalGaugeManager.activateNightsFocusShield(player, isNetherite);
        com.velorise.staves.event.ArcaneStaffEvents.freezeWaterNear(serverLevel, player.position(), isNetherite ? 4 : 3);
        float aoeDmg = StavesConfig.getStaffBaseDamage(Kind.NIGHTS_FOCUS, isNetherite);
        float aoeUnits = isNetherite ? 1.5F : 1.0F;
        AABB box = player.getBoundingBox().inflate(3.5D);
        for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator() && e != player && !player.isAlliedTo(e))) {
            if (target.distanceToSqr(player) <= 12.25D) {
                ElementalGaugeManager.applyElement(serverLevel, target, Element.CRYO, aoeUnits, player, aoeDmg);
            }
        }
        for (int i = 0; i < 24; i++) {
            double ang = (Math.PI * 2.0D * i) / 24.0D;
            double px = player.getX() + Math.cos(ang) * 2.2D;
            double pz = player.getZ() + Math.sin(ang) * 2.2D;
            serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, px, player.getY() + 0.9D, pz, 2, 0.1D, 0.25D, 0.1D, 0.02D);
        }
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.4F);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 0.85F, 1.25F);
        return true;
    }

    private boolean castSplendorSummon(ServerPlayer player, ItemStack stack) {
        if (!(player.level() instanceof ServerLevel serverLevel)) return false;
        boolean pneuma = isSplendorPneuma(stack);
        com.velorise.staves.entity.HydroSalonSummonEntity.summonOrSwitchArkhe(serverLevel, player, isNetherite, pneuma);
        com.velorise.staves.network.ModNetwork.sendStaffAnimation(player, 1);
        return true;
    }

    public static float computeGuardianBaseDamage(float maxHp, boolean netherite) {
        return Math.max(0.0F, maxHp) * 0.10F * StavesConfig.getStaffDamageScale(Kind.GUARDIAN, netherite);
    }

    private static float getDisplayMaxHp() {
        try {
            if (!maxHpMethodResolved) {
                maxHpMethodResolved = true;
                Class<?> cls = Class.forName("com.velorise.staves.client.ElementalCodexScreen");
                cachedMaxHpMethod = cls.getMethod("getClientPlayerMaxHp");
            }
            java.lang.reflect.Method m = cachedMaxHpMethod;
            if (m != null) {
                Object res = m.invoke(null);
                if (res instanceof Float f && f > 0.0F) {
                    return f;
                }
            }
        } catch (Throwable ignored) {
        }
        return 20.0F;
    }

    public String getDamageDisplay() {
        return getDamageDisplay(getElement());
    }

    public String getDamageDisplay(@Nullable Element overrideElement) {
        Element e = overrideElement;
        String icon = e != null
                ? ChatFormatting.WHITE.toString() + e.iconChar() + ChatFormatting.BLUE + " "
                : (kind == Kind.OMNI ? ChatFormatting.WHITE + Element.omniIconString() + ChatFormatting.BLUE + " " : "");
        String heart = ChatFormatting.WHITE.toString() + "\uE008" + ChatFormatting.BLUE;
        String cloudSuffix = Component.translatable("tooltip.velorise_staves.dmg_cloud").getString();
        String swirlTag = " (" + Component.translatable("reaction.velorise_staves.swirl").getString() + ")";
        String witherTag = " " + Component.translatable(isNetherite ? "tooltip.velorise_staves.wither_ii" : "tooltip.velorise_staves.wither_i").getString();
        String perFang = " " + Component.translatable("tooltip.velorise_staves.per_fang").getString() + " ";
        String perHit = " " + Component.translatable("tooltip.velorise_staves.per_hit").getString() + " ";
        String trapPoison = Component.translatable(isNetherite ? "tooltip.velorise_staves.trap_poison.netherite" : "tooltip.velorise_staves.trap_poison").getString();
        return switch (kind) {
            case DRAGONFIRE -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.DRAGONFIRE, isNetherite)) + heart + " " + cloudSuffix + " " + icon + (isNetherite ? "3U" : "2U");
            case ECHO -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.ECHO, isNetherite)) + heart + " " + icon + (isNetherite ? "3U" : "2U") + swirlTag;
            case INFERNO -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.INFERNO, isNetherite)) + heart + " x 3 " + icon + (isNetherite ? "1.5U" : "1U");
            case GHASTFIRE -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.GHASTFIRE, isNetherite)) + heart + " " + icon + (isNetherite ? "3U" : "2U");
            case WITHER -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.WITHER, isNetherite)) + heart + " x 3 " + icon + (isNetherite ? "1.5U" : "1U") + witherTag;
            case SHULKER -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.SHULKER, isNetherite)) + heart + " x 3 " + icon + (isNetherite ? "1.5U" : "1U");
            case GUARDIAN -> {
                float basicDmg = computeGuardianBaseDamage(getDisplayMaxHp(), isNetherite);
                yield (fmtHearts(basicDmg) + "-" + fmtHearts(basicDmg * 2.0F)) + heart + " x 8 (3s) " + icon + (isNetherite ? "1.5U" : "1U");
            }
            case SPLENDOR -> {
                float maxHp = getDisplayMaxHp();
                float scale = StavesConfig.getStaffDamageScale(Kind.SPLENDOR, isNetherite);
                float minHit = maxHp * 0.05F * scale;
                float maxHit = maxHp * 0.14F * 1.4F * scale;
                yield (fmtHearts(minHit) + "-" + fmtHearts(maxHit)) + heart + " " + icon + (isNetherite ? "1.5U" : "1U");
            }
            case EVOKER -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.EVOKER, isNetherite)) + heart + perFang + icon + (isNetherite ? "1.5U" : "1U");
            case VORTEX -> {
                float maxHp = getDisplayMaxHp();
                float scale = StavesConfig.getStaffDamageScale(Kind.VORTEX, isNetherite);
                float slam = 4.0F * scale + maxHp * (isNetherite ? 0.0285F : 0.019F);
                float pulse = 2.0F * scale + maxHp * (isNetherite ? 0.0285F : 0.019F);
                yield fmtHearts(slam) + heart + " (+" + fmtHearts(pulse) + heart + "/2s) " + icon + (isNetherite ? "1.5U" : "1U");
            }
            case LIGHTNING -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.LIGHTNING, isNetherite)) + heart + perHit + icon + (isNetherite ? "1.5U" : "1U");
            case FROST -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.FROST, isNetherite)) + heart + " x 3 " + icon + (isNetherite ? "1.5U" : "1U");
            case NIGHTS_FOCUS -> {
                float nfDmg = StavesConfig.getStaffBaseDamage(Kind.NIGHTS_FOCUS, isNetherite);
                yield fmtHearts(nfDmg) + heart + " " + icon + (isNetherite ? "1.5U" : "1U")
                        + " + 4x " + fmtHearts(nfDmg * 0.75F) + heart;
            }
            case THOUSAND_BLAZING_SUNS -> {
                float spinDmg = StavesConfig.getStaffBaseDamage(Kind.THOUSAND_BLAZING_SUNS, isNetherite);
                yield fmtHearts(spinDmg * 0.5F) + heart + "/2s (Aura) / " + fmtHearts(spinDmg) + heart + "/s (Bike) " + icon + (isNetherite ? "1.5U" : "1U");
            }
            case WEB -> trapPoison + " " + icon + (isNetherite ? "1.5U" : "1U");
            case WIND -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.WIND, isNetherite)) + heart + " " + icon + (isNetherite ? "1.5U" : "1U") + swirlTag;
            case DAYBREAK -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.DAYBREAK, isNetherite)) + heart + " " + icon + (isNetherite ? "1.5U" : "1U") + swirlTag;
            case PEAK_PATROL_SONG -> {
                float skateDmg = StavesConfig.getStaffBaseDamage(Kind.PEAK_PATROL_SONG, isNetherite);
                float kickDmg = (isNetherite ? 1.5F : 1.0F);
                yield fmtHearts(skateDmg) + heart + " (E) / " + fmtHearts(kickDmg) + heart + " (Kick) / 0.5" + heart + " [R] " + icon + (isNetherite ? "1.5U" : "1U");
            }
            case ENGULFING_LIGHTNING -> {
                float baseDmg = StavesConfig.getStaffBaseDamage(Kind.ENGULFING_LIGHTNING, isNetherite);
                yield fmtHearts(baseDmg * 0.375F) + heart + " / " + fmtHearts(baseDmg * 1.5F) + heart + " [R] " + icon + (isNetherite ? "1.5U" : "1U");
            }
            case THOUSAND_FLOATING_DREAMS -> fmtHearts(isNetherite ? 10.5F : 7.0F) + heart + " (Tri-Karma) " + icon + (isNetherite ? "1.5U" : "1U");
            case TSARITSA_BOW, TSARITSA_SPEAR -> fmtHearts(isNetherite ? 15.0F : 10.0F) + heart + " (CA) / " + fmtHearts(isNetherite ? 6.0F : 4.0F) + heart + " (Crown) " + icon + "2U";
            case OMNI -> fmtHearts(StavesConfig.getStaffBaseDamage(Kind.OMNI, isNetherite)) + heart + " " + icon + (isNetherite ? "3U" : "2U");
        };
    }

    @Override
    public Component getName(ItemStack stack) {
        if (kind == Kind.OMNI) {
            Element active = getOmniActiveElement(stack);
            return Component.translatable(this.getDescriptionId(stack)).withStyle(active != null ? active.color() : ChatFormatting.GOLD);
        }
        Element elem = getElement();
        if (elem != null) {
            return Component.translatable(this.getDescriptionId(stack)).withStyle(elem.color());
        } else if (kind == Kind.WITHER) {
            return Component.translatable(this.getDescriptionId(stack)).withStyle(ChatFormatting.DARK_GRAY);
        }
        return super.getName(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
        if (entity instanceof Player p && (com.velorise.staves.element.PlungeAndGliderManager.isPlunging(p)
                || (entity.level().isClientSide() && com.velorise.staves.client.ClientAuraTracker.isPlunging(entity.getId())))) {
            return true;
        }
        Kind effKind = getEffectiveKind(stack);
        if (effKind == Kind.DAYBREAK || effKind == Kind.THOUSAND_FLOATING_DREAMS || effKind == Kind.TSARITSA_BOW || effKind == Kind.TSARITSA_SPEAR) {
            return true;
        }
        if (effKind == Kind.ENGULFING_LIGHTNING && entity.level().isClientSide()
                && com.velorise.staves.client.ClientAuraTracker.isLocalPlayer(entity)
                && com.velorise.staves.client.ClientAuraTracker.isRaidenMusouActive(entity.getId())) {
            return true;
        }
        return super.onEntitySwing(stack, entity);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (kind == Kind.OMNI) {
            Element active = getOmniActiveElement(stack);
            if (active != null) {
                Component iconComp = Component.literal(active.iconString()).withStyle(ChatFormatting.WHITE);
                String subtitleKey = isNetherite ? "tooltip.velorise_staves.staff_omni.locked.netherite" : "tooltip.velorise_staves.staff_omni.locked";
                Component textComp = Component.literal(" ").append(Component.translatable(subtitleKey, Component.translatable(active.translationKey()))).withStyle(active.color());
                tooltip.add(Component.empty().append(iconComp).append(textComp));
            } else {
                Component iconComp = Component.literal(Element.omniIconString()).withStyle(ChatFormatting.WHITE);
                String subtitleKey = isNetherite ? "tooltip.velorise_staves.staff_omni.netherite" : "tooltip.velorise_staves.staff_omni";
                Component textComp = Component.literal(" ").append(Component.translatable(subtitleKey)).withStyle(ChatFormatting.GOLD);
                tooltip.add(Component.empty().append(iconComp).append(textComp));
            }
        } else {
            Element elem = getElement();
            if (elem != null) {
                Component iconComp = Component.literal(elem.iconString()).withStyle(ChatFormatting.WHITE);
                String subtitleKey = isNetherite ? "tooltip.velorise_staves.staff_element.netherite" : "tooltip.velorise_staves.staff_element";
                Component textComp = Component.literal(" ").append(Component.translatable(subtitleKey, Component.translatable(elem.translationKey()))).withStyle(elem.color());
                tooltip.add(Component.empty().append(iconComp).append(textComp));
            } else if (kind == Kind.WITHER) {
                String subtitleKey = isNetherite ? "tooltip.velorise_staves.staff_wither.netherite" : "tooltip.velorise_staves.staff_wither";
                tooltip.add(Component.literal("☠ ").append(Component.translatable(subtitleKey)).withStyle(ChatFormatting.DARK_GRAY));
            }
        }

        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.velorise_staves.when_used").withStyle(ChatFormatting.GRAY));
        Element dispElem = kind == Kind.OMNI ? getOmniActiveElement(stack) : getElement();
        ArcaneStaffItem dispStaff = (kind == Kind.OMNI && dispElem != null && getOmniAbsorbedStaff(stack, dispElem) != null)
                ? getOmniAbsorbedStaff(stack, dispElem) : this;
        if (kind == Kind.OMNI && dispElem == null) {
            float omniDmg = getOmniInheritedBaseDamage(stack, isNetherite);
            String omniHeart = ChatFormatting.WHITE.toString() + "\uE008" + ChatFormatting.BLUE;
            String omniIcon = ChatFormatting.WHITE + Element.omniIconString() + ChatFormatting.BLUE + " ";
            tooltip.add(Component.literal("  " + fmtHearts(omniDmg) + omniHeart + " " + omniIcon + (isNetherite ? "3U" : "2U")).withStyle(ChatFormatting.BLUE));
        } else {
            tooltip.add(Component.literal("  " + dispStaff.getDamageDisplay(dispElem)).withStyle(ChatFormatting.BLUE));
        }
        if (kind == Kind.GUARDIAN) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.guardian.hold_left").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.guardian.right").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.guardian.burst").withStyle(ChatFormatting.GOLD));
        } else if (kind == Kind.SPLENDOR) {
            tooltip.add(Component.literal("  ").append(Component.translatable("tooltip.velorise_staves.splendor_arkhe")).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.splendor.right").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.splendor.burst").withStyle(ChatFormatting.GOLD));
        } else if (kind == Kind.VORTEX) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.vortex.tap_right").withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.vortex.hold_right").withStyle(ChatFormatting.YELLOW));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.vortex.burst").withStyle(ChatFormatting.GOLD));
        } else if (kind == Kind.NIGHTS_FOCUS) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.nights_focus.right").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.nights_focus.passive").withStyle(ChatFormatting.BLUE));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.nights_focus.burst").withStyle(ChatFormatting.GOLD));
        } else if (kind == Kind.THOUSAND_BLAZING_SUNS) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.blazing_suns.tap_right").withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.blazing_suns.hold_right").withStyle(ChatFormatting.YELLOW));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.blazing_suns.burst").withStyle(ChatFormatting.RED));
        } else if (kind == Kind.DAYBREAK) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.daybreak.hold_left").withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.daybreak.right").withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.daybreak.burst").withStyle(ChatFormatting.AQUA));
        } else if (kind == Kind.ENGULFING_LIGHTNING) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.engulfing.right").withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.engulfing.burst").withStyle(ChatFormatting.DARK_PURPLE));
        } else if (kind == Kind.PEAK_PATROL_SONG) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.peak_patrol.right").withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.peak_patrol.left").withStyle(ChatFormatting.YELLOW));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.peak_patrol.burst").withStyle(ChatFormatting.AQUA));
        } else if (kind == Kind.THOUSAND_FLOATING_DREAMS) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.floating_dreams.tap_right").withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.floating_dreams.hold_right").withStyle(ChatFormatting.GREEN));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.floating_dreams.burst").withStyle(ChatFormatting.GOLD));
        } else if (kind == Kind.DRAGONFIRE) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.dragonfire.left").withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.dragonfire.right").withStyle(ChatFormatting.DARK_PURPLE));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.dragonfire.burst").withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.dragonfire.passive").withStyle(ChatFormatting.AQUA));
        } else if (kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.tsaritsa.left").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.tsaritsa.right").withStyle(ChatFormatting.BLUE));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.tsaritsa.hold_right").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("tooltip.velorise_staves.action.tsaritsa.burst").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        tooltip.add(Component.translatable("tooltip.velorise_staves.range", dispStaff.getRangeDisplay()).withStyle(ChatFormatting.BLUE));
        if (kind == Kind.VORTEX) {
            float tapSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getVortexCooldownTicks(false)) / 20.0F;
            float holdSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getVortexCooldownTicks(true)) / 20.0F;
            float burstSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(240) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "%.1fs (Tap) / %.1fs (Hold) | %.1fs [R]", tapSec, holdSec, burstSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.DAYBREAK) {
            float tapSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getDaybreakCooldownTicks(false)) / 20.0F;
            float holdSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getDaybreakCooldownTicks(true)) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "%.1fs / %.1fs [R]", tapSec, holdSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.ENGULFING_LIGHTNING) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", "10.0s / 18.0s [R]").withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.PEAK_PATROL_SONG) {
            float eSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getCooldownTicks()) / 20.0F;
            float qSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(300) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "%.1fs (E) / %.1fs [R]", eSec, qSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.GUARDIAN) {
            float skillSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getCooldownTicks()) / 20.0F;
            float burstSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(360) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "0.0s (Hold L-Click) | %.1fs (E) / %.1fs [R]", skillSec, burstSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.THOUSAND_FLOATING_DREAMS) {
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", "5.0s (Tap) / 6.0s (Hold) | 13.5s [R]").withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.SPLENDOR) {
            float eSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getCooldownTicks()) / 20.0F;
            float qSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(300) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "%.1fs (E) | %.1fs [R]", eSec, qSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.DRAGONFIRE) {
            float leftSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(80) / 20.0F;
            float burstSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(400) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "%.1fs (NA) | 0.0s (E) | %.1fs [R]", leftSec, burstSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else if (kind == Kind.TSARITSA_BOW || kind == Kind.TSARITSA_SPEAR) {
            float eSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(getTsaritsaCooldownTicks(false)) / 20.0F;
            float burstSec = ElementalResonanceManager.getClientAdjustedCooldownTicks(300) / 20.0F;
            String cdStr = String.format(java.util.Locale.ROOT, "%.1fs (E) | %.1fs [R]", eSec, burstSec);
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown_custom", cdStr).withStyle(ChatFormatting.BLUE));
        } else {
            tooltip.add(Component.translatable("tooltip.velorise_staves.cooldown", String.format(java.util.Locale.ROOT, "%.1f", ElementalResonanceManager.getClientAdjustedCooldownTicks(getCooldownTicks()) / 20.0F)).withStyle(ChatFormatting.BLUE));
        }
        int emLvl = ElementalGaugeManager.getElementalMasteryLevel(stack);
        if (emLvl > 0) {
            appendWrappedTooltip(tooltip,
                    Component.translatable("tooltip.velorise_staves.elemental_mastery_bonus", emLvl * 15, emLvl * 30, emLvl * 25),
                    ChatFormatting.GOLD, 44, "    ");
        }
        if (kind == Kind.OMNI) {
            Element activeEl = getOmniActiveElement(stack);
            if (activeEl != null) {
                if (activeEl == Element.HYDRO && isOmniTridentAbsorbed(stack)) {
                    tooltip.add(Component.translatable("tooltip.velorise_staves.omni_active_staff",
                            Component.translatable(Items.TRIDENT.getDescriptionId())).withStyle(activeEl.color()));
                } else if (activeEl == Element.ELECTRO && isOmniVoidTranslocatorAbsorbed(stack)) {
                    String vtKey = isOmniNetheriteVoidTranslocatorAbsorbed(stack)
                            ? "item.velorise_staves.netherite_void_translocator"
                            : "item.velorise_staves.void_translocator";
                    tooltip.add(Component.translatable("tooltip.velorise_staves.omni_active_staff",
                            Component.translatable(vtKey)).withStyle(activeEl.color()));
                } else {
                    ArcaneStaffItem absorbedActive = getOmniAbsorbedStaff(stack, activeEl);
                    if (absorbedActive != null) {
                        tooltip.add(Component.translatable("tooltip.velorise_staves.omni_active_staff",
                                Component.translatable(absorbedActive.getDescriptionId())).withStyle(activeEl.color()));
                    }
                }
            }
            tooltip.add(Component.translatable("tooltip.velorise_staves.omni_wheel_hint").withStyle(ChatFormatting.YELLOW));
            tooltip.add(Component.translatable("tooltip.velorise_staves.omni_absorbed_header").withStyle(ChatFormatting.GOLD));
            for (Element el : new Element[]{Element.CRYO, Element.HYDRO, Element.ANEMO, Element.PYRO, Element.GEO, Element.DENDRO, Element.ELECTRO}) {
                ArcaneStaffItem abs = getOmniAbsorbedStaff(stack, el);
                Component staffName;
                if (el == Element.HYDRO && isOmniTridentAbsorbed(stack)) {
                    staffName = Component.translatable(Items.TRIDENT.getDescriptionId());
                } else if (el == Element.ELECTRO && isOmniVoidTranslocatorAbsorbed(stack)) {
                    staffName = Component.translatable(isOmniNetheriteVoidTranslocatorAbsorbed(stack)
                            ? "item.velorise_staves.netherite_void_translocator"
                            : "item.velorise_staves.void_translocator");
                } else {
                    staffName = abs != null ? Component.translatable(abs.getDescriptionId()) : Component.literal("-");
                }
                Component line = Component.literal("  " + el.iconString() + " ")
                        .append(Component.translatable(el.translationKey()).withStyle(el.color()))
                        .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                        .append(staffName.copy().withStyle(ChatFormatting.WHITE));
                tooltip.add(line);
            }
        }

        if (flag.isAdvanced()) {
            tooltip.add(Component.empty());
            appendWrappedTooltip(tooltip, Component.translatable(getDescriptionId() + ".desc"), ChatFormatting.DARK_GRAY);
        }
    }

    public static void appendWrappedTooltip(List<Component> tooltip, Component component, ChatFormatting color) {
        appendWrappedTooltip(tooltip, component, color, 44, "");
    }

    public static void appendWrappedTooltip(List<Component> tooltip, Component component, ChatFormatting color, int maxUnits, String contIndent) {
        String raw = component.getString();
        if (raw == null || raw.isEmpty()) return;
        for (String paragraph : raw.split("\n")) {
            if (paragraph.isEmpty()) {
                tooltip.add(Component.empty());
                continue;
            }
            StringBuilder line = new StringBuilder();
            double lineUnits = 0.0D;
            boolean firstLine = true;
            int i = 0;
            int n = paragraph.length();
            while (i < n) {
                char c = paragraph.charAt(i);
                if (c == ' ' && line.isEmpty() && firstLine) {
                    line.append(c);
                    lineUnits += 0.7D;
                    i++;
                    continue;
                }
                if (c == ' ' && line.isEmpty()) {
                    i++;
                    continue;
                }
                if (isWideTooltipChar(c)) {
                    double w = 1.85D;
                    if (lineUnits > contIndent.length() * 0.7D + 0.01D && lineUnits + w > maxUnits) {
                        tooltip.add(Component.literal(line.toString()).withStyle(color));
                        line.setLength(0);
                        line.append(contIndent);
                        lineUnits = contIndent.length() * 0.7D;
                        firstLine = false;
                    }
                    line.append(c);
                    lineUnits += w;
                    i++;
                    continue;
                }
                int end = i;
                double wordUnits = 0.0D;
                while (end < n) {
                    char wc = paragraph.charAt(end);
                    if (wc == ' ' || isWideTooltipChar(wc)) break;
                    if (wc == '\u00A7' && end + 1 < n) {
                        end += 2;
                        continue;
                    }
                    wordUnits += charTooltipUnits(wc);
                    end++;
                }
                String word = paragraph.substring(i, end);
                boolean hasSpaceBefore = !line.isEmpty() && line.charAt(line.length() - 1) != ' ';
                double added = (hasSpaceBefore ? 0.7D : 0.0D) + wordUnits;
                if (lineUnits > contIndent.length() * 0.7D + 0.01D && lineUnits + added > maxUnits) {
                    tooltip.add(Component.literal(line.toString()).withStyle(color));
                    line.setLength(0);
                    line.append(contIndent);
                    lineUnits = contIndent.length() * 0.7D;
                    firstLine = false;
                } else if (hasSpaceBefore) {
                    line.append(' ');
                    lineUnits += 0.7D;
                }
                line.append(word);
                lineUnits += wordUnits;
                i = end;
                while (i < n && paragraph.charAt(i) == ' ') {
                    i++;
                }
            }
            if (!line.isEmpty()) {
                tooltip.add(Component.literal(line.toString()).withStyle(color));
            }
        }
    }

    private static final Multimap<Attribute, AttributeModifier> MAVUIKA_SWORD_ATTRIBUTES = ImmutableMultimap.of(
            Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 7.0D, AttributeModifier.Operation.ADDITION),
            Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.4D, AttributeModifier.Operation.ADDITION)
    );

    private static final Multimap<Attribute, AttributeModifier> CLAYMORE_BASIC_ATTRIBUTES = ImmutableMultimap.of(
            Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 7.0D, AttributeModifier.Operation.ADDITION),
            Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.8D, AttributeModifier.Operation.ADDITION)
    );

    private static final Multimap<Attribute, AttributeModifier> CLAYMORE_NETHERITE_ATTRIBUTES = ImmutableMultimap.of(
            Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 8.0D, AttributeModifier.Operation.ADDITION),
            Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.8D, AttributeModifier.Operation.ADDITION)
    );

    private static final Multimap<Attribute, AttributeModifier> XILONEN_BASIC_SWORD_ATTRIBUTES = ImmutableMultimap.of(
            Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 6.0D, AttributeModifier.Operation.ADDITION),
            Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.4D, AttributeModifier.Operation.ADDITION)
    );

    private static final Multimap<Attribute, AttributeModifier> POLEARM_BASIC_ATTRIBUTES = ImmutableMultimap.of(
            Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 5.0D, AttributeModifier.Operation.ADDITION),
            Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.0D, AttributeModifier.Operation.ADDITION)
    );

    private static final Multimap<Attribute, AttributeModifier> POLEARM_NETHERITE_ATTRIBUTES = ImmutableMultimap.of(
            Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", 6.0D, AttributeModifier.Operation.ADDITION),
            Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", -2.0D, AttributeModifier.Operation.ADDITION)
    );

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot == EquipmentSlot.MAINHAND) {
            if (kind == Kind.THOUSAND_BLAZING_SUNS) {
                return isNetherite ? CLAYMORE_NETHERITE_ATTRIBUTES : CLAYMORE_BASIC_ATTRIBUTES;
            }
            if (kind == Kind.PEAK_PATROL_SONG || kind == Kind.OMNI || kind == Kind.SPLENDOR) {
                return !isNetherite
                        ? XILONEN_BASIC_SWORD_ATTRIBUTES
                        : MAVUIKA_SWORD_ATTRIBUTES;
            }
            if (kind == Kind.VORTEX || kind == Kind.ENGULFING_LIGHTNING) {
                return isNetherite ? POLEARM_NETHERITE_ATTRIBUTES : POLEARM_BASIC_ATTRIBUTES;
            }
        }
        return super.getDefaultAttributeModifiers(slot);
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, net.minecraft.world.item.enchantment.Enchantment enchantment) {
        if (kind == Kind.VORTEX && enchantment == net.minecraft.world.item.enchantment.Enchantments.BLOCK_FORTUNE) {
            return true;
        }
        if (kind == Kind.THOUSAND_BLAZING_SUNS || kind == Kind.PEAK_PATROL_SONG || kind == Kind.OMNI
                || kind == Kind.SPLENDOR || kind == Kind.VORTEX || kind == Kind.ENGULFING_LIGHTNING) {
            if (enchantment.category == net.minecraft.world.item.enchantment.EnchantmentCategory.WEAPON) {
                return true;
            }
        }
        return super.canApplyAtEnchantingTable(stack, enchantment);
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        if (kind == Kind.THOUSAND_BLAZING_SUNS || kind == Kind.PEAK_PATROL_SONG || kind == Kind.OMNI
                || kind == Kind.SPLENDOR || kind == Kind.VORTEX || kind == Kind.ENGULFING_LIGHTNING) {
            return true;
        }
        return super.isBookEnchantable(stack, book);
    }

    @Override
    public boolean canAttackBlock(net.minecraft.world.level.block.state.BlockState state, Level level, BlockPos pos, Player player) {
        if (player != null) {
            Kind k = getEffectiveKind(player.getMainHandItem());
            if (k == Kind.DAYBREAK || k == Kind.GUARDIAN || k == Kind.SPLENDOR || k == Kind.THOUSAND_FLOATING_DREAMS || k == Kind.TSARITSA_BOW || k == Kind.TSARITSA_SPEAR) {
                return false;
            }
        }
        return super.canAttackBlock(state, level, pos, player);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, net.minecraft.world.level.block.state.BlockState state) {
        Kind k = getEffectiveKind(stack);
        if (state.is(net.minecraft.world.level.block.Blocks.COBWEB)) {
            if (k == Kind.OMNI || k == Kind.THOUSAND_BLAZING_SUNS || k == Kind.PEAK_PATROL_SONG) {
                return 15.0F;
            }
        }
        if (k == Kind.DAYBREAK || k == Kind.GUARDIAN || k == Kind.SPLENDOR || k == Kind.THOUSAND_FLOATING_DREAMS || k == Kind.TSARITSA_BOW || k == Kind.TSARITSA_SPEAR) {
            return 0.0F;
        }
        return super.getDestroySpeed(stack, state);
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, net.minecraft.world.level.block.state.BlockState state, BlockPos pos, LivingEntity miningEntity) {
        if (!level.isClientSide() && level instanceof ServerLevel sl && miningEntity instanceof ServerPlayer sp
                && getEffectiveKind(stack) == Kind.ENGULFING_LIGHTNING
                && com.velorise.staves.element.RaidenManager.isRaidenCuttableWeed(state)) {
            com.velorise.staves.element.RaidenManager.handleNormalWeedMine(sl, sp, state, pos);
        }
        return super.mineBlock(stack, level, state, pos, miningEntity);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        Kind effKind = getEffectiveKind(stack);
        if (effKind == Kind.ENGULFING_LIGHTNING && !attacker.level().isClientSide() && attacker instanceof ServerPlayer sp) {
            com.velorise.staves.element.RaidenManager.cutWildGrassAlongSlash(sp.serverLevel(), sp, target.position(), 1.8D);
        }
        if (effKind == Kind.THOUSAND_FLOATING_DREAMS) {
            if (!attacker.level().isClientSide() && attacker instanceof ServerPlayer sp) {
                com.velorise.staves.element.NahidaManager.handleNormalAttack(sp);
            }
            return true;
        }
        if (effKind == Kind.TSARITSA_BOW || effKind == Kind.TSARITSA_SPEAR) {
            if (!attacker.level().isClientSide() && attacker instanceof ServerPlayer sp) {
                com.velorise.staves.element.TsaritsaManager.performNormalAttack(sp);
            }
            return true;
        }
        if (effKind == Kind.PEAK_PATROL_SONG) {
            if (!attacker.level().isClientSide() && attacker instanceof ServerPlayer sp) {
                com.velorise.staves.element.XilonenManager.onMeleeHit(sp, target, stack, getEffectiveNetherite(stack));
            }
            stack.hurtAndBreak(1, attacker, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            return true;
        }
        if (effKind == Kind.THOUSAND_BLAZING_SUNS) {
            if (!attacker.level().isClientSide() && attacker instanceof ServerPlayer sp && sp.level() instanceof ServerLevel sl) {
                long now = sl.getServer().overworld().getGameTime();
                if (ElementalGaugeManager.isMavuikaAuraActive(sp.getUUID(), now)) {
                    ElementalGaugeManager.applyElement(sl, target, Element.PYRO, 1.0F, sp, 0.0F);
                    target.setSecondsOnFire(4);
                    sl.sendParticles(ParticleTypes.FLAME,
                            target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                            10, 0.28D, 0.3D, 0.28D, 0.04D);
                }
            }
            stack.hurtAndBreak(1, attacker, e -> e.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            return true;
        }
        return super.hurtEnemy(stack, target, attacker);
    }

    private static boolean isWideTooltipChar(char c) {
        return (c >= '\u2E80' && c <= '\u9FFF')
                || (c >= '\uAC00' && c <= '\uD7AF')
                || (c >= '\uF900' && c <= '\uFAFF')
                || (c >= '\uFF00' && c <= '\uFFEF');
    }

    private static double charTooltipUnits(char c) {
        if (c == 'i' || c == 'l' || c == '.' || c == ',' || c == ':' || c == ';' || c == '!' || c == '\'') {
            return 0.55D;
        }
        return Character.isUpperCase(c) ? 1.08D : 0.95D;
    }
}
