# Gielinor Fleet Board for RuneLite

Open **Gielinor Fleet Board** from the RuneLite toolbar to play in
a resizable window with the interactive board, ports and drop logs. It saves
progress for the RuneLite character and reads that character's Loot Tracker.
Click a fleet on the board to select it, a port to inspect its connections, or
a section to open its drop log. Drag the map to pan and scroll to zoom.

The in-game overlay displays
72 board sections and highlights their boundaries as you approach them on land
or at sea. Right-click a numbered longship to select that fleet, or choose its
icon in the **Ports** tab. Then choose a destination port and move the fleet to
one of the connected sections. Right-click a section to open its drop log.
Fleets travel between sections that share a marked border, including
routes served by a section's local port. Enable RuneLite's Loot Tracker to record qualifying drops as you play.
Progress is saved on the device for each character.

For development, use a JDK (tested with JDK 21) and run `./gradlew test` or
`./gradlew run` (`gradlew.bat` on Windows). The latter starts a RuneLite client
with its own development profile. See RuneLite's [Jagex account setup guide](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).

## Credits and licensing

The original plugin code uses the [BSD 2-Clause license](LICENSE). The drop
catalog and item, NPC and mooring reference data were compiled from the
[Old School RuneScape Wiki](https://oldschool.runescape.wiki/), including its
[drop tables](https://oldschool.runescape.wiki/w/Drop_table) and
[mooring points](https://oldschool.runescape.wiki/w/Mooring_point). The Wiki's
[licensing terms](https://oldschool.runescape.wiki/w/RuneScape:Copyrights)
apply to adapted Wiki content in the bundled reference data. The overview uses
the map provided for the Gielinor board. Old School RuneScape is a Jagex game.

## Probar el plugin

1. Extrae el ZIP en una carpeta con permisos de escritura.
2. En Windows, abre **Run Gielinor Plugin.cmd**. Desde una terminal puedes ejecutar `gradlew.bat run`. El proyecto se compiló con JDK 21 y usa Java 11 como objetivo de compilación.
3. En el cliente de desarrollo, inicia sesión con tu personaje. Si usas una cuenta Jagex, abre **Jagex auth** y sigue la [guía de RuneLite](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).
4. Abre el mapa mundial de OSRS. Haz clic derecho en un barco y elige **Select Fleet** con su número. Inspecciona un puerto con **Fleet board** y elige una sección de destino. Haz clic derecho en una sección y elige **Open drop log**.
5. Acércate a una frontera en la superficie. Deberías ver las casillas doradas en el suelo. Puedes cambiar el color y activar o desactivar las capas desde la configuración de **Gielinor Fleet Board**.

El cliente de desarrollo guarda su configuración en `.runelite-dev-home`, dentro de este proyecto. La primera ejecución descarga las dependencias de RuneLite y puede tardar varios minutos.

## Jugar

- **Bag** registra depósitos de Miscellania y guarda un movimiento por cada 500.000 GP. Al llegar a un puerto, **Ports** muestra los destinos disponibles para una de tus flotas.
- **Log** muestra los drops con su imagen y fuente. Las tablas disponibles son **Pre-roll drops**, **Rare and unique drops**, **Tertiary drops** y **Armour and weapons**. Los drops válidos se comparten entre secciones. **Unlock permanently** mantiene la sección abierta al completar el registro.
- Mantén activo **Loot Tracker** en RuneLite para que el registro recoja los drops automáticamente.
- **Bag → Import browser game** acepta el archivo `gielinor-board.json` de **Export game**. La importación sustituye el guardado del personaje activo en el cliente de desarrollo.

## Verificación

Usa `gradlew.bat test` para ejecutar las pruebas de fronteras, movimientos, catálogo, importación y guardado. Para comprobar un caso en el cliente, abre el mapa en Fremennik, inspecciona Waterbirth Island desde Etceteria y verifica los marcadores al salir hacia una frontera. En Grimstone, **Pre-roll drops** incluye **Dragon metal sheet**.

Las actualizaciones del cliente normal pasan por la [revisión de Plugin Hub](https://github.com/runelite/plugin-hub#updating-a-plugin).
