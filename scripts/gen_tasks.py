"""Generates src/main/resources/com/clanbingo/tasks.json, the built-in task library.

Run: python3 scripts/gen_tasks.py
Edit the lists below to add or change tasks, then run it again.

Task types:
  KC    - counts kill/completion messages ("Your Zulrah kill count is: 12.").
          targets = boss names as they appear in that message.
  DROP  - counts loot from NPC kills, raids, chests and clues.
          targets = item names (any of them counts).
  XP    - counts experience gained in a skill. targets = [skill name].
  CHAT  - counts game messages containing any target text.
  MANUAL- nothing to detect; clan members tick it off themselves.
"""
import json
import os
import re
import sys

tasks = []
seen = set()


def slug(s):
    return re.sub(r"[^a-z0-9]+", "-", s.lower()).strip("-")


# Item name -> item id, for task pictures. Built from RuneLite's gameval ItemID.java comments.
# Pass the path of a fresh ItemID.java as the first argument to rebuild scripts/item_ids.json.
HERE = os.path.dirname(os.path.abspath(__file__))
IDS_FILE = os.path.join(HERE, "item_ids.json")
ALL_IDS = {}
if len(sys.argv) > 1:
    src = open(sys.argv[1]).read()
    for nm, const, i in re.findall(r'/\*\*\s*\n\s*\*\s*(.+?)\s*\n\s*\*/\s*\n\s*public static final int (\w+) = (\d+);', src):
        if not const.startswith(("CERT_", "PLACEHOLDER_", "FAKE_")):
            ALL_IDS.setdefault(nm.lower(), int(i))
else:
    ALL_IDS = json.load(open(IDS_FILE))
USED_IDS = {}
missing_icons = []


def item_id(name):
    if name is None:
        return None
    i = ALL_IDS.get(name.lower())
    if i is None:
        missing_icons.append(name)
        return None
    USED_IDS[name.lower()] = i
    return i


def add(category, name, type_, targets, amount=1, icon=None):
    tid = slug(name)
    if tid in seen:
        raise SystemExit("duplicate task id: " + tid)
    seen.add(tid)
    t = {"id": tid, "name": name, "category": category, "type": type_, "targets": targets, "amount": amount}
    if isinstance(icon, str) and icon.startswith("skill:"):
        t["skillIcon"] = icon[6:]
    elif icon is not None:
        iid = item_id(icon)
        if iid is not None:
            t["iconItemId"] = iid
    tasks.append(t)


# ---- Bosses: (name in kc message, display name, [kc tiers], {drop task: [items]}) ----
BOSSES = [
    ("Abyssal Sire", "Abyssal Sire", [25, 100], {
        "Unsired": ["Unsired"], "Abyssal dagger": ["Abyssal dagger"],
        "Bludgeon piece": ["Bludgeon axon", "Bludgeon claw", "Bludgeon spine"]}),
    ("Alchemical Hydra", "Alchemical Hydra", [25, 100], {
        "Hydra's claw": ["Hydra's claw"], "Hydra leather": ["Hydra leather"],
        "Hydra tail": ["Hydra tail"], "Any Hydra ring piece": ["Hydra's eye", "Hydra's fang", "Hydra's heart"]}),
    ("Araxxor", "Araxxor", [25, 100], {
        "Noxious point/blade/pommel": ["Noxious point", "Noxious blade", "Noxious pommel"],
        "Araxyte fang": ["Araxyte fang"], "Araxyte head": ["Araxyte head"]}),
    ("Artio", "Artio", [25], {}),
    ("Callisto", "Callisto", [25, 100], {"Tyrannical ring": ["Tyrannical ring"], "Claws of callisto": ["Claws of callisto"]}),
    ("Calvar'ion", "Calvar'ion", [25], {}),
    ("Vet'ion", "Vet'ion", [25, 100], {"Ring of the gods": ["Ring of the gods"], "Skull of vet'ion": ["Skull of vet'ion"]}),
    ("Spindel", "Spindel", [25], {}),
    ("Venenatis", "Venenatis", [25, 100], {"Treasonous ring": ["Treasonous ring"], "Fangs of venenatis": ["Fangs of venenatis"]}),
    ("Barrows", "Barrows", [10, 50], {
        "Any Barrows item": ["Ahrim's hood", "Ahrim's robetop", "Ahrim's robeskirt", "Ahrim's staff",
                             "Dharok's helm", "Dharok's platebody", "Dharok's platelegs", "Dharok's greataxe",
                             "Guthan's helm", "Guthan's platebody", "Guthan's chainskirt", "Guthan's warspear",
                             "Karil's coif", "Karil's leathertop", "Karil's leatherskirt", "Karil's crossbow",
                             "Torag's helm", "Torag's platebody", "Torag's platelegs", "Torag's hammers",
                             "Verac's helm", "Verac's brassard", "Verac's plateskirt", "Verac's flail"]}),
    ("Bryophyta", "Bryophyta", [10], {"Bryophyta's essence": ["Bryophyta's essence"]}),
    ("Obor", "Obor", [10], {"Hill giant club": ["Hill giant club"]}),
    ("Cerberus", "Cerberus", [25, 100], {
        "Primordial crystal": ["Primordial crystal"], "Pegasian crystal": ["Pegasian crystal"],
        "Eternal crystal": ["Eternal crystal"], "Smouldering stone": ["Smouldering stone"]}),
    ("Chaos Elemental", "Chaos Elemental", [25], {}),
    ("Chaos Fanatic", "Chaos Fanatic", [25], {"Odium/Malediction shard (Fanatic)": ["Odium shard 1", "Malediction shard 1"]}),
    ("Crazy Archaeologist", "Crazy Archaeologist", [25], {"Fedora": ["Fedora"]}),
    ("Scorpia", "Scorpia", [25], {"Odium/Malediction shard (Scorpia)": ["Odium shard 3", "Malediction shard 3"]}),
    ("Commander Zilyana", "Commander Zilyana", [25, 100], {
        "Armadyl crossbow": ["Armadyl crossbow"], "Saradomin sword": ["Saradomin sword"],
        "Saradomin's light": ["Saradomin's light"], "Saradomin hilt": ["Saradomin hilt"]}),
    ("General Graardor", "General Graardor", [25, 100], {
        "Bandos chestplate": ["Bandos chestplate"], "Bandos tassets": ["Bandos tassets"],
        "Bandos boots": ["Bandos boots"], "Bandos hilt": ["Bandos hilt"]}),
    ("Kree'arra", "Kree'arra", [25, 100], {
        "Armadyl helmet": ["Armadyl helmet"], "Armadyl chestplate": ["Armadyl chestplate"],
        "Armadyl chainskirt": ["Armadyl chainskirt"], "Armadyl hilt": ["Armadyl hilt"]}),
    ("K'ril Tsutsaroth", "K'ril Tsutsaroth", [25, 100], {
        "Staff of the dead": ["Staff of the dead"], "Zamorakian spear": ["Zamorakian spear"],
        "Steam battlestaff": ["Steam battlestaff"], "Zamorak hilt": ["Zamorak hilt"]}),
    ("Any GWD hilt", None, [], {"Any Godsword hilt": ["Armadyl hilt", "Bandos hilt", "Saradomin hilt", "Zamorak hilt"],
                                "Any Godsword shard": ["Godsword shard 1", "Godsword shard 2", "Godsword shard 3"]}),
    ("Nex", "Nex", [10, 50], {
        "Torva piece": ["Torva full helm (damaged)", "Torva platebody (damaged)", "Torva platelegs (damaged)"],
        "Zaryte vambraces": ["Zaryte vambraces"], "Nihil horn": ["Nihil horn"], "Ancient hilt": ["Ancient hilt"]}),
    ("Corporeal Beast", "Corporeal Beast", [10, 50], {
        "Any sigil": ["Spectral sigil", "Arcane sigil", "Elysian sigil"], "Holy elixir": ["Holy elixir"],
        "Spirit shield": ["Spirit shield"]}),
    ("Dagannoth Prime", "Dagannoth Prime", [25, 100], {"Seers ring": ["Seers ring"], "Mud battlestaff": ["Mud battlestaff"]}),
    ("Dagannoth Rex", "Dagannoth Rex", [25, 100], {"Berserker ring": ["Berserker ring"], "Warrior ring": ["Warrior ring"]}),
    ("Dagannoth Supreme", "Dagannoth Supreme", [25, 100], {"Archers ring": ["Archers ring"], "Seercull": ["Seercull"]}),
    ("Any DK ring", None, [], {"Any Dagannoth King ring": ["Seers ring", "Berserker ring", "Archers ring", "Warrior ring"],
                               "Dragon axe": ["Dragon axe"]}),
    ("Deranged Archaeologist", "Deranged Archaeologist", [25], {}),
    ("Duke Sucellus", "Duke Sucellus", [25, 100], {
        "Magus vestige": ["Magus vestige"], "Eye of the duke": ["Eye of the duke"], "Chromium ingot (Duke)": ["Chromium ingot"]}),
    ("The Leviathan", "The Leviathan", [25, 100], {"Venator vestige": ["Venator vestige"], "Leviathan's lure": ["Leviathan's lure"]}),
    ("The Whisperer", "The Whisperer", [25, 100], {"Bellator vestige": ["Bellator vestige"], "Siren's staff": ["Siren's staff"]}),
    ("Vardorvis", "Vardorvis", [25, 100], {"Ultor vestige": ["Ultor vestige"], "Executioner's axe head": ["Executioner's axe head"]}),
    ("Any DT2 vestige", None, [], {"Any vestige": ["Magus vestige", "Venator vestige", "Bellator vestige", "Ultor vestige"],
                                   "Any DT2 axe piece / unique": ["Eye of the duke", "Leviathan's lure", "Siren's staff", "Executioner's axe head"],
                                   "Virtus piece": ["Virtus mask", "Virtus robe top", "Virtus robe bottom"],
                                   "Awakener's orb": ["Awakener's orb"]}),
    ("Giant Mole", "Giant Mole", [25, 100], {"Mole claw": ["Mole claw"], "Mole skin": ["Mole skin"]}),
    ("Grotesque Guardians", "Grotesque Guardians", [25, 100], {
        "Granite maul / gloves / ring": ["Granite maul", "Granite gloves", "Granite ring", "Granite hammer"],
        "Black tourmaline core": ["Black tourmaline core"], "Jar of stone": ["Jar of stone"]}),
    ("Hespori", "Hespori", [10], {"Bottomless compost bucket": ["Bottomless compost bucket"]}),
    ("Kalphite Queen", "Kalphite Queen", [25, 100], {"Dragon chainbody (KQ)": ["Dragon chainbody"], "Kq head": ["Kq head"]}),
    ("King Black Dragon", "King Black Dragon", [25, 100], {"Kbd heads": ["Kbd heads"], "Dragon pickaxe": ["Dragon pickaxe"],
                                                            "Draconic visage": ["Draconic visage"]}),
    ("Kraken", "Kraken", [50, 200], {"Kraken tentacle": ["Kraken tentacle"], "Trident of the seas (full)": ["Trident of the seas (full)"]}),
    ("Thermonuclear smoke devil", "Thermonuclear Smoke Devil", [25, 100], {
        "Occult necklace": ["Occult necklace"], "Smoke battlestaff": ["Smoke battlestaff"]}),
    ("Nightmare", "The Nightmare", [5, 25], {
        "Any Nightmare orb": ["Eldritch orb", "Harmonised orb", "Volatile orb"],
        "Inquisitor's piece": ["Inquisitor's great helm", "Inquisitor's hauberk", "Inquisitor's plateskirt", "Inquisitor's mace"],
        "Nightmare staff": ["Nightmare staff"]}),
    ("Phosani's Nightmare", "Phosani's Nightmare", [5, 25], {}),
    ("Phantom Muspah", "Phantom Muspah", [25, 100], {"Venator shard": ["Venator shard"], "Ancient icon": ["Ancient icon"]}),
    ("Sarachnis", "Sarachnis", [25, 100], {"Sarachnis cudgel": ["Sarachnis cudgel"]}),
    ("Scurrius", "Scurrius", [25, 100], {}),
    ("Skotizo", "Skotizo", [5], {"Dark claw": ["Dark claw"], "Jar of darkness": ["Jar of darkness"]}),
    ("TzTok-Jad", "TzTok-Jad (Fight Caves)", [1, 3], {}),
    ("TzKal-Zuk", "TzKal-Zuk (Inferno)", [1], {}),
    ("Sol Heredit", "Sol Heredit (Colosseum)", [1, 5], {"Sunfire fanatic piece": ["Sunfire fanatic helm", "Sunfire fanatic cuirass", "Sunfire fanatic chausses"],
                                                    "Echo crystal": ["Echo crystal"], "Tonalztics of ralos": ["Tonalztics of ralos (uncharged)"]}),
    ("Vorkath", "Vorkath", [50, 200], {"Vorkath's head": ["Vorkath's head"], "Dragonbone necklace": ["Dragonbone necklace"],
                                       "Skeletal visage": ["Skeletal visage"], "Jar of decay": ["Jar of decay"]}),
    ("Zulrah", "Zulrah", [50, 200], {
        "Tanzanite fang": ["Tanzanite fang"], "Magic fang": ["Magic fang"], "Serpentine visage": ["Serpentine visage"],
        "Any Zulrah unique": ["Tanzanite fang", "Magic fang", "Serpentine visage", "Uncut onyx"],
        "Zulrah mutagen": ["Tanzanite mutagen", "Magma mutagen"]}),
    ("Zalcano", "Zalcano", [25, 100], {"Crystal tool seed": ["Crystal tool seed"], "Zalcano shard": ["Zalcano shard"]}),
    ("Gauntlet", "The Gauntlet", [5, 25], {}),
    ("Corrupted Gauntlet", "The Corrupted Gauntlet", [5, 25], {
        "Enhanced crystal weapon seed": ["Enhanced crystal weapon seed"], "Crystal armour seed": ["Crystal armour seed"]}),
    ("Amoxliatl", "Amoxliatl", [25], {"Glacial temotli": ["Glacial temotli"]}),
    ("The Hueycoatl", "The Hueycoatl", [10, 50], {"Dragon hunter wand": ["Dragon hunter wand"], "Hueycoatl hide": ["Hueycoatl hide"],
                                                 "Tome of earth": ["Tome of earth (empty)"]}),
    ("Royal Titans", "The Royal Titans", [10, 50], {"Fire/Ice element staff crown": ["Fire element staff crown", "Ice element staff crown"],
                                                   "Deadeye/Mystic vigour prayer scroll": ["Deadeye prayer scroll", "Mystic vigour prayer scroll"]}),
    ("Lunar Chest", "Lunar Chest (Moons of Peril)", [10, 50], {
        "Any Moons armour piece": ["Blood moon helm", "Blood moon chestplate", "Blood moon tassets", "Dual macuahuitl",
                                   "Blue moon helm", "Blue moon chestplate", "Blue moon tassets", "Blue moon spear",
                                   "Eclipse moon helm", "Eclipse moon chestplate", "Eclipse moon tassets", "Eclipse atlatl"]}),
    ("Yama", "Yama", [10, 50], {"Oathplate piece": ["Oathplate helm", "Oathplate chest", "Oathplate legs"],
                                "Soulflame horn": ["Soulflame horn"]}),
    ("Tempoross", "Tempoross", [10, 50], {"Fish barrel": ["Fish barrel"], "Big harpoonfish": ["Big harpoonfish"],
                                          "Tome of water": ["Tome of water (empty)"], "Dragon harpoon (Tempoross)": ["Dragon harpoon"]}),
    ("Wintertodt", "Wintertodt", [10, 50], {"Pyromancer piece": ["Pyromancer hood", "Pyromancer garb", "Pyromancer robe", "Pyromancer boots"],
                                            "Tome of fire": ["Tome of fire (empty)"], "Bruma torch": ["Bruma torch"],
                                            "Warm gloves": ["Warm gloves"], "Dragon axe (Wintertodt)": ["Dragon axe"]}),
    ("Chambers of Xeric", "Chambers of Xeric", [5, 20], {
        "Any CoX purple": ["Dexterous prayer scroll", "Arcane prayer scroll", "Twisted buckler", "Dragon hunter crossbow",
                           "Dinh's bulwark", "Ancestral hat", "Ancestral robe top", "Ancestral robe bottom", "Dragon claws",
                           "Elder maul", "Kodai insignia", "Twisted bow"],
        "Dragon claws": ["Dragon claws"], "Ancestral piece": ["Ancestral hat", "Ancestral robe top", "Ancestral robe bottom"],
        "Twisted bow": ["Twisted bow"], "Olmlet": ["Olmlet"]}),
    ("Theatre of Blood", "Theatre of Blood", [5, 20], {
        "Any ToB purple": ["Avernic defender hilt", "Ghrazi rapier", "Sanguinesti staff (uncharged)", "Justiciar faceguard",
                           "Justiciar chestguard", "Justiciar legguards", "Scythe of vitur (uncharged)"],
        "Avernic defender hilt": ["Avernic defender hilt"], "Justiciar piece": ["Justiciar faceguard", "Justiciar chestguard", "Justiciar legguards"]}),
    ("Tombs of Amascut", "Tombs of Amascut", [5, 20], {
        "Any ToA purple": ["Osmumten's fang", "Lightbearer", "Elidinis' ward", "Masori mask", "Masori body",
                           "Masori chaps", "Tumeken's shadow (uncharged)"],
        "Osmumten's fang": ["Osmumten's fang"], "Lightbearer": ["Lightbearer"], "Masori piece": ["Masori mask", "Masori body", "Masori chaps"],
        "Thread of elidinis": ["Thread of elidinis"], "Any ToA jewel": ["Eye of the corruptor", "Jewel of the sun", "Breach of the scarab", "Jewel of amascut"]}),
]

PETS = {
    "Abyssal Sire": "Abyssal orphan", "Alchemical Hydra": "Ikkle hydra", "Araxxor": "Nid", "Artio": "Callisto cub",
    "Callisto": "Callisto cub", "Calvar'ion": "Vet'ion jr.", "Vet'ion": "Vet'ion jr.", "Spindel": "Venenatis spiderling",
    "Venenatis": "Venenatis spiderling", "Barrows": "Dharok's helm", "Bryophyta": "Bryophyta's essence", "Obor": "Hill giant club",
    "Cerberus": "Hellpuppy", "Chaos Elemental": "Pet chaos elemental", "Chaos Fanatic": "Pet chaos elemental",
    "Crazy Archaeologist": "Fedora", "Scorpia": "Scorpia's offspring", "Commander Zilyana": "Pet zilyana",
    "General Graardor": "Pet general graardor", "Kree'arra": "Pet kree'arra", "K'ril Tsutsaroth": "Pet k'ril tsutsaroth",
    "Nex": "Nexling", "Corporeal Beast": "Pet dark core", "Dagannoth Prime": "Pet dagannoth prime",
    "Dagannoth Rex": "Pet dagannoth rex", "Dagannoth Supreme": "Pet dagannoth supreme", "Deranged Archaeologist": "Fedora",
    "Duke Sucellus": "Baron", "The Leviathan": "Lil'viathan", "The Whisperer": "Wisp", "Vardorvis": "Butch",
    "Giant Mole": "Baby mole", "Grotesque Guardians": "Noon", "Hespori": "Bottomless compost bucket",
    "Kalphite Queen": "Kalphite princess", "King Black Dragon": "Prince black dragon", "Kraken": "Pet kraken",
    "Thermonuclear smoke devil": "Pet smoke devil", "Nightmare": "Little nightmare", "Phosani's Nightmare": "Little nightmare",
    "Phantom Muspah": "Muphin", "Sarachnis": "Sraracha", "Scurrius": "Scurry", "Skotizo": "Skotos", "TzTok-Jad": "Tzrek-jad",
    "TzKal-Zuk": "Jal-nib-rek", "Sol Heredit": "Smol heredit", "Vorkath": "Vorki", "Zulrah": "Pet snakeling",
    "Zalcano": "Smolcano", "Gauntlet": "Youngllef", "Corrupted Gauntlet": "Corrupted youngllef", "Amoxliatl": "Moxi",
    "The Hueycoatl": "Huberte", "Royal Titans": "Bran", "Lunar Chest": "Blood moon helm", "Yama": "Yami",
    "Tempoross": "Tiny tempor", "Wintertodt": "Phoenix", "Chambers of Xeric": "Olmlet", "Theatre of Blood": "Lil' zik",
    "Tombs of Amascut": "Tumeken's guardian",
}
bosses_out = []

for kc_name, display, tiers, drops in BOSSES:
    cat = "Raids" if kc_name in ("Chambers of Xeric", "Theatre of Blood", "Tombs of Amascut") else \
        "Minigames" if kc_name in ("Tempoross", "Wintertodt", "Barrows", "Lunar Chest", "Gauntlet", "Corrupted Gauntlet") else "Bosses"
    pet = PETS.get(kc_name)
    for t in tiers:
        verb = "Complete" if cat in ("Raids", "Minigames") else "Kill"
        add(cat, f"{verb} {display} x{t}", "KC", [kc_name], t, pet)
    uniques = []
    for dname, items in drops.items():
        add("Drops", f"Get {dname}" if not dname.startswith("Any") else f"Get {dname[0].lower()}{dname[1:]}", "DROP", items,
            1, items[0])
        uniques += [i for i in items if i not in uniques]
    if display:
        bosses_out.append({"kcName": kc_name, "name": display, "category": cat, "icon": item_id(pet) if pet else None,
                           "uniques": uniques})

# ---- Slayer & general drops ----
SLAYER_DROPS = {
    "Abyssal whip": ["Abyssal whip"], "Abyssal head": ["Abyssal head"], "Dark bow": ["Dark bow"],
    "Dragon boots": ["Dragon boots"], "Granite legs": ["Granite legs"], "Leaf-bladed battleaxe": ["Leaf-bladed battleaxe"],
    "Occult/Imbued heart": ["Imbued heart", "Eternal gem"], "Dragon chainbody": ["Dragon chainbody"],
    "Dragon full helm": ["Dragon full helm"], "Draconic visage (any)": ["Draconic visage"], "Wyvern visage": ["Wyvern visage"],
    "Black mask": ["Black mask (10)"], "Basilisk jaw": ["Basilisk jaw"], "Drake's tooth or claw": ["Drake's tooth", "Drake's claw"],
    "Dragon thrownaxe/knife": ["Dragon thrownaxe", "Dragon knife"], "Brimstone ring piece": ["Hydra's eye", "Hydra's fang", "Hydra's heart"],
    "Uncut onyx": ["Uncut onyx"], "Mist battlestaff": ["Mist battlestaff"], "Dust battlestaff": ["Dust battlestaff"],
    "Crystal shard": ["Crystal shard"], "Enhanced crystal teleport seed": ["Enhanced crystal teleport seed"],
    "Dragon spear": ["Dragon spear"], "Dragon med helm": ["Dragon med helm"], "Shield left half": ["Shield left half"],
    "Rune spear": ["Rune spear"], "Champion scroll (any)": ["Goblin champion scroll", "Imp champion scroll", "Skeleton champion scroll",
                                                             "Zombie champion scroll", "Giant champion scroll", "Hobgoblin champion scroll",
                                                             "Ghoul champion scroll", "Earth warrior champion scroll", "Jogre champion scroll",
                                                             "Lesser demon champion scroll"],
    "Long or curved bone": ["Long bone", "Curved bone"], "Ancient shard": ["Ancient shard"], "Dark totem piece": ["Dark totem base", "Dark totem middle", "Dark totem top"],
    "Ancient ceremonial piece": ["Ancient ceremonial top", "Ancient ceremonial legs", "Ancient ceremonial mask", "Ancient ceremonial gloves", "Ancient ceremonial boots"],
    "Tormented synapse": ["Tormented synapse"], "Burning claw": ["Burning claw"], "Zombie axe": ["Zombie axe"],
    "Broken zombie helmet": ["Broken zombie helmet"], "Brimstone key": ["Brimstone key"],
    "Larran's key": ["Larran's key"], "Mossy key": ["Mossy key"], "Giant key": ["Giant key"],
    "Revenant ether x1000": ["Revenant ether"], "Ancient emblem/totem/statuette": ["Ancient emblem", "Ancient totem", "Ancient statuette", "Ancient medallion", "Ancient effigy", "Ancient relic"],
    "Amulet of avarice": ["Amulet of avarice"], "Any revenant weapon": ["Craw's bow (u)", "Viggora's chainmace (u)", "Thammaron's sceptre (u)"],
    "Dagon'hai piece": ["Dagon'hai hat", "Dagon'hai robe top", "Dagon'hai robe bottom"], "Dragon warhammer": ["Dragon warhammer"],
    "Earth/Hill giant big bones x50": ["Big bones"],
}
for dname, items in SLAYER_DROPS.items():
    amount = 1
    m = re.search(r" x(\d+)$", dname)
    if m:
        amount = int(m.group(1))
    add("Drops", f"Get {dname[0].lower() + dname[1:] if dname.startswith('Any') else dname}", "DROP", items, amount, items[0])

# ---- Clues ----
for tier in ["Beginner", "Easy", "Medium", "Hard", "Elite", "Master"]:
    for n in ([1, 5, 10] if tier in ("Beginner", "Easy", "Medium", "Hard") else [1, 3, 5]):
        add("Clues", f"Complete {n} {tier.lower()} clue{'s' if n > 1 else ''}", "KC", [f"{tier} Treasure Trails"], n,
            f"Reward casket ({tier.lower()})")
CLUE_DROPS = {
    "Any 3rd age item": ["3rd age full helmet", "3rd age platebody", "3rd age platelegs", "3rd age plateskirt", "3rd age kiteshield",
                         "3rd age range coif", "3rd age range top", "3rd age range legs", "3rd age vambraces", "3rd age mage hat",
                         "3rd age robe top", "3rd age robe", "3rd age amulet", "3rd age longsword", "3rd age wand", "3rd age bow",
                         "3rd age cloak", "3rd age axe", "3rd age pickaxe", "3rd age druidic robe top", "3rd age druidic robe bottoms",
                         "3rd age druidic staff", "3rd age druidic cloak"],
    "Ranger boots": ["Ranger boots"], "Wizard boots": ["Wizard boots"], "Holy sandals": ["Holy sandals"],
    "Any god page": ["Saradomin page 1", "Saradomin page 2", "Saradomin page 3", "Saradomin page 4",
                     "Zamorak page 1", "Zamorak page 2", "Zamorak page 3", "Zamorak page 4",
                     "Guthix page 1", "Guthix page 2", "Guthix page 3", "Guthix page 4"],
    "Bloodhound": ["Bloodhound"], "Any (g) or (t) rune armour piece": ["Rune full helm (g)", "Rune platebody (g)", "Rune platelegs (g)", "Rune kiteshield (g)",
                                                                     "Rune full helm (t)", "Rune platebody (t)", "Rune platelegs (t)", "Rune kiteshield (t)"],
    "Ring of nature": ["Ring of nature"], "Ring of coins": ["Ring of coins"], "Gilded piece": ["Gilded full helm", "Gilded platebody", "Gilded platelegs", "Gilded plateskirt", "Gilded kiteshield", "Gilded scimitar", "Gilded boots"],
    "Ornament kit (any dragon)": ["Dragon defender ornament kit", "Dragon platebody ornament kit", "Dragon kiteshield ornament kit", "Dragon full helm ornament kit", "Dragon chainbody ornament kit", "Dragon legs/skirt ornament kit", "Dragon scimitar ornament kit", "Dragon boots ornament kit"],
    "Black pick or Bucket helm (g)": ["Bucket helm (g)", "Black pickaxe"], "Rangers' tunic": ["Rangers' tunic"],
}
for dname, items in CLUE_DROPS.items():
    add("Clues", f"Get {dname[0].lower() + dname[1:] if dname.startswith('Any') else dname}", "DROP", items, 1, items[0])

# ---- Skilling XP ----
SKILLS = ["Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic", "Runecraft", "Construction", "Hitpoints",
          "Agility", "Herblore", "Thieving", "Crafting", "Fletching", "Slayer", "Hunter", "Mining", "Smithing",
          "Fishing", "Cooking", "Firemaking", "Woodcutting", "Farming", "Sailing"]
TIERS = [(100_000, "100k"), (250_000, "250k"), (500_000, "500k"), (1_000_000, "1M"), (2_500_000, "2.5M")]
for s in SKILLS:
    for xp, label in TIERS:
        add("Skilling", f"Gain {label} {s} XP", "XP", [s], xp, "skill:" + s)
for xp, label in [(5_000_000, "5M"), (10_000_000, "10M"), (25_000_000, "25M")]:
    add("Skilling", f"Gain {label} total XP", "XP", ["Overall"], xp, "Max cape")

# ---- Skilling items & minigames (detected from loot or chat) ----
add("Skilling", "Get any skilling pet", "CHAT", ["You have a funny feeling like you", "You feel something weird sneaking into your backpack"], 1, "Heron")
for n in [1, 5, 10]:
    add("Skilling", f"Find {n} clue{'s' if n > 1 else ''} while skilling", "CHAT", ["You have a sneaking suspicion"], n, "Clue nest (hard)")
add("Skilling", "Receive a level-up in any skill", "CHAT", ["Congratulations, you've just advanced"], 1, "Book of knowledge")
add("Skilling", "Receive 10 level-ups", "CHAT", ["Congratulations, you've just advanced"], 10, "Book of knowledge")
add("Skilling", "Receive 25 level-ups", "CHAT", ["Congratulations, you've just advanced"], 25, "Book of knowledge")
add("Skilling", "Reach a 99 in any skill", "CHAT", ["You are now level 99."], 1, "Max cape")

# ---- Misc / pets / collection log ----
add("Misc", "Get any pet", "CHAT", ["You have a funny feeling like you", "You feel something weird sneaking into your backpack"], 1, "Heron")
add("Misc", "Get a pet (would-have-been-followed counts)", "CHAT", ["You have a funny feeling like you", "You feel something weird sneaking into your backpack", "You have a funny feeling like you would have been followed"], 1, "Heron")
for n in [1, 5, 10, 25, 50]:
    add("Misc", f"Fill {n} new collection log slot{'s' if n > 1 else ''}", "CHAT", ["New item added to your collection log"], n, "Collection log")
for n in [1, 5, 10]:
    add("Misc", f"Kill {n} superior slayer monster{'s' if n > 1 else ''}", "CHAT", ["A superior foe has appeared"], n, "Imbued heart")
for n in [5, 25, 50]:
    add("Misc", f"Complete {n} slayer task{'s' if n > 1 else ''}", "CHAT", ["You have completed your task!"], n, "Enchanted gem")
for n in [1, 5]:
    add("Misc", f"Complete {n} combat achievement task{'s' if n > 1 else ''}", "CHAT", ["combat task:"], n, "Ghommal's hilt 1" if n == 1 else "Ghommal's hilt 2")
add("Misc", "Complete an achievement diary", "CHAT", ["You have completed all of the"], 1, "Achievement diary cape")
for n in [1, 3]:
    add("Misc", f"Get {n} valuable drop{'s' if n > 1 else ''} (over your threshold)", "CHAT", ["Valuable drop:"], n, "Coins")
add("Misc", "Die to a boss (we've all been there)", "CHAT", ["Oh dear, you are dead!"], 1, "Skull")

# (category, task name, picture item)
MANUAL = [
    ("Misc", "Clan photo at the Grand Exchange", "Clan vexillum"),
    ("Misc", "Clan group boss kill (5+ members)", "Elysian spirit shield"),
    ("Misc", "Do a mass Wintertodt with the clan", "Bruma torch"),
    ("Misc", "Get a drop worth 10M+", "Old school bond"), ("Misc", "Get a drop worth 50M+", "Dragon claws"),
    ("Misc", "Get a drop worth 100M+", "Twisted bow"), ("Misc", "Win a Castle Wars game", "Decorative sword"),
    ("Misc", "Win a Soul Wars game", "Soul cape"), ("Misc", "Win a Last Man Standing game", "Bloody key"),
    ("Misc", "Complete a Fight Caves run with a pure", "Fire cape"),
    ("Misc", "Complete a Hallowed Sepulchre floor 5", "Hallowed mark"), ("Misc", "Get a full Graceful set", "Graceful hood"),
    ("Misc", "Complete a Mahogany Homes contract (expert)", "Amy's saw"), ("Misc", "Get a Golden tench", "Golden tench"),
    ("Misc", "Gnome restaurant: deliver 10 orders", "Aluft aloft box"), ("Misc", "Get the Fire cape", "Fire cape"),
    ("Misc", "Get the Infernal cape", "Infernal cape"), ("Misc", "Get a Quiver (Colosseum)", "Dizana's quiver"),
    ("Misc", "Complete a Guardians of the Rift game with 500+ energy", "Catalytic guardian stone"),
    ("Misc", "Screenshot a 99 or max cape", "Max cape"), ("Misc", "Hit 100+ damage in one attack", "Granite maul"),
    ("Misc", "Trade a clan member a gift", "Cake"), ("Misc", "Complete a quest", "Quest point cape"),
    ("Misc", "Complete a Barbarian Assault wave 10", "Fighter torso"), ("Misc", "Get a Penance pet", "Pet penance queen"),
    ("Misc", "Complete a Pest Control game (veteran boat)", "Void knight top"),
]
for cat, name, icon in MANUAL:
    add(cat, name, "MANUAL", [], 1, icon)

# ---- Minigame loot ----
MINIGAME_DROPS = {
    "Abyssal protector / Raiments of the eye piece": ["Abyssal protector", "Hat of the eye", "Robe top of the eye", "Robe bottoms of the eye", "Boots of the eye"],
    "Abyssal needle or lantern": ["Abyssal needle", "Abyssal lantern"], "Any Tome (fire/water/earth)": ["Tome of fire (empty)", "Tome of water (empty)", "Tome of earth (empty)"],
    "Rogue outfit piece": ["Rogue mask", "Rogue top", "Rogue trousers", "Rogue gloves", "Rogue boots"],
    "Angler outfit piece": ["Angler hat", "Angler top", "Angler waders", "Angler boots"],
    "Lumberjack outfit piece": ["Lumberjack hat", "Lumberjack top", "Lumberjack legs", "Lumberjack boots"],
    "Prospector outfit piece": ["Prospector helmet", "Prospector jacket", "Prospector legs", "Prospector boots"],
    "Hallowed mark x100": ["Hallowed mark"], "Ring of endurance": ["Ring of endurance (uncharged)"], "Strange old lockpick": ["Strange old lockpick (full)"],
    "Mysterious emblem": ["Mysterious emblem (tier 1)"], "Ancient sceptre piece": ["Ancient sceptre"],
    "Soaked page x50": ["Soaked page"], "Golden scarab or Amulet of the Corruptor": ["Eye of the corruptor"],
}
for dname, items in MINIGAME_DROPS.items():
    amount = 1
    m = re.search(r" x(\d+)$", dname)
    if m:
        amount = int(m.group(1))
    add("Minigames", f"Get {dname[0].lower() + dname[1:] if dname.startswith('Any') else dname}", "DROP", items, amount, items[0])

res = os.path.join(HERE, "..", "src", "main", "resources", "com", "clanbingo")
os.makedirs(res, exist_ok=True)
with open(os.path.join(res, "tasks.json"), "w") as f:
    json.dump(tasks, f, indent=1)
with open(os.path.join(res, "bosses.json"), "w") as f:
    json.dump(bosses_out, f, indent=1)
if len(sys.argv) > 1:
    with open(IDS_FILE, "w") as f:
        json.dump(dict(sorted(USED_IDS.items())), f, indent=0)
if missing_icons:
    print("no item id for:", sorted(set(missing_icons)))
from collections import Counter
print(len(tasks), "tasks", Counter(t["category"] for t in tasks))
