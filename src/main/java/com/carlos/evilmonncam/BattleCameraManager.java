package com.carlos.evilmonncam;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.ClientBattleActor;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.UUID;

public class BattleCameraManager {
    private static boolean inBattle = false;
    private static long battleStartTime = 0L;

    private static Vec3d currentCamPos = null;
    private static float currentYaw = 0f;
    private static float currentPitch = 0f;

    // Duración del enfoque inicial al enemigo en milisegundos (1.8 segundos)
    private static final long INTRO_DURATION_MS = 1800;

    public static boolean isBattleCameraActive() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();

        if (battle == null || client.player == null || client.world == null) {
            inBattle = false;
            currentCamPos = null;
            return false;
        }

        if (!inBattle) {
            inBattle = true;
            battleStartTime = System.currentTimeMillis();
            currentCamPos = client.gameRenderer.getCamera().getPos();
            currentYaw = client.player.getYaw();
            currentPitch = client.player.getPitch();
        }
        return true;
    }

    public static CameraTransform computeTransform(float tickDelta) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        MinecraftClient client = MinecraftClient.getInstance();
        if (battle == null || client.player == null) return null;

        PokemonEntity ally = findBattlePokemon(battle, true, client.player.getUuid());
        PokemonEntity enemy = findBattlePokemon(battle, false, client.player.getUuid());

        if (enemy == null) return null;

        Vec3d enemyPos = enemy.getLerpedPos(tickDelta).add(0, enemy.getHeight() * 0.6, 0);
        Vec3d targetPos;
        Vec3d lookAtPos;

        long elapsed = System.currentTimeMillis() - battleStartTime;

        if (elapsed < INTRO_DURATION_MS || ally == null) {
            // FASE 1: Enfoque cercano de frente al Pokémon enemigo
            Vec3d enemyForward = Vec3d.fromPolar(0, enemy.getYaw()).normalize();
            targetPos = enemyPos.add(enemyForward.multiply(3.8)).add(0, 0.8, 0);
            lookAtPos = enemyPos;
        } else {
            // FASE 2: Vista clásica alejada viendo a ambos Pokémon
            Vec3d allyPos = ally.getLerpedPos(tickDelta).add(0, ally.getHeight() * 0.5, 0);
            Vec3d dirToEnemy = enemyPos.subtract(allyPos).normalize();
            Vec3d sideOffset = new Vec3d(-dirToEnemy.z, 0, dirToEnemy.x).normalize();

            // Detrás de tu Pokémon, un poco a un lado y elevado
            targetPos = allyPos
                    .subtract(dirToEnemy.multiply(4.2))
                    .add(sideOffset.multiply(2.0))
                    .add(0, 2.2, 0);

            // Mirando al punto medio entre ambos Pokémon
            lookAtPos = allyPos.lerp(enemyPos, 0.55);
        }

        Vec3d diff = lookAtPos.subtract(targetPos);
        double horizDist = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float targetYaw = (float) (MathHelper.atan2(diff.z, diff.x) * (180.0 / Math.PI)) - 90.0f;
        float targetPitch = (float) (-(MathHelper.atan2(diff.y, horizDist) * (180.0 / Math.PI)));

        double smoothFactor = 0.08;
        if (currentCamPos == null) {
            currentCamPos = targetPos;
            currentYaw = targetYaw;
            currentPitch = targetPitch;
        } else {
            currentCamPos = currentCamPos.lerp(targetPos, smoothFactor);
            currentYaw = MathHelper.lerpAngleDegrees((float) smoothFactor, currentYaw, targetYaw);
            currentPitch = MathHelper.lerp((float) smoothFactor, currentPitch, targetPitch);
        }

        return new CameraTransform(currentCamPos, currentYaw, currentPitch);
    }

    private static PokemonEntity findBattlePokemon(ClientBattle battle, boolean findAlly, UUID playerUuid) {
        for (ClientBattleActor actor : battle.getSide1().getActors()) {
            boolean isMe = actor.getUuid().equals(playerUuid);
            if (isMe == findAlly && !actor.getActivePokemon().isEmpty()) {
                ActiveClientBattlePokemon active = actor.getActivePokemon().get(0);
                if (active.getBattlePokemon() != null && active.getBattlePokemon().getEntity() != null) {
                    return active.getBattlePokemon().getEntity();
                }
            }
        }
        for (ClientBattleActor actor : battle.getSide2().getActors()) {
            boolean isMe = actor.getUuid().equals(playerUuid);
            if (isMe == findAlly && !actor.getActivePokemon().isEmpty()) {
                ActiveClientBattlePokemon active = actor.getActivePokemon().get(0);
                if (active.getBattlePokemon() != null && active.getBattlePokemon().getEntity() != null) {
                    return active.getBattlePokemon().getEntity();
                }
            }
        }
        return null;
    }

    public record CameraTransform(Vec3d pos, float yaw, float pitch) {}
}
