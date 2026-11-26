# DonutCore  (Paper 26.3 • Java 25)

Donut-SMP style core: /shop (crystal PvP, enchanted gear, redstone, building, decoration, coral...),
/sell GUI, /rtp GUI, /tpa suite, economy, homes, spawn, auction house and a sidebar scoreboard.

## Build
Requires JDK 25 and Gradle 9.1+ (IntelliJ bundles both).
    gradle build
Jar: build/libs/DonutCore.jar

No Java installed? Push this folder to a GitHub repo - the included workflow
(.github/workflows/build.yml) builds the jar; download it from the Actions tab > Artifacts.

## Install on play.hosting
1. Panel > Files > plugins/ > upload DonutCore.jar
2. Restart the server (Paper 26.3, Java 25).
3. Edit plugins/DonutCore/config.yml and shop.yml, then /donutcore reload.

## Commands
/shop [category]  /sell [hand|all]  /worth  /bal  /pay  /baltop  /eco (admin)
/rtp [overworld|nether|end]  /tpa  /tpahere  /tpaccept  /tpdeny  /tpcancel  /tpatoggle
/sethome  /home  /delhome  /homes  /spawn  /setspawn (admin)
/ah  /ah sell <price>  /ah mine  /scoreboard  /donutcore reload (admin)

## Permissions
donutcore.admin, donutcore.bypass.warmup, donutcore.bypass.cooldown (op by default)
donutcore.homes.<n> = allow n homes
