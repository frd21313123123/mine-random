# SpeedrunClient

Необязательный HUD для Minecraft Java 26.4. Показывает цель на языке клиента, время, состояние забега и активный модификатор. Появляется только во время своего забега на сервере со SpeedrunPlugin 1.10.0+.

1. Установи [Fabric Loader для Minecraft 26.4](https://fabricmc.net/use/installer/).
2. Положи `SpeedrunClient-1.0.0.jar` и [Fabric API для 26.4](https://github.com/FabricMC/fabric-api/releases/tag/0.169.3%2B26.4) в папку `.minecraft/mods/`.
3. Запусти профиль Fabric. Игра и команды одинаковы с модом и без него.

На Paper-сервер ставится только `SpeedrunPlugin`, а не этот мод и не Fabric API. Любой игрок с обычным клиентом 26.4 может зайти и пользоваться TAB. Этот HUD не скачивает файлы, не передаёт инвентарь и не управляет забегом.

Сборка: Java 25 и Gradle 9.8.0, `gradle -p SpeedrunClient clean build`. В Actions мод и серверный JAR выкладываются в двух отдельных артефактах.
