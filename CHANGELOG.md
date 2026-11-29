# Changelog

## 0.1.0 – First release

- Equipment tooltips rebuilt into fixed sections: type line, core stats, base values, affixes, resistances, effects, legendary power, sockets, enchantments, set bonus, spells, other lines and a footer. Weapons, armor, shields, jewelry and tools only; every other item keeps its tooltip.
- Core stats in large print, chosen per kind of item (melee, ranged, caster weapon, armor, caster armor). Only numbers that are on the item, no DPS. Jewelry and tools show their values as normal lines.
- Values with affix and gem shares show the total in the "improved" color; the affixes stand on their own lines as well, and Ctrl shows the breakdown.
- Alt shows abilities (spell details, passives, effect explanations), Ctrl shows info (value ranges, rolls and names of affixes, breakdowns, power level factor, set pieces, enchantment and attribute descriptions). All keys can be rebound; a small key hint sits in the footer.
- Comparison with the equipped item on left Shift, in three modes: compact, inline and side by side. Like with like: weapons by category, tools by mining action, armor by slot, jewelry by Curios slot (both ring slots). Set bonuses that are gained or lost and two-handed weapons are taken into account. Tooltip Overhaul's own comparison is switched off.
- Four built-in styles: Hybrid, Diablo, Path of Exile and Vanilla+, switchable in game with the style key; your own styles as JSON files.
- The rarity tier from RarityCore with its stars right under the item name, in Tooltip Overhaul's head; pinned tooltips of Tooltip Overhaul show the same sections.
- Enchantments with the numbers the game uses, read from the enchantment registry (also levels added by gems and affixes); Sharpness counted into Attack Damage; attack range and two-handed from Better Combat's weapon data.
- Attribute icons from resource packs in front of every value, attribute descriptions on Ctrl.
- Data-driven: rule files and style files under `assets/<namespace>/statscope/` or `config/statscope/`, merged by id; item tags `statscope:include`, `statscope:exclude` and `statscope:template/<template>`.
- Lines Statscope does not know end up in the "other" section in their original order, so nothing gets lost.
- Debug key (shows the section, rule, file and source of every line), `/statscope dump` and `/statscope reload`.
- Optional support for Apotheosis, Apothic Attributes, Spell Engine, RarityCore, Curios, Accessories, Better Combat, Dungeon Difficulty, Afterwear and Tooltip Overhaul; the lines of Quark, Modern Enchantments Limiter, Enchantment Descriptions, Durability Tooltip, Better Advanced Tooltips, Relics and others are sorted into the sections. An integration that fails switches itself off and logs it once.
- Results are cached per item: a cached tooltip costs less than the tooltip without Statscope.
- Client only, config screen in the mod list, English and German.
