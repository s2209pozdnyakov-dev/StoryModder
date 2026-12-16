package com.storymodder.story;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Puts story characters into the world as named, harmless villagers. */
public final class NpcSpawner {
    /** Key in the entity's persistent data that marks it as a story character (value = character name). */
    public static final String TAG = "storymodder_npc";

    private NpcSpawner() {
    }

    /** Moves the character's villager next to the player, or creates a new one if it cannot be found. */
    public static void spawnOrMove(ServerPlayer player, StoryState.StoryCharacter npc) {
        ServerLevel level = player.serverLevel();
        Vec3 spot = findSpot(level, player);
        float yaw = yawToward(spot, player);

        Entity existing = null;
        if (!npc.entityUuid.isEmpty()) {
            try {
                existing = level.getEntity(UUID.fromString(npc.entityUuid));
            } catch (IllegalArgumentException ignored) {
                // broken uuid in the save file, a new villager will be created
            }
        }
        if (existing instanceof Villager villager && villager.isAlive()) {
            villager.moveTo(spot.x, spot.y, spot.z, yaw, 0.0F);
            villager.setYHeadRot(yaw);
            villager.setYBodyRot(yaw);
            return;
        }

        Villager villager = EntityType.VILLAGER.create(level);
        if (villager == null) {
            return;
        }
        villager.moveTo(spot.x, spot.y, spot.z, yaw, 0.0F);
        villager.setYHeadRot(yaw);
        villager.setYBodyRot(yaw);
        villager.setCustomName(Component.literal(npc.name).withStyle(ChatFormatting.GOLD));
        villager.setCustomNameVisible(true);
        villager.setPersistenceRequired();
        villager.setNoAi(true);
        villager.setInvulnerable(true);
        villager.getPersistentData().putString(TAG, npc.name);

        // Remember the uuid BEFORE the entity joins the world, so the duplicate check lets it through.
        npc.entityUuid = villager.getUUID().toString();
        level.addFreshEntity(villager);
    }

    /** A free spot about three blocks in front of the player (falls back to the player's own position). */
    public static Vec3 findSpot(ServerLevel level, ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        double dx = look.x;
        double dz = look.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.01) {
            dx = 0.0;
            dz = 1.0;
        } else {
            dx /= len;
            dz /= len;
        }
        double[] distances = {3.0, 2.0, 4.0, 1.5};
        int[] offsets = {0, 1, -1, 2, -2, 3, -3};
        for (double dist : distances) {
            BlockPos base = BlockPos.containing(player.getX() + dx * dist, player.getY(), player.getZ() + dz * dist);
            for (int dy : offsets) {
                BlockPos pos = base.above(dy);
                if (isStandable(level, pos)) {
                    return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                }
            }
        }
        return player.position();
    }

    /** Rotation (degrees) that makes something standing at spot look at the player. */
    public static float yawToward(Vec3 spot, ServerPlayer player) {
        return (float) (Mth.atan2(player.getZ() - spot.z, player.getX() - spot.x) * (180.0D / Math.PI)) - 90.0F;
    }

    private static boolean isStandable(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir()
                && level.getBlockState(pos.above()).isAir()
                && !level.getBlockState(pos.below()).isAir()
                && level.getBlockState(pos.below()).getFluidState().isEmpty();
    }
}
