# Evilmonn Battle Camera

Mod **client-side** para **Minecraft 1.21.1 (Fabric)** y **Cobblemon** que agrega una cámara cinematográfica clásica de combate sin modificar el sistema de turnos, daño ni la interfaz original de Cobblemon.

## Características
- **Enfoque inicial al enemigo**: al iniciar una batalla (por ejemplo, con `R`), la cámara se acerca suavemente al Pokémon rival.
- **Vista clásica de combate**: cuando sale tu Pokémon, la cámara se aleja en ángulo diagonal elevado detrás de él para mostrar a ambos Pokémon peleando.
- **Transición suave (`lerp`)**: al entrar y salir de la batalla no hay cortes bruscos.
- **100% Client-Side**: no requiere instalación en servidor.

## Cómo compilar
1. Abre esta carpeta en **IntelliJ IDEA** (o usa la terminal con Gradle).
2. Asegúrate de tener **Java 21**.
3. Ejecuta `./gradlew build`.
4. El `.jar` compilado aparecerá en `build/libs/`.
