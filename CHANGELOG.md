# Changelog

## 0.1.5

- A tooltip from the cache is only reused while the item and the lines other mods write into it are still exactly the same. Before, two different items could share a cache entry: an empty Flaskborne flask showed "Charges: 30 / 30", and numbers in other mods' lines that depend on the player (the "(5)" in "Restores 25% of max Life (5)") stayed old after max health changed.

## 0.1.4

- Enchantments without an icon of their own no longer show an icon pack's level badge in front of their name: the level stays behind the name, also in the Ctrl breakdowns and in the list of lost enchantments of the comparison. Enchantment names with an icon now line up with those without (the space behind the icon is gone); tooltips without an icon pack look as before.

## 0.1.3

- Several spell schools with the same value now fold into one line in the base values and the affix group too, like the core stats of staffs: "◇ +9.74% Spell Power" with the schools in a small line below. A gem that gives every school (Warlord on helmets) no longer makes the tooltip a long list. Healing Power keeps its own line; only lines of the same kind (base value, affix, gem), the same operation and the same shown number fold together. Ctrl and the comparison show every school on its own, as before.

## 0.1.2

- Gem bonuses on jewelry and other Curios/Accessories items no longer show up twice: a gem that gives an attribute now has only its ◇ line in the affix group, without a second effect line. Gems without an attribute (effects) keep their effect line.
- Ctrl on a socket of jewelry now shows the gem's effective values, like on weapons and armor.

## 0.1.1

- Base values and core stats only show attributes from the item itself and from the power level. Values that only affixes or gems give now stand in the affix group: the affix line shows the sum of affix and gem (Ctrl shows both parts), and a value that only a gem gives gets its own ◇ line. A crit affix with a crit gem no longer adds a crit chance to the core stats.
- Sockets show the gem's name in the color of its purity instead of its values; Ctrl shows the bonus with its effective value. Gem bonuses without an attribute (effects, durability, enchantment levels) stand as ◇ lines with the effects.
- Comparison: a new gem gets ▲, a missing gem ▼ with its name, the same gem no marker; the values compare in the affix group.
- Armor and caster armor share their core stats: armor in large print, below it toughness, max health and max mana, each only if the item has it. Max mana from RunelessRPG, Iron's Spells 'n Spellbooks and Ars Nouveau.
- Spell schools come from Spell Power's registry instead of a fixed list, so the schools of add-ons such as More RPG Library count too (their ranged and melee schools do not). Caster weapons show every school they have: equal values are folded into one line ("+5 Spell Power" with the schools below), the highest value in large print. Ctrl and the comparison show every school on its own.
- Enchantments show name and level as in the game ("Sharpness V"). The numbers are on Ctrl, now with the effective value of worn items. The comparison marks the level, with Ctrl the number. A value only an enchantment gives (Efficiency: Mining Efficiency) stands with the base values.
- Worn items (Afterwear): Ctrl shows the nominal value and the wear factor of gems and enchantments.
- New style field values: `apotheosis_rarity_word` works now (never, ctrl, always; the built-in styles keep never), `bullets.gem` and `bullets.gem_effect` for the ◇ lines. Rule files: `"schools": true` as a core stat, `exclude_school_attributes`, and `pick: max` only compares attributes of the same kind.
- The small line under the large core stat wraps at its separators.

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
