# Royal Casino (NeoForge 26.2)

Virtual-coin casino for servers and singleplayer. **No real money**: coins can't be bought, sold or cashed out.

## Build
1. Install a JDK 25 (Gradle can also download it through the toolchain resolver).
2. Copy `gradlew`, `gradlew.bat` and the `gradle/wrapper` folder from the official MDK
   (https://github.com/NeoForgeMDKs/MDK-26.2-ModDevGradle) into this folder.
3. `./gradlew build` -> the jar is in `build/libs/royalcasino-1.0.0.jar`.
4. Engine tests without Minecraft: `./gradlew runSelfTest`.

## Install
Drop the jar into `mods/` on a NeoForge 26.2 server or client. Config: `config/royalcasino.properties`.
Player data: `<game dir>/royalcasino/players.tsv`.

## Play
`/casino help` lists everything. Operators (permission level 2+) get `/casino admin ...`
(give/take/set, ban/unban, limit, enable/disable, reload).
