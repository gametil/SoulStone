# SoulStone

> **Shadow Monarch System with Unique Soul Extraction, Shadow Army AI & Custom 3D Resource Pack for Paper 1.21.x**

Inspired by *Solo Leveling*'s Shadow Monarch, **SoulStone** lets players forge a Soul Stone, extract defeated players' souls in PvP (`ARISE`), command a persistent Shadow Army with custom AI and shadow-skin transformation, and manage their army through an interactive GUI.

---

## Features

- **Shadow Extraction (`ARISE`):** Extract defeated players' souls automatically or from a world `SoulRemnant` with cinematic particle & sound effects.
- **Shadow Army & AI:** Summon, dismiss, and command up to 50 shadow soldiers (`ShadowSoldierAI`, `ShadowAnimationController`, `CombatProfile`) with hostile auto-defense and master teleport/follow behavior.
- **Shadow Skin Transformation:** Automatically transforms extracted player skins into shadow-armored variants (`ShadowSkinManager`, `ShadowSkinTransformer`, optional `SkinsRestorer` soft-depend).
- **Custom 3D Resource Packs:** Includes both Java Edition (`resourcepack/`) and Bedrock Edition (`bedrock_resourcepack/`) assets for the glowing Soul Stone (`CustomModelData: 10001`).
- **Crafting & Dissipation:** Custom shaped crafting recipe (`Amethyst Shard`, `Soul Sand`, `Nether Star`, `Obsidian`, `Crying Obsidian`) and configurable death dissipation rules.
- **Interactive GUIs:** Army management GUI (`SoulArmyGUI`) and in-game recipe viewer (`SoulStoneRecipeGUI`).

---

## Commands & Permissions

| Command | Aliases | Description | Permission |
| :--- | :--- | :--- | :--- |
| `/soulstone [give\|menu\|summon\|dismiss\|list\|reload]` | `/ss`, `/shadowarmy` | Master command for Soul Stone & Army GUI | `soulstone.use` |
| `/arise [all\|name]` | — | Summon your extracted shadow soldiers | `soulstone.use` |

- `soulstone.use` — Default: `true`
- `soulstone.extract` — Default: `true`
- `soulstone.admin` — Default: `op`

---

## Project Structure

```text
├── src/
│   ├── main/
│   │   ├── java/com/roopkotha/soulstone/   # Plugin core, commands, AI, DB, GUI, skin & pack managers
│   │   └── resources/                      # plugin.yml & config.yml
│   └── test/java/com/roopkotha/soulstone/  # Automated acceptance & regression tests
├── resourcepack/                           # Java Edition 3D Soul Stone resource pack source
├── bedrock_resourcepack/                   # Bedrock Edition resource pack source
├── build_plugin.py                         # Python build script for compiling SoulStone JAR
└── build_packs.py                          # Python script for packaging Java & Bedrock resource packs
```

---

## Building from Source

1. Place your Paper `1.21.x` API JAR (and optional `SkinsRestorer` API JAR) inside a local `libs/` directory.
2. Run the build scripts (requires Python 3 and JDK 21+):
   ```bash
   python build_packs.py
   python build_plugin.py
   ```
3. Drop the generated `SoulStone-1.0.0.jar` into your Paper `plugins/` folder and restart the server.

---

## License

Released under the [MIT License](./LICENSE) by **ZODEX** ([github.com/gametil](https://github.com/gametil)).
