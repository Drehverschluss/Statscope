# Credits

## Statscope

Statscope by Drehverschluss, licensed under the [MIT License](LICENSE). The license text is also in the root of the mod jar.

## Assets

- The mod logo is my own work. Its frame and magnifying glass are the same as in the logos of my mods Perilscope, Gearscope and Packscope, so they belong together.
- Statscope ships no textures, fonts, sounds or other files of other mods, resource packs or games. All symbols in the tooltips (◆, ◇, ★, ●, ▲ …) are characters of Minecraft's own font.

## Screenshots

The screenshots in the README, on CurseForge and in the wiki were taken in a test instance with Tooltip Overhaul and its built-in frames. The attribute icons in front of the values come from these resource packs, which are not part of Statscope and have to be installed separately:

- [Icons](https://www.curseforge.com/minecraft/texture-packs/icons) by WeNAN Studios
- [Icons – Armor & Food Remover](https://www.curseforge.com/minecraft/texture-packs/icons-armor-food-remover) by WeNAN Studios
- [Attribute Icons (RPG Series)](https://www.curseforge.com/minecraft/texture-packs/attribute-icons-rpg-series-resource-pack) by daedelus_dev
- **Attribute Icons+Description Collection** (my own combined pack of attribute icons and descriptions, GPL-3.0; see the CREDITS.txt inside the pack for the sources)

Statscope picks up the icons of any such pack; without one, the values simply have no icon.

## Inspiration

The layouts of the styles "Diablo" and "Path of Exile" are inspired by the item tooltips of Diablo (Blizzard Entertainment) and Path of Exile (Grinding Gear Games). Only the idea of the layout is used: no logos, fonts, graphics or text of these games. Statscope is not made by or affiliated with Blizzard Entertainment or Grinding Gear Games. Diablo is a trademark of Blizzard Entertainment, Inc., Path of Exile is a trademark of Grinding Gear Games; all trademarks belong to their owners.

## Tooltip Overhaul

[Tooltip Overhaul](https://www.curseforge.com/minecraft/mc-mods/tooltip-overhaul) by Xylonity and ModderG (GPL-3.0) draws the background, frame and head of the tooltip; Statscope fills the content below. It is recommended, not required, and not bundled. Statscope hooks into it with small mixins (its own comparison off, the rarity tier in its rating line, Statscope's sections in pinned tooltips) and reads its config by reflection. No code of Tooltip Overhaul is copied.

## Icon Leading Tooltip

[Icon Leading Tooltip](https://www.curseforge.com/minecraft/mc-mods/icon-leading-tooltip) by KevzCz (LGPL-3.0) moves attribute icons to the front of a line. Statscope does the same for its own lines with its own code; only the Unicode ranges in which icon packs put their glyphs were taken over as facts. Not bundled.

## Mods Statscope works with (not bundled)

All of them are optional. Statscope is compiled against some of them (`compileOnly`, from public Maven repositories) and only touches them when they are installed; the others are read through their data, their translation keys or reflection. No code of these mods is copied or bundled, and Statscope is not made by or affiliated with their authors.

| Mod | Author | License (from the jar) | What Statscope reads |
|---|---|---|---|
| Apotheosis | Shadows_of_Fire | MIT (code), All Rights Reserved (assets) | affixes, sockets, gems, rarity, loot category |
| Apothic Attributes | Shadows_of_Fire | MIT | (needed by Apotheosis) its attribute descriptions are shown on Ctrl |
| Placebo | Shadows_of_Fire | MIT | (needed by Apotheosis) |
| Spell Engine | Daedelus | GPL-3.0 | spells, passives, set bonuses |
| Spell Power | Daedelus | GPL-3.0 | spell schools of caster gear (attribute ids only) |
| RarityCore | Yanbwe | GPL-3.0 | rarity tier |
| Curios API | C4 | LGPL-3.0-or-later | attributes and slots of rings and necklaces |
| Better Combat | Daedelus | All Rights Reserved | weapon kind, attack range, two-handed (data only) |
| Dungeon Difficulty | Daedelus | GPL-3.0 | power level (item data only) |
| Afterwear | Obscuria | Obscuria Modding License | integrity of worn items (data only) |
| Accessories | Blodhgarm, chyzman, Dr.Zeal | MIT | slot and attribute lines (translation keys) |
| Quark | Vazkii, WireSegal, MCVinnyq, Sully | Quark License | "Right-Click to Equip" line (translation key) |
| Enchantment Descriptions | Darkhax | LGPL-2.1 | its lines are replaced by Statscope's own (translation keys) |
| Durability Tooltip | SuperMartijn642 | All Rights Reserved | its line is replaced by Statscope's footer (translation keys) |
| Better Advanced Tooltips | latvian.dev | MIT | its lines stay in the advanced section (translation keys) |
| Just Enough Effect Descriptions | MehVahdJukaar | GPL-3 ("GLP3" in the jar) | effect explanations on Alt (translation keys) |
| Relics | SSKirillSS | All Rights Reserved | its hints go to the footer (translation keys) |
| Iceberg | Grend | CC BY-NC-ND 4.0 | its invisible title component is left in place (class name only) |
| Modern Enchantments Limiter | Drehverschluss | MIT | "Enchantments: 1/3" in the status line (translation key) |

The built-in rule files also place lines of Silent Gear, Create Stuff & Additions, Immersive Armors, Remnant Bosses, BetterEnd and Loot n Explore by their translation keys. Nothing of these mods is used beyond the key names.

## License

Statscope is licensed under the [MIT License](LICENSE).
