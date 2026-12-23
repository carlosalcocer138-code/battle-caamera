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

import java.lang.reflect.Method;
import java.util.UUID;

public class BattleCameraManager {
    private static boolean inBattle = false;
    private static long battleStartTime = 0L;

    // Anclas para que la cámara no tiemble ni gire feo si un Pokémon se mueve de lado
    private static UUID lastAllyUuid = null;
    private static UUID lastEnemyUuid = null;
    private static Vec3d anchorAllyPos = null;
    private static Vec3d anchorEnemyPos = null;

    // Duración del enfoque al enemigo antes del corte limpio a la cámara de combate (1.6 segundos)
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
        lastAllyUuid = null;
        lastEnemyUuid = null;
        anchorAllyPos = null;
        anchorEnemyPos = null;
    }

    public static CameraTransform computeTransform(float tickDelta) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();
        if (battle == null || client.player == null || client.world == null) return null;

        PokemonEntity ally = findBattlePokemon(client, battle, true, client.player.getUuid());
        PokemonEntity enemy = findBattlePokemon(client, battle, false, client.player.getUuid());

        if (enemy == null) return null;

        Vec3d liveEnemyPos = enemy.getLerpedPos(tickDelta).add(0, enemy.getHeight() * 0.6, 0);
        updateAnchors(ally, enemy, tickDelta, liveEnemyPos);

        Vec3d stableEnemyPos = anchorEnemyPos != null ? anchorEnemyPos : liveEnemyPos;
        Vec3d targetPos;
        Vec3d lookAtPos;

        long elapsed = System.currentTimeMillis() - battleStartTime;

        if (elapsed < INTRO_DURATION_MS || ally == null) {
            // FASE 1: Corte directo mostrando al Pokémon enemigo de frente
            Vec3d enemyForward = Vec3d.fromPolar(0, enemy.getYaw()).normalize();
            targetPos = liveEnemyPos.add(enemyForward.multiply(2.8)).add(0, 0.5, 0);
            targetPos = resolveCameraPosition(client, liveEnemyPos, targetPos, enemyForward.multiply(2.8).add(0, 0.5, 0));
            lookAtPos = liveEnemyPos;
        } else {
            Vec3d liveAllyPos = ally.getLerpedPos(tickDelta).add(0, ally.getHeight() * 0.55, 0);
            Vec3d stableAllyPos = anchorAllyPos != null ? anchorAllyPos : liveAllyPos;

            Vec3d dirToEnemy = stableEnemyPos.subtract(stableAllyPos);
            if (dirToEnemy.lengthSquared() < 0.0001) {
                dirToEnemy = new Vec3d(0, 0, 1);
            } else {
                dirToEnemy = dirToEnemy.normalize();
            }

            Vec3d sideOffset = new Vec3d(-dirToEnemy.z, 0, dirToEnemy.x).normalize();
            lookAtPos = liveAllyPos.lerp(liveEnemyPos, 0.55);

            // Candidatos detrás de tu Pokémon (evitando bloques que tapen)
            Vec3d backBase = dirToEnemy.multiply(-2.8).add(0, 1.45, 0);
            Vec3d[] candidates = new Vec3d[]{
                    liveAllyPos.add(backBase).add(sideOffset.multiply(0.55)),
                    liveAllyPos.add(backBase).subtract(sideOffset.multiply(0.55)),
                    liveAllyPos.add(dirToEnemy.multiply(-2.2)).add(0, 2.2, 0),
                    liveAllyPos.add(dirToEnemy.multiply(-1.6)).add(0, 1.2, 0)
            };

            targetPos = pickUnobstructedPosition(client, lookAtPos, liveAllyPos, candidates);
        }

        Vec3d diff = lookAtPos.subtract(targetPos);
        double horizDist = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float targetYaw = (float) (MathHelper.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0f;
        float targetPitch = (float) (-(MathHelper.atan2(diff.y, horizDist) * (180.0 / Math.PI)));

        return new CameraTransform(targetPos, targetYaw, targetPitch);
    }

    private static void updateAnchors(PokemonEntity ally, PokemonEntity enemy, float tickDelta, Vec3d liveEnemyPos) {
        UUID currentEnemyUuid = enemy.getUuid();
        if (!currentEnemyUuid.equals(lastEnemyUuid) || anchorEnemyPos == null) {
            lastEnemyUuid = currentEnemyUuid;
            anchorEnemyPos = liveEnemyPos;
        } else {
            // Corrección muy lenta solo si el combate se desplaza de zona, ignorando pasitos laterales
            double dist = anchorEnemyPos.distanceTo(liveEnemyPos);
            if (dist > 4.5) {
                anchorEnemyPos = anchorEnemyPos.lerp(liveEnemyPos, 0.25);
            }
        }

        if (ally != null) {
            UUID currentAllyUuid = ally.getUuid();
            Vec3d liveAllyPos = ally.getLerpedPos(tickDelta).add(0, ally.getHeight() * 0.55, 0);
            if (!currentAllyUuid.equals(lastAllyUuid) || anchorAllyPos == null) {
                lastAllyUuid = currentAllyUuid;
                anchorAllyPos = liveAllyPos;
            } else {
                double dist = anchorAllyPos.distanceTo(liveAllyPos);
                if (dist > 4.5) {
                    anchorAllyPos = anchorAllyPos.lerp(liveAllyPos, 0.25);
                }
            }
        }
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

        // Último recurso: recortar también desde el punto de mira para no meter la cámara dentro de un bloque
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
                // Deja un pequeño margen de 0.25 bloques delante del muro
                return hitPos.add(dir.normalize().multiply(0.25));
            }
            return hitPos;
        }
        return end;
    }

    private static PokemonEntity findBattlePokemon(MinecraftClient client, ClientBattle battle, boolean findAlly, UUID playerUuid) {
        PokemonEntity fromSide1 = searchSide(client, battle.getSide1().getActors(), findAlly, playerUuid);
        if (fromSide1 != null) return fromSide1;
        return searchSide(client, battle.getSide2().getActors(), findAlly, playerUuid);
    }

    private static PokemonEntity searchSide(MinecraftClient client, Iterable<ClientBattleActor> actors, boolean findAlly, UUID playerUuid) {
        for (ClientBattleActor actor : actors) {
            boolean isMe = actor.getUuid().equals(playerUuid);
            if (isMe == findAlly && !actor.getActivePokemon().isEmpty()) {
                ActiveClientBattlePokemon active = actor.getActivePokemon().get(0);
                ClientBattlePokemon battlePokemon = active.getBattlePokemon();
                PokemonEntity resolved = resolveEntity(active, battlePokemon);
                if (resolved != null) {
                    return resolved;
                }
                if (client.world != null) {
                    PokemonEntity nearest = findNearestPokemon(client, actor.getUuid());
                    if (nearest != null) {
                        return nearest;
                    }
                }
            }
        }
        return null;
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

    private static PokemonEntity findNearestPokemon(MinecraftClient client, UUID ownerUuid) {
        if (client.world == null || client.player == null) return null;
        PokemonEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity entity : client.world.getEntities()) {
            if (entity instanceof PokemonEntity pe) {
                UUID owner = pe.getOwnerUuid();
                boolean ownerMatches = ownerUuid.equals(client.player.getUuid())
                        ? client.player.getUuid().equals(owner)
                        : owner == null;
                if (ownerMatches) {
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
