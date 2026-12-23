package com.carlos.evilmonncam;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.client.battle.ClientBattlePokemon;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BattleCameraManager {
    private static boolean inBattle = false;
    private static long battleStartTime = 0L;

    // Anclas fijas para evitar que movimientos laterales de Pokémon cercanos muevan la cámara
    private static UUID lockedAllyUuid = null;
    private static UUID lockedEnemyUuid = null;
    private static Vec3d anchorAllyPos = null;
    private static Vec3d anchorEnemyPos = null;

    // Duración del enfoque frontal al enemigo antes del corte limpio a la cámara de combate (1.6 s)
    private static final long INTRO_DURATION_MS = 1600;

    public static boolean isBattleCameraActive() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();

        if (battle == null || client.player == null || client.world == null) {
            resetBattleState();
            return false;
        }

        if (!inBattle) {
            inBattle = true;
            battleStartTime = System.currentTimeMillis();
        }

        return client.currentScreen instanceof BattleGUI;
    }

    private static void resetBattleState() {
        inBattle = false;
        lockedAllyUuid = null;
        lockedEnemyUuid = null;
        anchorAllyPos = null;
        anchorEnemyPos = null;
    }

    public static CameraTransform computeTransform(float tickDelta) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();
        if (battle == null || client.player == null || client.world == null) return null;

        PokemonEntity ally = findBattlePokemon(client, battle, true, client.player.getUuid(), null);
        UUID selectedTargetUuid = resolveSelectedTargetUuid(client.currentScreen);
        PokemonEntity enemy = findBattlePokemon(client, battle, false, client.player.getUuid(), selectedTargetUuid);

        if (enemy == null) return null;

        Vec3d liveEnemyPos = enemy.getLerpedPos(tickDelta).add(0, enemy.getHeight() * 0.6, 0);
        Vec3d liveAllyPos = ally != null
                ? ally.getLerpedPos(tickDelta).add(0, ally.getHeight() * 0.55, 0)
                : null;

        updateLockedAnchors(ally, enemy, liveAllyPos, liveEnemyPos);

        Vec3d stableEnemyPos = anchorEnemyPos != null ? anchorEnemyPos : liveEnemyPos;
        Vec3d targetPos;
        Vec3d lookAtPos;

        long elapsed = System.currentTimeMillis() - battleStartTime;

        if (elapsed < INTRO_DURATION_MS || ally == null || liveAllyPos == null) {
            // FASE 1: Justo de frente a la cara del Pokémon enemigo (dirección hacia donde mira)
            Vec3d enemyFacing = enemy.getRotationVec(tickDelta);
            Vec3d frontDir = new Vec3d(enemyFacing.x, 0, enemyFacing.z);
            if (frontDir.lengthSquared() < 0.0001) {
                frontDir = Vec3d.fromPolar(0, enemy.getYaw());
                frontDir = new Vec3d(frontDir.x, 0, frontDir.z);
            }
            if (frontDir.lengthSquared() < 0.0001) {
                frontDir = new Vec3d(0, 0, 1);
            } else {
                frontDir = frontDir.normalize();
            }

            Vec3d offset = frontDir.multiply(2.8).add(0, 0.45, 0);
            Vec3d desiredFrontPos = stableEnemyPos.add(offset);
            targetPos = resolveCameraPosition(client, stableEnemyPos, desiredFrontPos, offset);
            lookAtPos = stableEnemyPos;
        } else {
            // FASE 2: Corte limpio a la cámara cinematográfica detrás de tu Pokémon
            Vec3d stableAllyPos = anchorAllyPos != null ? anchorAllyPos : liveAllyPos;

            Vec3d dirToEnemy = stableEnemyPos.subtract(stableAllyPos);
            if (dirToEnemy.lengthSquared() < 0.0001) {
                dirToEnemy = new Vec3d(0, 0, 1);
            } else {
                dirToEnemy = dirToEnemy.normalize();
            }

            Vec3d sideOffset = new Vec3d(-dirToEnemy.z, 0, dirToEnemy.x).normalize();
            lookAtPos = stableAllyPos.lerp(stableEnemyPos, 0.58);

            Vec3d backBase = dirToEnemy.multiply(-2.8).add(0, 1.45, 0);
            Vec3d[] candidates = new Vec3d[]{
                    stableAllyPos.add(backBase).add(sideOffset.multiply(0.55)),
                    stableAllyPos.add(backBase).subtract(sideOffset.multiply(0.55)),
                    stableAllyPos.add(dirToEnemy.multiply(-2.2)).add(0, 2.2, 0),
                    stableAllyPos.add(dirToEnemy.multiply(-1.6)).add(0, 1.2, 0)
            };

            targetPos = pickUnobstructedPosition(client, lookAtPos, stableAllyPos, candidates);
        }

        Vec3d diff = lookAtPos.subtract(targetPos);
        double horizDist = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float targetYaw = (float) (MathHelper.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0f;
        float targetPitch = (float) (-(MathHelper.atan2(diff.y, horizDist) * (180.0 / Math.PI)));

        return new CameraTransform(targetPos, targetYaw, targetPitch);
    }

    private static void updateLockedAnchors(PokemonEntity ally, PokemonEntity enemy, Vec3d liveAllyPos, Vec3d liveEnemyPos) {
        UUID currentEnemyUuid = enemy.getUuid();
        if (!currentEnemyUuid.equals(lockedEnemyUuid) || anchorEnemyPos == null) {
            lockedEnemyUuid = currentEnemyUuid;
            anchorEnemyPos = liveEnemyPos;
        }

        if (ally != null && liveAllyPos != null) {
            UUID currentAllyUuid = ally.getUuid();
            if (!currentAllyUuid.equals(lockedAllyUuid) || anchorAllyPos == null) {
                lockedAllyUuid = currentAllyUuid;
                anchorAllyPos = liveAllyPos;
            }
        }
    }

    private static UUID resolveSelectedTargetUuid(Object screen) {
        if (screen == null) return null;
        String[] memberNames = {"getSelectedPokemon", "getTargetPokemon", "selectedPokemon", "targetPokemon"};
        for (String name : memberNames) {
            Object candidate = invokeOrRead(screen, name);
            if (candidate != null) {
                Object uuidObj = invokeOrRead(candidate, "getUuid");
                if (uuidObj instanceof UUID uuid) {
                    return uuid;
                }
                Object pokemonObj = invokeOrRead(candidate, "getPokemon");
                if (pokemonObj != null) {
                    Object pUuid = invokeOrRead(pokemonObj, "getUuid");
                    if (pUuid instanceof UUID uuid) {
                        return uuid;
                    }
                }
            }
        }
        return null;
    }

    private static Object invokeOrRead(Object target, String name) {
        try {
            Method m = target.getClass().getMethod(name);
            return m.invoke(target);
        } catch (ReflectiveOperationException ignored) {
        }
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            try {
                Field f = clazz.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (ReflectiveOperationException ignored) {
                clazz = clazz.getSuperclass();
            }
        }
        return null;
    }

    private static Vec3d pickUnobstructedPosition(MinecraftClient client, Vec3d lookAtPos, Vec3d allyPos, Vec3d[] candidates) {
        Vec3d bestPos = candidates[0];
        double bestClearance = -1.0;

        for (Vec3d candidate : candidates) {
            Vec3d clipped = clipAgainstBlocks(client, allyPos, candidate);
            double clearance = clipped.distanceTo(allyPos);
            if (clearance >= 1.8) {
                return clipped;
            }
            if (clearance > bestClearance) {
                bestClearance = clearance;
                bestPos = clipped;
            }
        }

        return clipAgainstBlocks(client, lookAtPos, bestPos);
    }

    private static Vec3d resolveCameraPosition(MinecraftClient client, Vec3d origin, Vec3d desired, Vec3d fallbackOffset) {
        Vec3d clipped = clipAgainstBlocks(client, origin, desired);
        if (clipped.distanceTo(origin) < 1.0) {
            return clipAgainstBlocks(client, origin, origin.add(fallbackOffset.multiply(0.5)));
        }
        return clipped;
    }

    private static Vec3d clipAgainstBlocks(MinecraftClient client, Vec3d start, Vec3d end) {
        if (client.world == null) return end;
        RaycastContext context = new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                client.player
        );
        BlockHitResult hit = client.world.raycast(context);
        if (hit.getType() == HitResult.Type.BLOCK) {
            Vec3d hitPos = hit.getPos();
            Vec3d dir = start.subtract(hitPos);
            if (dir.lengthSquared() > 0.0001) {
                return hitPos.add(dir.normalize().multiply(0.25));
            }
            return hitPos;
        }
        return end;
    }

    private static PokemonEntity findBattlePokemon(MinecraftClient client, ClientBattle battle, boolean findAlly, UUID playerUuid, UUID preferredUuid) {
        List<PokemonEntity> candidates = new ArrayList<>();
        collectSideEntities(client, battle.getSide1().getActors(), findAlly, playerUuid, candidates);
        collectSideEntities(client, battle.getSide2().getActors(), findAlly, playerUuid, candidates);

        if (preferredUuid != null) {
            for (PokemonEntity pe : candidates) {
                if (preferredUuid.equals(pe.getUuid())) {
                    return pe;
                }
            }
        }

        UUID lockedUuid = findAlly ? lockedAllyUuid : lockedEnemyUuid;
        if (lockedUuid != null) {
            for (PokemonEntity pe : candidates) {
                if (lockedUuid.equals(pe.getUuid())) {
                    return pe;
                }
            }
        }

        if (!candidates.isEmpty()) {
            return candidates.get(0);
        }

        if (client.world != null && !findAlly) {
            return findNearestWildOrEnemyPokemon(client, preferredUuid);
        }
        return null;
    }

    private static void collectSideEntities(
            MinecraftClient client,
            Iterable<ClientBattleActor> actors,
            boolean findAlly,
            UUID playerUuid,
            List<PokemonEntity> out
    ) {
        for (ClientBattleActor actor : actors) {
            boolean isMe = actor.getUuid().equals(playerUuid);
            if (isMe == findAlly && !actor.getActivePokemon().isEmpty()) {
                for (ActiveClientBattlePokemon active : actor.getActivePokemon()) {
                    ClientBattlePokemon battlePokemon = active.getBattlePokemon();
                    PokemonEntity resolved = resolveEntity(active, battlePokemon);
                    if (resolved != null && !out.contains(resolved)) {
                        out.add(resolved);
                    }
                }
            }
        }
    }

    private static PokemonEntity resolveEntity(Object... candidates) {
        for (Object obj : candidates) {
            if (obj == null) continue;
            for (String methodName : new String[]{"getEntity", "getEntity$common", "getPokemonEntity"}) {
                try {
                    Method m = obj.getClass().getMethod(methodName);
                    Object res = m.invoke(obj);
                    if (res instanceof PokemonEntity pe) {
                        return pe;
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
        }
        return null;
    }

    private static PokemonEntity findNearestWildOrEnemyPokemon(MinecraftClient client, UUID preferredUuid) {
        if (client.world == null || client.player == null) return null;
        PokemonEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity entity : client.world.getEntities()) {
            if (entity instanceof PokemonEntity pe) {
                if (preferredUuid != null && preferredUuid.equals(pe.getUuid())) {
                    return pe;
                }
                if (pe.getOwnerUuid() == null) {
                    double d = pe.squaredDistanceTo(client.player);
                    if (d < bestDistSq) {
                        bestDistSq = d;
                        best = pe;
                    }
                }
            }
        }
        return best;
    }

    public record CameraTransform(Vec3d pos, float yaw, float pitch) {}
}
