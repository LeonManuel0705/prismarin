// PRISMARIN, Copyright (C) 2026 Leon Manuel Töpper. Additional terms: NOTICE in https://github.com/LeonManuel0705/prismarin
// SPDX-License-Identifier: GPL-3.0-only
package net.prismarin.lobby.npc;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import net.prismarin.core.gui.ItemBuilder;
import net.prismarin.lobby.LobbyPlugin;
import net.prismarin.lobby.api.LobbyNpc;
import net.prismarin.lobby.util.ConfigText;
import net.prismarin.shared.skin.SkinTextures;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.EulerAngle;

@Singleton
public final class NpcBodies {

    static final String KEY = "lobby-npc";

    private static final EquipmentSlot[] STAND_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND};

    private final LobbyPlugin plugin;
    private final NamespacedKey key;
    private final Map<String, Boolean> usable = new ConcurrentHashMap<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    @Inject
    public NpcBodies(LobbyPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, KEY);
    }

    public boolean usable(String type) {
        return usable.computeIfAbsent(type, NpcBodies::spawnable);
    }

    public boolean mannequins() {
        return usable(NpcBodyType.MANNEQUIN);
    }

    public NpcBodyType.Choice choice(LobbyNpc npc, String fallback) {
        NpcBodyType.Choice choice = NpcBodyType.choose(npc.entity(), fallback, this::usable);
        choice.warning().ifPresent(problem -> warnOnce(npc.id() + ".entity", "npcs." + npc.id() + ": " + problem));
        return choice;
    }

    public Entity spawn(LobbyNpc npc, Location at, String fallback) {
        try {
            return spawn(choice(npc, fallback), npc, at);
        } catch (LinkageError e) {
            if (!Boolean.TRUE.equals(usable.put(NpcBodyType.MANNEQUIN, false))) {
                throw e;
            }
            plugin.getLogger().log(Level.WARNING, "This Paper build has an older mannequin API, NPCs are shown as "
                    + fallback + " until Paper is updated", e);
            return spawn(choice(npc, fallback), npc, at);
        }
    }

    private Entity spawn(NpcBodyType.Choice choice, LobbyNpc npc, Location at) {
        EntityType type = type(choice.type());
        if (type == null || type.getEntityClass() == null || at.getWorld() == null) {
            return null;
        }
        Entity body = at.getWorld().spawn(at, type.getEntityClass(), false, entity -> {
            prepare(entity, npc);
            if (choice.mannequin()) {
                MannequinLook.apply(entity, npc, this::warnOnce);
            } else {
                wearSkin(entity, npc);
            }
        });
        if (body != null && body.isValid()) {
            face(body, at.getYaw(), at.getPitch());
            if (body instanceof LivingEntity living) {
                living.setBodyYaw(at.getYaw());
            }
        }
        return body;
    }

    public void mark(Entity entity, String id) {
        entity.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
    }

    public Optional<String> marked(Entity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(entity.getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    public void face(Entity body, float yaw, float pitch) {
        if (body instanceof ArmorStand stand) {
            stand.setRotation(yaw, 0.0f);
            stand.setHeadPose(new EulerAngle(Math.toRadians(pitch), 0.0d, 0.0d));
            return;
        }
        body.setRotation(yaw, pitch);
    }

    public void forget(String id) {
        warned.removeIf(entry -> entry.startsWith(id + "."));
    }

    public void forgetAll() {
        warned.clear();
    }

    void warnOnce(String topic, String message) {
        if (warned.add(topic)) {
            plugin.getLogger().warning(NpcsFile.FILE_NAME + ": " + message);
        }
    }

    private void prepare(Entity entity, LobbyNpc npc) {
        entity.setPersistent(false);
        entity.setInvulnerable(true);
        entity.setSilent(true);
        entity.setGravity(false);
        entity.setCustomNameVisible(false);
        mark(entity, npc.id());
        if (entity instanceof LivingEntity living) {
            living.setAI(false);
            living.setCollidable(false);
            living.setCanPickupItems(false);
            living.setRemoveWhenFarAway(false);
            equip(living, npc);
        }
        if (entity instanceof ArmorStand stand) {
            stand.setArms(true);
            stand.setBasePlate(false);
            stand.setDisabledSlots(STAND_SLOTS);
        }
    }

    private void equip(LivingEntity living, LobbyNpc npc) {
        EntityEquipment equipment = living.getEquipment();
        if (equipment == null) {
            return;
        }
        npc.equipment().forEach((slot, material) -> {
            Optional<String> target = NpcBodyType.slot(slot);
            Optional<Material> item = ConfigText.material(material);
            if (target.isEmpty() || item.isEmpty()) {
                warnOnce(npc.id() + ".equipment." + slot, "npcs." + npc.id() + ".equipment." + slot + ": '" + material
                        + "' is no item for a known slot and is left out");
                return;
            }
            equipment.setItem(EquipmentSlot.valueOf(target.get()), new ItemStack(item.get()));
        });
    }

    private void wearSkin(Entity entity, LobbyNpc npc) {
        boolean ownHead = npc.equipment().keySet().stream()
                .anyMatch(slot -> NpcBodyType.slot(slot).filter(EquipmentSlot.HEAD.name()::equals).isPresent());
        if (ownHead || !(entity instanceof LivingEntity living) || living.getEquipment() == null) {
            return;
        }
        ItemBuilder head = ItemBuilder.of(Material.PLAYER_HEAD);
        SkinTextures.parse(npc.skin().value()).ifPresent(skin -> head.headTexture(skin.hash()));
        living.getEquipment().setHelmet(head.build());
    }

    private static boolean spawnable(String type) {
        EntityType found = type(type);
        return found != null && found != EntityType.PLAYER && found.isAlive() && found.isSpawnable()
                && found.getEntityClass() != null;
    }

    private static EntityType type(String type) {
        try {
            return Registry.ENTITY_TYPE.get(NamespacedKey.minecraft(type));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
