# Evilmonn Battle Camera (v3)

Mod **client-side** para **Minecraft 1.21.1 (Fabric)** y **Cobblemon**.

## Cambios en v3
- **Sin conflicto con la tecla `R`**: se eliminó el keybind propio que robaba la tecla `R` a Cobblemon. Ahora la cámara se sincroniza automáticamente con el estado real de la batalla en `CobblemonClient`.
- **Sin temblores al moverte**: cuando la cámara cinematográfica está activa, se bloquean los cambios de perspectiva innecesarios y el cálculo de cámara ya no depende de la posición del jugador al caminar.
- **Corte limpio (sin zoom out / lerp desde el jugador)**: al iniciar combate muestra directamente al Pokémon enemigo de frente (1.6 s) y luego **salta en corte limpio** a la cámara cinematográfica detrás de tu Pokémon.
- **Más cerca y detrás de tu Pokémon**: la distancia se acercó (`2.8` bloques atrás, `0.6` al lado, `1.5` de altura) para que los bloques cercanos no estorben.
- **Mano oculta**: sigue ocultando la mano y objetos en primera persona durante la batalla.
