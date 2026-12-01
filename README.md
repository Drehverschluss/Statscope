<p align="center">
  <img src="src/main/resources/statscope.png" alt="Statscope" width="160">
</p>

<h1 align="center">Statscope</h1>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-5b8731">
  <img alt="NeoForge" src="https://img.shields.io/badge/NeoForge-21.1-e68c37">
  <img alt="License MIT" src="https://img.shields.io/badge/License-MIT-blue">
</p>

🗡️ **Item tooltips that read like an RPG.** Statscope is a NeoForge mod for Minecraft 1.21.1 (Java 21) that rebuilds the tooltips of weapons, armor, shields, jewelry and tools into fixed sections, like the item cards of Diablo or Path of Exile: a big core stat, base values, affixes, resistances, effects, legendary powers, sockets, enchantments, set bonus and spells, each in its own place. Details wait on Alt and Ctrl, and Shift compares the item with what you are wearing.

> **Client only.** Statscope is not needed on a server. If it is installed there, it does nothing.
>
> **Content only.** Background, frame and head of the tooltip come from [Tooltip Overhaul](https://www.curseforge.com/minecraft/mc-mods/tooltip-overhaul) (recommended, not required). Without it, Statscope uses the vanilla tooltip frame.
>
> **Read only.** Statscope never changes items, their data or files of other mods. Lines it does not know are kept, in their original order.

- Wiki: [github.com/Drehverschluss/Statscope/wiki](https://github.com/Drehverschluss/Statscope/wiki)
- CurseForge: [curseforge.com/minecraft/mc-mods/statscope](https://www.curseforge.com/minecraft/mc-mods/statscope)
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Statscope/issues)

## Screenshots

The same claymore without Statscope and in the four built-in styles:

![Before, Hybrid, Diablo, Path of Exile, Vanilla+](docs/images/styles-collage.png)

| Hybrid | Alt: abilities | Ctrl: info |
|---|---|---|
| ![Claymore in Hybrid](docs/images/hybrid-claymore.png) | ![Claymore with Alt](docs/images/hybrid-claymore-alt.png) | ![Claymore with Ctrl](docs/images/hybrid-claymore-ctrl.png) |

| Shift: compare (inline) | Compact | Side by side |
|---|---|---|
| ![Comparison inline](docs/images/compare-inline.png) | ![Comparison compact](docs/images/compare-compact.png) | ![Comparison side by side](docs/images/compare-side-by-side.png) |

| Robe with set bonus | Ring | Necklace | Bow |
|---|---|---|---|
| ![Robe with set bonus](docs/images/hybrid-robe-set-bonus.png) | ![Ring](docs/images/hybrid-ring.png) | ![Necklace](docs/images/hybrid-amulet.png) | ![Bow](docs/images/hybrid-bow.png) |

The attribute icons in these screenshots come from the resource packs [Icons](https://www.curseforge.com/minecraft/texture-packs/icons) by WeNAN Studios, [Icons – Armor & Food Remover](https://www.curseforge.com/minecraft/texture-packs/icons-armor-food-remover) by WeNAN Studios, [Attribute Icons (RPG Series)](https://www.curseforge.com/minecraft/texture-packs/attribute-icons-rpg-series-resource-pack) by daedelus_dev and my own Attribute Icons+Description Collection (see [CREDITS.md](CREDITS.md)); Statscope places the icon of any such pack in front of the value.

## How it works

Statscope only touches **equipment**: weapons, armor, shields, jewelry and tools. Whether an item counts as equipment comes from Apotheosis' loot category if Apotheosis is installed, otherwise from the item class, the equipment slot and the tags `c:tools` and `c:armors`; the tags `statscope:include` and `statscope:exclude` correct it. Every other item keeps its tooltip exactly as it is.

For equipment, Statscope switches NeoForge's attribute block off (`GatherSkippedAttributeTooltipsEvent`) and builds the values itself from the item's attribute modifiers, so it knows which part of a value comes from the item, an affix, a gem or an enchantment. In `RenderTooltipEvent.GatherComponents` (lowest priority, after all other mods) it sorts every line of the tooltip into sections, using the item data of the mods it knows and the translation keys of their lines, never the translated text. The result is drawn by Statscope's own tooltip components, so Tooltip Overhaul (or vanilla) draws the frame around it. A line that no rule matches goes to the "other" section, in its original order.

The result is cached per item, keys, style and language. A cached tooltip costs less than the same tooltip without Statscope, because NeoForge and other mods no longer build the attribute lines; a rebuild takes about one millisecond and only happens when something changes.

Statscope talks to optional mods only from its own `compat` classes, which are loaded only when the mod is there. If an integration throws, only that integration is switched off and logged once; the game goes on.

## Installation

1. Install NeoForge `21.1.267` or newer for Minecraft `1.21.1`.
2. Put `statscope-0.1.0.jar` into the `mods` folder of your **client**. A server does not need it.
3. Recommended: install Tooltip Overhaul for the frame and head of the tooltip.
4. Optional: any of the mods below; Statscope picks them up automatically.

| Mod | Tested version | Needed |
|---|---|---|
| Tooltip Overhaul | `2.1.1` | recommended (frame, head, rarity tier under the name, pinned tooltips) |
| Apotheosis (+ Placebo, Apothic Attributes) | `1.21.1-8.9.0` | optional (affixes, sockets, gems, resistances, legendary powers) |
| Spell Engine (+ Spell Power) | `1.10.9+1.21.1` | optional (spells, passives, set bonuses, caster gear) |
| RarityCore | `1211.14.9` | optional (rarity tier with stars) |
| Curios API | `9.5.1+1.21.1` | optional (values of rings and necklaces, ring comparison; also through Accessories' Curios compat layer `0.1.13`) |
| Accessories | `1.1.0-beta.54+1.21.1` | optional (its lines are sorted in; ring values and comparison need the Curios API) |
| Better Combat | `2.4.0+1.21.1` | optional (weapon kind, attack range, two-handed) |
| Dungeon Difficulty | `3.9.2+1.21.1` | optional (power level) |
| Afterwear | `1.2.1+1.21.1` | optional (integrity of worn items) |
| Icon Leading Tooltip | `1.0.8` | optional (works side by side) |

All integrations are optional. Without them, the matching part of the tooltip is simply not there.

## What it does

### Sections

From top to bottom (every section only shows when it has content):

- **Type line:** slot, two-handed, power level, enchantment slots. With Tooltip Overhaul, the rarity tier with its stars sits right under the item name ("Legendary ★★★★★"), in Tooltip Overhaul's rating line.
- **Core stats** in large print, chosen per kind of item: Attack Damage, Attack Speed and Attack Range for melee weapons, Ranged Damage and Pull Time for bows, every spell school of a staff (equal values folded into one line: "+5 Spell Power" with the schools below), Armor with Toughness, Max Health and Max Mana for armor and robes. Only numbers from the item itself and its power level, no DPS. Jewelry and tools have no big core stat.
- **Base values:** the other attributes of the item, each with its icon in front. Values that only affixes or gems give stand with the affixes.
- **Affixes, resistances, effects, legendary power** (Apotheosis): stat affixes with ◆ and ★ for rolls above the maximum (with a gem on the same value: affix and gem together), values and bonuses only a gem gives with ◇, damage reductions in their own section, legendary powers with name and description.
- **Sockets** with the gem image and its name, empty sockets as ◇; Ctrl shows the bonus with its effective value.
- **Enchantments** with name and level as in the game; Ctrl shows their real numbers ("+3 Attack Damage"), read from the enchantment registry, including levels added by gems and affixes.
- **Set bonus** (Spell Engine): set name, pieces worn, active bonuses green, inactive grey.
- **Spells** in one line ("Spell: Flurry").
- **Other:** every line Statscope cannot place, in its original order.
- **Footer:** durability bar, integrity (Afterwear), Apotheosis' durability bonus, key hint.

Values that include affix or gem shares show the **total** in the "improved" color; the affix also has its own line in the affixes section, and Ctrl shows the breakdown ("21.2 base · +10 Perfect Ballast Gem · +9.5 Violent · +3 Sharpness V").

### Keys

| Key | Default | Shows |
|---|---|---|
| Tooltip: abilities | Left Alt | Spell details, passives, explanations of effects |
| Tooltip: info | Left Ctrl | Value ranges and rolls of affixes, affix names, breakdowns, power level factor, set pieces, descriptions of enchantments and attributes |
| Tooltip: compare with equipped | Left Shift | The comparison (below) |
| Tooltip: comparison mode | not bound | Switches compact → inline → side by side → off |
| Tooltip: style | not bound | Switches the style; the new name shows in the tooltip for two seconds |
| Tooltip: debug | not bound | Section, rule, file and source of every line |

All keys are in *Options → Controls → Statscope*.

### Comparison

Hold Shift on a piece of equipment to compare it with what you have equipped: weapons with the weapon in your hands (same category), tools by mining action, armor with the same slot, rings and necklaces with the Curios slots they fit (both ring slots). Three modes:

- **Inline** (default): ▲/▼ markers with the difference in every line, "new" badges, lost values and effects in one red line per section.
- **Compact:** a summary ("5 better · 6 new · 3 lost") and markers only at the core stats.
- **Side by side:** the equipped item's tooltip next to the hovered one; falls back to inline when there is no room.

Set bonuses are recounted for the swap ("Astral Regalia 2/4 → 3/4"), and two-handed weapons warn when they block a shield in the off hand. Tooltip Overhaul's own comparison on the same key is switched off.

### Styles

| Style | Look |
|---|---|
| **Hybrid** (default) | Centered type line and core stat, own sections for resistances and legendary powers, ornament separators |
| **Diablo** | Left aligned, big core stat, ◇/◆ bullets, legendary power as an orange paragraph, socket circles, durability as text |
| **Path of Exile** | Everything centered, core stats as properties ("Attack Damage: 43.7"), all affixes blue, "Grants Skill: Flurry" |
| **Vanilla+** | Minecraft's colors and headings ("When in Main Hand:", "Affixes:"), close to the game's own tooltip |

![The robe in all four styles](docs/images/styles-robe.png)

Your own styles are JSON files, see [Data-driven customization](#data-driven-customization).

### Helpers

- **Debug key:** while held, every section shows the rule, file, ident and source mod of its lines, and the dropped lines with their reason.
- `/statscope dump` writes the raw lines of the item in your main hand (with translation keys, colors, source and placement) to `config/statscope/dumps/`.
- `/statscope reload` reloads rule and style files without a restart (F3+T does the same).
- **Pinned tooltips** of Tooltip Overhaul show Statscope's sections too.

## Configuration

Client config `config/statscope-client.toml`, also in the config screen of the mod list:

| Section | Option | Meaning |
|---|---|---|
| | `enabled` | Rebuild equipment tooltips (default `true`); `false` leaves every tooltip as it is |
| | `style` | Active style: `hybrid` (default), `diablo`, `poe`, `vanilla_plus` or the file name of your own style |
| | `playerCanSwitchStyle` | Players may switch the style with the style key (default `true`) |
| | `keyHint` | Key hint at the bottom of the tooltip (default `true`) |
| | `showSectionLabels` | Test aid: section name and rule id at every line (default `false`) |
| | `debugKey` | The debug key works (default `true`) |
| | `rarityInHeader` | Rarity tier under the item name in Tooltip Overhaul's head (default `true`) |
| | `pinnedTooltips` | Tooltip Overhaul's pinned tooltips show Statscope's sections (default `true`) |
| `compare` | `mode` | `off`, `compact`, `inline` (default) or `side_by_side` |
| `compare` | `playerCanSwitchMode` | Players may switch the mode with the mode key (default `true`) |
| `compare` | `disableTooltipOverhaulCompare` | Switch off Tooltip Overhaul's own comparison (default `true`) |

## Data-driven customization

Everything Statscope decides is in files. Built-in files are resources, so a resource pack or another mod can add or replace them; files in `config/statscope/` lie on top (for modpacks). F3+T or `/statscope reload` reloads them.

| Location | Content |
|---|---|
| `assets/<namespace>/statscope/rules/*.json` | Rule files: kind of item → template, core stats per template, Apotheosis affix types → sections, translation keys and component classes of other mods' lines → sections, comparison partners, enchantment effects |
| `assets/<namespace>/statscope/styles/<id>.json` | Style files: order, alignment and grouping of the sections, core stat display, bullets, separators, sockets, colors, footer, comparison colors and glyphs, rarity in the head |
| `config/statscope/rules/*.json`, `config/statscope/styles/<id>.json` | The same for a modpack, on top of the resources |
| Item tags `statscope:include`, `statscope:exclude`, `statscope:template/<template>` | Make an item equipment, keep its own tooltip, or force a template (`melee`, `ranged`, `caster_weapon`, `armor`, `caster_armor`, `shield`, `jewelry`, `tool`) |

Every file has `"format": 1`. Rules are merged by `id`, so a pack only writes the entries it changes; `"disabled": true` switches a built-in rule off. Broken entries are logged with file and path and skipped. A line rule matches by translation key (`key`, `key_prefix`, `key_pattern`), component class, style or literal text and names its `section`, `visibility` (`always`, `alt`, `ctrl`, …) and optionally `replaced_by` (the line is dropped while Statscope shows the same data itself). The wiki has the full reference and a step-by-step guide to your own style.

## Mod compatibility

- **Tooltip Overhaul:** draws background, frame and head; Statscope adds the rarity tier to its rating line, builds its pinned tooltips and switches its comparison off (small mixins, each one optional; if one fails after an update, Statscope logs it and that part falls back). Without Tooltip Overhaul, the vanilla frame is used and the rarity tier moves into the type line.
- **Apotheosis:** affixes, sockets, gems, rarity and durability bonus are read from the item data; Apotheosis' own affix lines are replaced. Apotheosis' comparison on the same key: Statscope logs a hint once (unbind *Compare Equipment* or turn `Enable Equipment Comparisons` off).
- **Spell Engine / Spell Power:** spells, passives and set bonuses from the data, spell details on Alt; the spell schools from Spell Power's registry (magic schools only, also those of add-ons like More RPG Library) for caster gear and its core stats.
- **RarityCore:** rarity tier with stars in the head.
- **Curios API:** ring and necklace values with their slot, read like Curios does, and the comparison against the ring that is replaced (with two ring slots, the one Accessories would fill). This works with Curios itself and with Accessories through its Curios compat layer; then Accessories' own "When Equipped:" block is replaced by Statscope's values.
- **Accessories alone** (without the Curios API): its slot and attribute lines are sorted into the tooltip as they are, but there are no ring values from the data and no ring comparison.
- **Better Combat:** weapon kind, two-handed and attack range from the weapon data (computed like Better Combat does in combat).
- **Dungeon Difficulty, Afterwear:** power level and integrity, read from the item.
- **Icon Leading Tooltip:** keeps working for every other item; on equipment Statscope places the icons itself.
- **Quark, Modern Enchantments Limiter, Enchantment Descriptions, Durability Tooltip, Better Advanced Tooltips, Relics, Just Enough Effect Descriptions** and others: their lines are sorted into the matching section or replaced by Statscope's own.
- **SimplyTooltips** has to stay off for tooltip rendering (`enableTooltipRendering = false`), otherwise it replaces Tooltip Overhaul and Statscope on its items.

## Project layout

| Package | Content |
|---|---|
| `com.drehverschluss.statscope` | `Statscope` (common entry point, does nothing on a server) and `StatscopeClient` (client entry point) |
| `core` | Mod independent model without NeoForge classes: line classifier, rules and styles with their codecs, cache, comparison, enchantment values, hybrid and text views |
| `client` | Event handlers, attribute reader, equipment detection, keys, config, commands, rule and style loader, side-by-side comparison |
| `client.render` | The tooltip components that draw the hybrid view |
| `compat.*` | Optional integrations (Afterwear, Apotheosis, Better Combat, Curios, Dungeon Difficulty, RarityCore, Spell Engine, Tooltip Overhaul with its mixins); only loaded when the mod is installed |

## Development

Requires Java 21.

- The optional mods are compiled against from public Maven repositories (Shadows of Fire Maven for Apotheosis, Apothic Attributes and Placebo, Modrinth Maven for Spell Engine, Spell Power, RarityCore and Curios). Everything else is reached through data, translation keys or reflection. No local jars are needed to build.
- For the dev runs, every jar in `libs/test/` (git-ignored) is added via `localRuntime`, so `runClient` behaves like a modpack. Put the mods you want to test with there.
- Optional: `local.properties` (see `local.properties.example`) with `packMirror` adds the runs `runPackClient` and `runPackServer`, which start a whole modpack folder with Statscope from the sources.

```
./gradlew build        # jar in build/libs, runs the unit tests
./gradlew runClient    # dev client (game directory run/)
./gradlew runServer    # dev dedicated server (accept the EULA in run/eula.txt on first start)
```

### Testing

1. `./gradlew build`: the unit tests check the classifier, the hybrid layout, the comparison and the enchantment values against tooltip dumps in `src/test/resources`.
2. `runClient` with Apotheosis, Spell Engine and Tooltip Overhaul in `libs/test/`: hover a weapon with affixes and gems, hold Alt, Ctrl and Shift.
3. Bind the style key and cycle through the four styles; bind the debug key and check where each line comes from.
4. Write a rule into `config/statscope/rules/` and run `/statscope reload`.
5. Remove Tooltip Overhaul from `libs/test/`: the tooltip keeps its sections in the vanilla frame, the rarity tier moves into the type line.
6. Remove all jars from `libs/test/`: the client still starts and vanilla equipment gets its sections.
7. `runServer`: the server starts, Statscope does nothing there.

## License and credits

MIT, see [LICENSE](LICENSE). Details on the mods Statscope works with, the resource packs in the screenshots and the inspiration from Diablo and Path of Exile are in [CREDITS.md](CREDITS.md).

- Background, frame and head of the tooltip come from [Tooltip Overhaul](https://www.curseforge.com/minecraft/mc-mods/tooltip-overhaul) by Xylonity and ModderG (GPL-3.0). Statscope hooks into it, no code of it is copied or bundled.
- The Unicode ranges of attribute icon glyphs are the same as in [Icon Leading Tooltip](https://www.curseforge.com/minecraft/mc-mods/icon-leading-tooltip) by KevzCz (LGPL-3.0); the code is my own.
- The styles "Diablo" and "Path of Exile" are inspired by the item tooltips of these games. Statscope is not affiliated with Blizzard Entertainment or Grinding Gear Games, and all trademarks belong to their owners.
- Bug reports and suggestions: [issue tracker](https://github.com/Drehverschluss/Statscope/issues).
