# Speedrun • Minecraft Java 26.4

В архиве два JAR, инструкции, данные сборки и контрольные суммы. Устанавливай только нужные файлы, старую копию соответствующего JAR убери.

## Сервер Paper

- `SpeedrunPlugin-*.jar` положи в `plugins/` сервера Paper 26.4 с Java 25. Перезапусти сервер.
- Для графической рулетки и HUD игроки ставят `SpeedrunClient-*.jar` и [Fabric API для 26.4](https://github.com/FabricMC/fabric-api/releases/tag/0.169.3%2B26.4) в папку `mods/` клиента Fabric. Нужен Fabric Loader 0.20.1 или новее.
- Ванильные клиенты могут подключаться без мода. На сам сервер Paper Fabric не ставится.

## «Открыть для сети»

- Хозяин устанавливает мод и Fabric API, открывает мир через **Esc → Открыть для сети**. Гости с модом видят HUD и рулетку; гости без мода могут участвовать.
- Гости: `/speedrun join` перед каждым новым забегом. Хозяин или оператор: `/speedrun start random`. Чтобы сразу выбрать предмет: `/speedrun start minecraft:diamond`.
- Пауза, продолжение, остановка: `/speedrun pause`, `/speedrun resume`, `/speedrun stop`.
- Paper умеет создавать чистые временные миры; LAN играет в открытом мире и не сбрасывает его.

Обычно отсчёт занимает 10 секунд. На существующей установке Paper продолжает действовать `game.countdown` из `config.yml`.

Подробности: [Paper](PAPER.md) и [Fabric](FABRIC.md). Контрольные суммы: `sha256sum -c SHA256SUMS.txt`; на Windows для отдельного файла можно использовать `Get-FileHash -Algorithm SHA256`.
