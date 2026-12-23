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
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.lang.reflect.Method;
import java.util.UUID;

public class BattleCameraManager {
    private static boolean inBattle = false;
    private static long battleStartTime = 0L;

    // Duración del enfoque al enemigo antes del corte limpio a la cámara de combate (1.6 segundos)
    private static final long INTRO_DURATION_MS = 1600;

    public static boolean isBattleCameraActive() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();

        if (battle == null || client.player == null || client.world == null) {
            inBattle = false;
            return false;
        }

        if (!inBattle) {
            inBattle = true;
            battleStartTime = System.currentTimeMillis();
        }

        // Sincronización nativa con la tecla R de Cobblemon:
        // Si el jugador presionó R para minimizar la BattleGUI (moverse/capturar),
        // client.currentScreen deja de ser BattleGUI y la cámara se desactiva al instante.
        return client.currentScreen instanceof BattleGUI;
    }

    public static CameraTransform computeTransform(float tickDelta) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();
        if (battle == null || client.player == null || client.world == null) return null;

        PokemonEntity ally = findBattlePokemon(client, battle, true, client.player.getUuid());
        PokemonEntity enemy = findBattlePokemon(client, battle, false, client.player.getUuid());

        if (enemy == null) return null;

        Vec3d enemyPos = enemy.getLerpedPos(tickDelta).add(0, enemy.getHeight() * 0.6, 0);
        Vec3d targetPos;
        Vec3d lookAtPos;

        long elapsed = System.currentTimeMillis() - battleStartTime;

        if (elapsed < INTRO_DURATION_MS || ally == null) {
            // FASE 1: Corte directo mostrando al Pokémon enemigo de frente
            Vec3d enemyForward = Vec3d.fromPolar(0, enemy.getYaw()).normalize();
            targetPos = enemyPos.add(enemyForward.multiply(2.8)).add(0, 0.5, 0);
            lookAtPos = enemyPos;
        } else {
            // FASE 2: Corte limpio detrás de tu Pokémon, más cerca para no chocar con bloques
            Vec3d allyPos = ally.getLerpedPos(tickDelta).add(0, ally.getHeight() * 0.55, 0);
            Vec3d dirToEnemy = enemyPos.subtract(allyPos);
            if (dirToEnemy.lengthSquared() < 0.0001) {
                dirToEnemy = new Vec3d(0, 0, 1);
            } else {
                dirToEnemy = dirToEnemy.normalize();
            }
            Vec3d sideOffset = new Vec3d(-dirToEnemy.z, 0, dirToEnemy.x).normalize();

            targetPos = allyPos
                    .subtract(dirToEnemy.multiply(2.8))
                    .add(sideOffset.multiply(0.6))
                    .add(0, 1.45, 0);

            lookAtPos = allyPos.lerp(enemyPos, 0.6);
        }

        Vec3d diff = lookAtPos.subtract(targetPos);
        double horizDist = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float targetYaw = (float) (MathHelper.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0f;
        float targetPitch = (float) (-(MathHelper.atan2(diff.y, horizDist) * (180.0 / Math.PI)));

        return new CameraTransform(targetPos, targetYaw, targetPitch);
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
